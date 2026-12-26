package de.mephisto.vpin.server.system;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.commons.utils.NirCmd;
import de.mephisto.vpin.commons.utils.Updater;
import de.mephisto.vpin.commons.utils.WindowsVolumeControl;
import de.mephisto.vpin.commons.utils.runtime.RuntimeManifest;
import de.mephisto.vpin.commons.utils.runtime.RuntimeUpdater;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.system.*;
import de.mephisto.vpin.restclient.util.NetworkUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.restclient.util.ZipUtil;
import de.mephisto.vpin.server.VPinStudioServer;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.popper.PinUPConnector;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.util.RequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.zip.ZipOutputStream;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static de.mephisto.vpin.server.system.SystemService.COMPETITION_BADGES;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;

@RestController
@RequestMapping(API_SEGMENT + "system")
public class SystemResource {
  private final static Logger LOG = LoggerFactory.getLogger(SystemResource.class);

  private final Date startupTime = new Date();

  @Autowired
  private SystemService systemService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private SystemBackupService systemBackupService;

  @PostMapping("/backup/create")
  public String createBackup() {
    try {
      return systemBackupService.create();
    }
    catch (Exception e) {
      LOG.error("Backup creation failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Backup creation failed: " + e.getMessage());
    }
  }

  @PostMapping("/backup/restore")
  public Boolean restoreBackup(@RequestParam(value = "file") MultipartFile file,
                               @RequestParam(value = "backupDescriptor") String backupDescriptor) {
    try {
      String json = new String(file.getBytes());
      return systemBackupService.restore(json, backupDescriptor);
    }
    catch (Exception e) {
      LOG.error("Backup restore failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Backup restoring failed: " + e.getMessage());
    }
  }

  @GetMapping("/startupTime")
  public Date startupTime() {
    return startupTime;
  }

  @GetMapping("/pausemenu")
  public boolean pauseMenu() {
    return ServerFX.ifAvailable(fx -> fx.togglePauseMenu());
  }

  @GetMapping("/pausemenu/test/{gameId}/{duration}")
  public boolean testPauseMenu(@PathVariable("gameId") int gameId, @PathVariable("duration") int duration) {
    return ServerFX.ifAvailable(fx -> fx.testPauseMenu(gameId, duration));
  }

  /**
   * Shows the overlay for the given number of seconds, returns false if there is no overlay (headless server).
   */
  @GetMapping("/overlay/test/{duration}")
  public boolean testOverlay(@PathVariable("duration") int duration) {
    return ServerFX.ifAvailable(fx -> fx.testOverlay(duration));
  }

  @GetMapping("/logs")
  @ResponseBody
  public String logs() {
    try {
      Path filePath = Path.of(SystemInfo.LOGS, SystemInfo.SERVER_LOG_FILE);
      List<String> lines = Files.readAllLines(filePath);
      List<String> filtered = lines.stream().filter(l -> l.trim().startsWith("at ") || l.trim().contains("ERROR")).collect(Collectors.toList());
      return String.join("\n", filtered);
    }
    catch (IOException e) {
      LOG.error("Error reading log: {}", e.getMessage(), e);
    }
    return "";
  }

  /**
   * The files of the logs folder. Log files that a client of an older version still writes into the working
   * directory are added when they are recent and their name is not taken by a file of the logs folder.
   */
  private List<File> getLogFiles() {
    List<File> result = new ArrayList<>();
    Set<String> names = new HashSet<>();
    File[] logFiles = new File(SystemInfo.LOGS).listFiles((dir, name) -> name.endsWith(".log"));
    if (logFiles != null) {
      for (File logFile : logFiles) {
        result.add(logFile);
        names.add(logFile.getName());
      }
    }

    long recent = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(3);
    File[] legacyLogFiles = new File("./").listFiles((dir, name) -> name.endsWith(".log"));
    if (legacyLogFiles != null) {
      for (File logFile : legacyLogFiles) {
        if (logFile.lastModified() > recent && names.add(logFile.getName())) {
          result.add(logFile);
        }
      }
    }
    return result;
  }

  @GetMapping("/download/logs")
  public void downloadArchiveFile(HttpServletResponse response) {
    InputStream in = null;
    OutputStream out = null;
    try {
      File target = new File("vpin-studio-logs.zip");
      if (target.exists() && !target.delete()) {
        throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to delete existing logs archive.");
      }

      FileOutputStream fos = new FileOutputStream(target);
      ZipOutputStream zipOut = new ZipOutputStream(fos);

      for (File logFile : getLogFiles()) {
        ZipUtil.zipFile(logFile, logFile.getName(), zipOut);
      }

//      File studioDB = new File(RESOURCES, "vpin-studio.db");
//      if (studioDB.exists()) {
//        ZipUtil.zipFile(studioDB, studioDB.getName(), zipOut);
//      }

      FrontendConnector frontendConnector = frontendService.getFrontendConnector();
      if (frontendConnector instanceof PinUPConnector) {
        PinUPConnector pinUPConnector = (PinUPConnector) frontendConnector;
        File popperDB = pinUPConnector.getDatabaseFile();
        if (popperDB.exists()) {
          ZipUtil.zipFile(popperDB, popperDB.getName(), zipOut);
        }
      }

      zipOut.close();
      fos.close();

      in = new FileInputStream(target);
      out = response.getOutputStream();
      IOUtils.copy(in, out);
      response.flushBuffer();
      LOG.info("Finished exporting log files.");
    }
    catch (IOException ex) {
      LOG.info("Error writing logs: {}", ex.getLocalizedMessage(), ex);
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "IOError writing file to output stream");
    }
    finally {
      try {
        if (in != null) {
          in.close();
        }
        if (out != null) {
          out.close();
        }
      }
      catch (IOException e) {
        LOG.error("Erorr closing streams: {}", e.getMessage(), e);
      }
    }
  }

  @GetMapping("")
  public SystemId system(HttpServletRequest request) {
    SystemId id = new SystemId();
    String name = (String) preferencesService.getPreferenceValue(PreferenceNames.SYSTEM_NAME);
    if (StringUtils.isEmpty(name)) {
      name = UIDefaults.VPIN_NAME;
    }
    id.setSystemName(name);

    id.setVersion(systemService.getVersion());
    id.setOperatingSystem(systemService.getOperatingSystem());
    // the adapter the client reached us on, so that the client can wake this machine up (WOL)
    id.setMacAddress(NetworkUtil.getMacAddress(request.getLocalAddr()));
    return id;
  }

  @GetMapping("/info")
  public SystemSummary info() {
    SystemSummary info = new SystemSummary();
    try {
      info.setScreenInfos(systemService.getMonitorInfos());
    }
    catch (Exception e) {
      LOG.error("Failed to read system info: {}", e.getMessage());
    }
    return info;
  }

  @GetMapping("/mute/{mute}")
  public boolean muteSystem(@PathVariable("mute") int mute) {
    NirCmd.muteSystem(mute == 1);
    return true;
  }

  @GetMapping("/muted")
  public boolean isMuted() {
    // null if unknown, e.g. without an audio device
    return Boolean.TRUE.equals(WindowsVolumeControl.isMuted());
  }


  @GetMapping("/resetnvrams")
  public NVRamsInfo resetNvRams() {
    return systemService.resetNvRams();
  }

  @GetMapping("/nvramindex")
  public List<String> getNvRamIndex() {
    return systemService.getNvRamIndex();
  }

  @GetMapping("/resetnvram/{name}")
  public boolean resetNvRam(@PathVariable("name") String name) {
    return systemService.resetNvRam(name);
  }


  @GetMapping("/scoringdb")
  public ScoringDB get() {
    return systemService.getScoringDatabase();
  }

  @GetMapping("/shutdown")
  public boolean shutdown() {
    systemService.shutdown();

    return true;
  }

  @GetMapping("/systemshutdown")
  public boolean systemShutdown() {
    systemService.systemShutdown();
    return true;
  }

  @GetMapping("/backup")
  public String backup() {
    return systemService.backup();
  }

  @GetMapping("/maintenance/{enabled}")
  public boolean setMaintenanceMode(@PathVariable("enabled") boolean enabled, HttpServletRequest request) {
    boolean b = systemService.setMaintenanceMode(enabled);
    final boolean remote = request != null && request.getRequestURI() != null && !(request.getRequestURL().toString().contains("localhost") || request.getRequestURL().toString().contains("127.0.0.1"));

    new Thread(() -> {
      if (enabled) {
        frontendService.killFrontend();
      }
      else if (remote) {
        ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
        if (serverSettings.isLaunchPopperOnExit()) {
          frontendService.restartFrontend();
        }
      }
    }).start();
    return b;
  }

  /**
   * The release the server update was downloaded for, its runtime manifest decides if a runtime swap is mandatory.
   */
  private volatile String downloadedUpdateVersion;

  @GetMapping("/update/{version}/download/start")
  public boolean downloadUpdate(@PathVariable("version") String version) {
    // before the thread: the client polls the progress right away, a leftover archive would report 100%
    Updater.clearDownload(Updater.SERVER_ZIP);
    new Thread(() -> {
      Thread.currentThread().setName("Server Update Downloader");
      downloadedUpdateVersion = version;
      // the new jars need a newer runtime: stage it first, the update script swaps it before the new jar starts
      RuntimeManifest manifest = RuntimeUpdater.loadManifest(version);
      RuntimeInfo runtimeInfo = RuntimeUpdater.getRuntimeInfo(manifest);
      if (runtimeInfo.isUpdateRequired()) {
        LOG.info("Release {} requires runtime {}, staging it before the update: {}", version, runtimeInfo.getMinimumDistroVersion(), runtimeInfo);
        RuntimeUpdater.stage(manifest);
      }
      Updater.downloadUpdate(version, Updater.SERVER_ZIP);
    }).start();
    return true;
  }

  @GetMapping("/runtime")
  public RuntimeInfo getRuntimeInfo(@RequestParam(value = "reload", required = false, defaultValue = "false") boolean reload) {
    return RuntimeUpdater.getRuntimeInfo(RuntimeUpdater.loadLatestManifest(reload));
  }

  /**
   * Downloads and stages the runtime of the latest release's manifest, the swap happens with {@link #installRuntimeUpdate()}.
   */
  @GetMapping("/runtime/download/start")
  public boolean downloadRuntimeUpdate() {
    RuntimeManifest manifest = RuntimeUpdater.loadLatestManifest(false);
    RuntimeInfo info = RuntimeUpdater.getRuntimeInfo(manifest);
    if (!info.isUpdateAvailable() && !info.isUpdateRequired()) {
      LOG.info("No runtime update available: {}", info);
      return false;
    }
    return RuntimeUpdater.stageAsync(manifest);
  }

  @GetMapping("/runtime/download/status")
  public RuntimeUpdateStatus runtimeUpdateStatus() {
    return RuntimeUpdater.getStatus();
  }

  /**
   * Restarts the server through the update script, which swaps the staged runtime.
   */
  @GetMapping("/runtime/install")
  public boolean installRuntimeUpdate() throws IOException {
    RuntimeInfo info = RuntimeUpdater.getRuntimeInfo(RuntimeUpdater.loadLatestManifest(false));
    if (!info.isPendingSwap()) {
      LOG.info("No staged runtime found, skipping runtime installation: {}", info);
      return false;
    }
    LOG.info("Installing staged runtime {}, restarting the server.", info.getLatestDistroVersion());
    Updater.installServerUpdate();
    new Thread(() -> {
      try {
        Thread.sleep(2000);
        systemService.shutdown();
      }
      catch (InterruptedException e) {
        //ignore
      }
    }).start();
    return true;
  }

  @GetMapping("/clientupdate/{version}/download/start")
  public boolean downloadClientUpdate(@PathVariable("version") String version) {
    Updater.clearDownload(Updater.UI_ZIP);
    new Thread(() -> {
      Thread.currentThread().setName("Client Update Downloader");
      Updater.downloadUpdate(version, Updater.UI_ZIP);
    }).start();
    return true;
  }

  @GetMapping("/clientupdate/install")
  public boolean installRemoteClientUpdate() {
    systemService.killProcesses("javaw.exe");
    File uiZip = new File("./", Updater.UI_ZIP);
    if (uiZip.exists()) {
      if (!ZipUtil.unzip(uiZip, new File("./"), null)) {
        LOG.error("Extraction of {} failed.", uiZip.getAbsolutePath());
        return false;
      }
      if (!uiZip.delete()) {
        LOG.error("Failed to delete client archive: {}", uiZip.getAbsolutePath());
        return false;
      }
      return true;
    }
    else {
      LOG.error("Failed to download client UI, missing file.");
    }
    return false;
  }

  @GetMapping("/update/download/status")
  public int updateDownloadStatus() {
    return Updater.getDownloadProgress(Updater.SERVER_ZIP, Updater.SERVER_ZIP_SIZE);
  }

  @GetMapping("/clientupdate/download/status")
  public int updateClientDownloadStatus() {
    return Updater.getDownloadProgress(Updater.UI_ZIP, Updater.UI_ZIP_SIZE);
  }

  @GetMapping("/update/install")
  public boolean installServerUpdate() throws IOException {
    File serverUpdate = new File("./VPin-Studio-Server.zip");
    if (!serverUpdate.exists()) {
      LOG.info("No {} file found, skipping update installation,", Updater.SERVER_ZIP);
      return false;
    }
    LOG.info("{} file found, installing update.", Updater.SERVER_ZIP);

    // never start new jars on a runtime they do not support
    RuntimeInfo runtimeInfo = RuntimeUpdater.getRuntimeInfo(RuntimeUpdater.loadManifest(downloadedUpdateVersion));
    if (runtimeInfo.isUpdateRequired() && !runtimeInfo.isPendingSwap()) {
      LOG.error("Update aborted: release {} requires runtime {}, but it could not be staged: {}",
          downloadedUpdateVersion, runtimeInfo.getMinimumDistroVersion(), RuntimeUpdater.getStatus().getError());
      serverUpdate.delete();
      return false;
    }

    Updater.installServerUpdate();
    new Thread(() -> {
      try {
        Thread.sleep(2000);
        systemService.shutdown();
      }
      catch (InterruptedException e) {
        //ignore
      }
    }).start();
    return true;
  }

  @GetMapping("/restart")
  public boolean restart() throws IOException {
    de.mephisto.vpin.restclient.util.FileUtils.writeBatch("server-restart.bat", "timeout /T 5 /nobreak\ncd /d %~dp0\nwscript server.vbs\nexit");
    List<String> commands = Arrays.asList("cmd", "/c", "start", "server-restart.bat");
    SystemCommandExecutor executor = new SystemCommandExecutor(commands);
    executor.setDir(new File("./"));
    executor.executeCommandAsync();
    new Thread(() -> {
      try {
        Thread.sleep(1000);
        systemService.shutdown();
      }
      catch (InterruptedException e) {
        //ignore
      }
    }).start();
    return true;
  }

  @GetMapping("/version")
  public String version() {
    return systemService.getVersion();
  }

  @GetMapping("/features")
  public FeaturesInfo getFeatures() {
    return VPinStudioServer.Features;
  }


  @GetMapping("/badges")
  public List<String> getCompetitionBadges() {
    return systemService.getCompetitionBadges();
  }

  @PostMapping("/text")
  public SystemData getText(@RequestBody SystemData data) {
    File file = new File(data.getPath());
    if (file.exists()) {
      try {
        String s = FileUtils.readFileToString(file, Charset.defaultCharset());
        data.setData(s);
        return data;
      }
      catch (IOException e) {
        LOG.error("Failed to read file {}: {}", data.getPath(), e.getMessage(), e);
      }
    }
    LOG.warn("File {} does not exists.", data.getPath());
    return data;
  }

  @GetMapping("/badge/{name}")
  public ResponseEntity<byte[]> getBadge(@PathVariable("name") String imageName) throws Exception {
    File folder = new File(SystemService.RESOURCES, COMPETITION_BADGES);
    File[] files = folder.listFiles((dir, name) -> URLEncoder.encode(FilenameUtils.getBaseName(name), StandardCharsets.UTF_8).equals(imageName));
    if (files != null) {
      return RequestUtil.serializeImage(files[0]);
    }
    return ResponseEntity.notFound().build();
  }
}
