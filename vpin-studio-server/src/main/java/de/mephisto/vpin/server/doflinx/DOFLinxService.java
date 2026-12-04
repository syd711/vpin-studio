package de.mephisto.vpin.server.doflinx;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.components.ComponentSummary;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.doflinx.DOFLinxSettings;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.util.DateUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.frontend.popper.pupgames.PUPGameImporter;
import de.mephisto.vpin.server.games.BackglassNamingHelper;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.apache.commons.configuration2.INIConfiguration;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Service
public class DOFLinxService implements InitializingBean, PreferenceChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(DOFLinxService.class);

  private final static String DOFLINX_INI = "DOFLinx.INI";
  private final static String DOFLINX_EXE = "DOFLinx.exe";

  private static final int QUIT_TIMEOUT_MS = 8000;
  private static final int KILL_TIMEOUT_MS = 2000;

  @Autowired
  private PreferencesService preferencesService;

  private DOFLinxSettings dofLinxSettings;

  public boolean getDOFLinxAutoStart() {
    return dofLinxSettings.isAutostart();
  }

  public boolean isValid() {
    if (!StringUtils.isEmpty(dofLinxSettings.getInstallationFolder())) {
      File folder = new File(dofLinxSettings.getInstallationFolder());
      return new File(folder, "DOFLinx.exe").exists() && new File(folder, "B2S").exists();
    }
    return false;
  }

  public boolean toggleAutoStart() {
    try {
      dofLinxSettings.setAutostart(!dofLinxSettings.isAutostart());
      preferencesService.savePreference(dofLinxSettings);
      return dofLinxSettings.isAutostart();
    }
    catch (Exception e) {
      LOG.error("Failed to set DOFLinx autostart flag: {}", e.getMessage(), e);
    }
    return false;
  }

  public boolean isRunning() {
    return !getDOFLinxProcesses().isEmpty();
  }

  /**
   * Asks DOFLinx to quit and waits until it has exited, it is only killed if it does not react.
   *
   * @return true if DOFLinx is not running anymore
   */
  public synchronized boolean killDOFLinx() {
    List<ProcessHandle> processes = getDOFLinxProcesses();
    if (processes.isEmpty()) {
      return true;
    }

    File folder = getInstallationFolder();
    if (folder != null && new File(folder, "DOFLinxMsg.exe").exists()) {
      SystemCommandExecutor executor = new SystemCommandExecutor(Arrays.asList("DOFLinxMsg", "QUIT"));
      executor.setDir(folder);
      executor.executeCommandAsync();
      if (!waitForExit(processes, QUIT_TIMEOUT_MS)) {
        // a delayed message must not stop the next instance
        executor.killProcess();
      }
    }

    for (ProcessHandle process : processes) {
      if (process.isAlive()) {
        LOG.warn("DOFLinx did not quit, killing process {}: {}", process.pid(), process.destroyForcibly());
      }
    }
    return waitForExit(processes, KILL_TIMEOUT_MS);
  }

  private static boolean waitForExit(@NonNull List<ProcessHandle> processes, long timeoutMs) {
    try {
      CompletableFuture.allOf(processes.stream().map(ProcessHandle::onExit).toArray(CompletableFuture[]::new)).get(timeoutMs, TimeUnit.MILLISECONDS);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (ExecutionException | TimeoutException e) {
      LOG.info("DOFLinx is still running after {}ms.", timeoutMs);
    }
    return processes.stream().noneMatch(ProcessHandle::isAlive);
  }

  @NonNull
  private static List<ProcessHandle> getDOFLinxProcesses() {
    return ProcessHandle.allProcesses().filter(p -> p.info().command().filter(DOFLinxService::isDOFLinxExe).isPresent()).toList();
  }

  /**
   * Only the file name is checked: DOFLinxConfig.exe and other tools are located in the same folder.
   */
  static boolean isDOFLinxExe(@NonNull String command) {
    return FilenameUtils.getName(command).equalsIgnoreCase(DOFLINX_EXE);
  }

  @Nullable
  public File getInstallationFolder() {
    String installationFolder = dofLinxSettings.getInstallationFolder();
    if (!StringUtils.isEmpty(installationFolder)) {
      return new File(installationFolder);
    }
    return null;
  }

  @NonNull
  public String getGameNameForAltColor(@NonNull Game game) {
    if (game.getEmulator().getType().equals(EmulatorType.ZenFX) || game.getEmulator().getType().equals(EmulatorType.PinballM)) {
      return FilenameUtils.getBaseName(game.getGameName()).replaceAll("Table_", "");
    }

    if (game.getEmulator().getType().equals(EmulatorType.ZenFX3)) {
      GameEmulator emulator = game.getEmulator();
      List<TableDetails> tableDetailList = PUPGameImporter.read(emulator.getType(), emulator.getId());
      Optional<TableDetails> td = tableDetailList.stream().filter(t -> t.getGameName().equals(game.getGameName())).findFirst();
      String baseName = game.getGameDisplayName();
      if (baseName.contains("(")) {
        baseName = baseName.substring(0, baseName.indexOf("(")).trim();
      }

      // see https://github.com/freezy/dmd-extensions?tab=readme-ov-file#game-names
      baseName = baseName.replace("Black Rose", "BlackRose");
      baseName = baseName.replace("Theatre Of Magic", "TheatreOfMagic");
      baseName = baseName.replace("The Champion Pub", "Champion Pub");
      baseName = baseName.replace("The Party Zone", "Party Zone");
      baseName = baseName.replace("Attack From Mars", "Attack from Mars");
      baseName = baseName.replace("Junk Yard", "Junkyard");
      baseName = baseName.replace("Dr. Dude and his Excellent Ray", "Dr Dude");
      baseName = baseName.replace("The Getaway: High Speed 2", "Getaway");
      baseName = baseName.replace("Red and Ted's Road Show", "Roadshow");
      baseName = baseName.replace("''", "");

      String name = baseName.replaceAll(" ", "_");
      if (td.isPresent()) {
        TableDetails tableDetails = td.get();
        if (!StringUtils.isEmpty(tableDetails.getManufacturer())) {
          String manufacturer = tableDetails.getManufacturer();
          manufacturer = manufacturer.toLowerCase().replace("williams", "WMS");
          name = manufacturer.toUpperCase().replaceAll(" ", "_") + "_" + name;
        }
      }
      return name;
    }
    return game.getRom();
  }

  /**
   * @return true if DOFLinx has been launched or was already running
   */
  public synchronized boolean startDOFLinx() {
    try {
      if (isRunning()) {
        LOG.info("DOFLinx is already running.");
        return true;
      }
      if (isValid()) {
        LOG.info("DOFLinx service launches {}", DOFLINX_EXE);
        File folder = new File(dofLinxSettings.getInstallationFolder());
        SystemCommandExecutor executor = new SystemCommandExecutor(List.of(DOFLINX_EXE));
        executor.setDir(folder);
        executor.executeCommandAsync();
        return true;
      }
      LOG.warn("DOFLinx was not started, the installation folder is not valid.");
    }
    catch (Exception e) {
      LOG.error("Failed to launch DOFLinx.exe: {}", e.getMessage(), e);
    }
    return false;
  }

  @Nullable
  public File getBackglassFile(Game game) {
    File backglassesFolder = getBackglassesFolder(game.getEmulator());
    if (backglassesFolder != null && backglassesFolder.exists()) {
      return new File(backglassesFolder, BackglassNamingHelper.getBackglassFileName(game));
    }
    return null;
  }

  @Nullable
  public File getBackglassesFolder(@NonNull GameEmulator gameEmulator) {
    if (isValid()) {
      INIConfiguration configuration = getConfiguration();
      String path = null;
      if (configuration != null) {
        switch (gameEmulator.getType()) {
          case ZenFX3: {
            path = configuration.getString("PATH_FX3_B2S");
            break;
          }
          case ZenFX: {
            path = configuration.getString("PATH_FX_B2S");
            break;
          }
          case PinballM: {
            path = configuration.getString("PATH_LINX_B2S");
            break;
          }
        }
      }

      if (path == null || !new File(path).exists()) {
        return new File(getInstallationFolder(), "B2S");
      }

      return new File(path);
    }
    return null;
  }

  public synchronized boolean restart() {
    return killDOFLinx() && startDOFLinx();
  }

  public ComponentSummary getComponentSummary() {
    ComponentSummary summary = new ComponentSummary();
    summary.setType(ComponentType.doflinx);

    if (isValid()) {
      summary.addEntry("DOFLinx.INI", getDOFLinxINI().getAbsolutePath());
      summary.addEntry(ServerMessages.msg("component.summary.last_modified"), DateUtil.formatDateTime(Instant.ofEpochMilli(getDOFLinxINI().lastModified())));
    }
    else {
      summary.addEntry("DOFLinx.INI", "-");
      summary.addEntry(ServerMessages.msg("component.summary.last_modified"), "-");
    }

    return summary;
  }

  /**
   * DOFLinx reads the file from its own folder or from the "config" folder, where the current releases have it.
   */
  public File getDOFLinxINI() {
    File ini = new File(getInstallationFolder(), DOFLINX_INI);
    File configIni = new File(getInstallationFolder(), "config/" + DOFLINX_INI);
    return !ini.exists() && configIni.exists() ? configIni : ini;
  }

  @Nullable
  private INIConfiguration getConfiguration() {
    File dofLinxINI = getDOFLinxINI();
    if (dofLinxINI.exists()) {
      INIConfiguration config = new INIConfiguration();
      config.setSeparatorUsedInOutput("=");
      config.setSeparatorUsedInInput("=");
      config.setCommentLeadingCharsUsedInInput("#");

      try (FileReader fileReader = new FileReader(dofLinxINI, StandardCharsets.UTF_8)) {
        config.read(fileReader);
      }
      catch (Exception e) {
        LOG.error("Failed to read: {}: {}", dofLinxINI.getAbsolutePath(), e.getMessage(), e);
      }

      return config;
    }
    return null;
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) {
    if (propertyName.equals(PreferenceNames.DOFLINX_SETTINGS)) {
      this.dofLinxSettings = preferencesService.getJsonPreference(PreferenceNames.DOFLINX_SETTINGS, DOFLinxSettings.class);
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    try {
      preferencesService.addChangeListener(this);
      preferenceChanged(PreferenceNames.DOFLINX_SETTINGS, null, null);
      if (dofLinxSettings.isAutostart() && !OSUtil.isWindows()) {
        LOG.info("DOFLinx is only available on Windows, autostart skipped.");
      }
      else if (dofLinxSettings.isAutostart()) {
        LOG.info("DOFLinx autostart result: {}", startDOFLinx());
      }
      else {
        LOG.info("Autostart for DOFLinx not enabled.");
      }
    }
    catch (Exception e) {
      LOG.error("DOFLinx service initialization failed: {}", e.getMessage(), e);
    }
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
