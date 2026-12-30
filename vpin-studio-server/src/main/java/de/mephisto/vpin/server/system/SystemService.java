package de.mephisto.vpin.server.system;

import com.zaxxer.hikari.HikariDataSource;
import de.mephisto.vpin.commons.MonitorInfoUtil;
import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.commons.utils.VpxPlayerWindow;
import de.mephisto.vpin.commons.utils.controller.GameController;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.system.FeaturesInfo;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.system.NVRamsInfo;
import de.mephisto.vpin.restclient.system.OperatingSystem;
import de.mephisto.vpin.restclient.system.ScoringDB;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.ServerUpdatePreProcessing;
import de.mephisto.vpin.server.VPinStudioException;
import de.mephisto.vpin.server.VPinStudioServer;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.inputs.InputEventService;
import de.mephisto.vpin.server.inputs.ShutdownThread;
import de.mephisto.vpin.server.mania.ManiaService;
import de.mephisto.vpin.server.pinemhi.PINemHiService;
import de.mephisto.vpin.server.util.VersionUtil;
import de.mephisto.vpin.server.util.WindowsUtil;
import de.mephisto.vpin.server.highscores.HighscoreMonitoringService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import javafx.application.Platform;
import java.awt.GraphicsEnvironment;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Service;

import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.nio.charset.Charset;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class SystemService extends SystemInfo implements InitializingBean, ApplicationContextAware {
  private final static Logger LOG = LoggerFactory.getLogger(SystemService.class);

  public static final String COMPETITION_BADGES = "competition-badges";

  public static final String RAW_MEDIA_FOLDER = "media-raw/";

  public static final String DEFAULT_BACKGROUND = "background.png";
  public static final String PREVIEW = "preview.png";
  public static final String DMD = "dmd.png";


  private static Robot robot;

  static {
    try {
      boolean isHeadless = GraphicsEnvironment.isHeadless();
      if (!isHeadless) {
        robot = new Robot();
      }
    }
    catch (Throwable e) {
      // an unreachable display throws an AWTError rather than an AWTException
      LOG.error("Failed to create robot: {}", e.getMessage());
    }
  }

  private File pinupInstallationFolder;
  private File pinballXInstallationFolder;
  private File pinballYInstallationFolder;

  private File standaloneInstallationFolder;
  private File standaloneConfigFile;

  private File systemPropertiesFile;

  private File backglassServerFolder;
  private File vpxInstallationFolder;

  private File backupFolder;

  private FrontendType frontendType = FrontendType.Popper;

  @Value("${system.properties}")
  private String systemProperties;

  @Value("${server.port}")
  private int port;

  @Value("${spring.lifecycle.timeout-per-shutdown-phase:30s}")
  private Duration lifecycleShutdownTimeout;

  private ScoringDB db;

  private ApplicationContext context;

  @Override
  public File resolveVpxExe() {
    File vpxExe = super.resolveVpxExe();
    if ((vpxExe == null || !vpxExe.exists()) && getVpxFolder() != null) {
      vpxExe = new File(getVpxFolder(), OSUtil.isWindows() ? "VPinballX.exe" : "VPinballX_BGFX");
    }
    return vpxExe;
  }

  private void initBaseFolders() throws VPinStudioException {
    try {
      // On Linux, always use system-linux.properties instead of system.properties, unless a
      // test profile already selected a different name (system-test, system-pinballX, ...).
      String propertiesName = systemProperties;
      boolean linuxDefaultProfile = OSUtil.isLinux() && DEFAULT_SYSTEM_PROPERTIES_NAME.equals(systemProperties);
      if (linuxDefaultProfile) {
        propertiesName = LINUX_SYSTEM_PROPERTIES_NAME;
        LOG.info("Running on Linux, using {}.properties", propertiesName);
      }

      File propertiesFile = new File(RESOURCES, propertiesName.endsWith(".properties") ? propertiesName : propertiesName + ".properties");
      this.systemPropertiesFile = propertiesFile;
      PropertiesStore store = PropertiesStore.create(propertiesFile);

      if (linuxDefaultProfile) {
        validateLinuxProperties(store, propertiesFile);
      }

      // Determination of the installed Frontend
      //Standalone Folder
      if (store.containsNonEmptyKey(STANDALONE_INSTALLATION_DIR)) {
        this.standaloneInstallationFolder = new File(store.get(STANDALONE_INSTALLATION_DIR));
        frontendType = FrontendType.Standalone;

        if (store.containsNonEmptyKey(STANDALONE_CONFIG_FILE)) {
          this.standaloneConfigFile = new File(store.get(STANDALONE_CONFIG_FILE));
        }
      }

      //PinballX Folder
      if (store.containsNonEmptyKey(PINBALLX_INSTALLATION_DIR)) {
        this.pinballXInstallationFolder = new File(store.get(PINBALLX_INSTALLATION_DIR));
        frontendType = FrontendType.PinballX;
      }
      //PinballY Folder
      if (store.containsNonEmptyKey(PINBALLY_INSTALLATION_DIR)) {
        this.pinballYInstallationFolder = new File(store.get(PINBALLY_INSTALLATION_DIR));
        frontendType = FrontendType.PinballY;
      }
      //PinUP Popper Folder
      if (store.containsNonEmptyKey(PINUP_SYSTEM_INSTALLATION_DIR)) {
        this.pinupInstallationFolder = new File(store.get(PINUP_SYSTEM_INSTALLATION_DIR));
        frontendType = FrontendType.Popper;
      }
      else {
        // for non PinupPopper users, initialize pinupInstallationFolder from player
        this.pinupInstallationFolder = resolvePinupPlayerFolder();
      }

      //VPinMAME Folder
      if (store.containsNonEmptyKey(VPX_INSTALLATION_DIR)) {
        this.vpxInstallationFolder = new File(store.get(VPX_INSTALLATION_DIR));
      }

      // Popper, PinballX and PinballY are all Windows-only frontends, so they can never actually
      // run on a non-Windows server (this also protects against the FrontendType.Popper default
      // when no frontend-specific installation directory has been configured at all)
      if (!OSUtil.isWindows() && !frontendType.equals(FrontendType.Standalone)) {
        LOG.warn("Frontend type {} is not supported on non-Windows systems, falling back to {}.", frontendType, FrontendType.Standalone);
        frontendType = FrontendType.Standalone;
      }

      // now that frontend is determined, activate or deactivate features
      frontendType.apply(Features);
      if (!OSUtil.isWindows()) {
        Features.disableWindowsOnlyFeatures(OSUtil.isLinux());
      }
      // Possibly override features from system
      apply(Features, store.get(SYSTEM_FEATURES_ON), true);
      apply(Features, store.get(SYSTEM_FEATURES_OFF), false);

      File extractionFolder = getRawImageExtractionFolder();
      if (!extractionFolder.exists()) {
        if (!extractionFolder.mkdirs()) {
          LOG.error("Failed to create b2s image directory {}", extractionFolder.getAbsolutePath());
        }
      }

      this.backupFolder = new File(RESOURCES, "backups");
      if (!this.backupFolder.exists() && !this.backupFolder.mkdirs()) {
        LOG.error("Failed to create backup folder {}", this.backupFolder.getAbsolutePath());
      }

      // B2S Server is not installed in Standalone mode
      if (!frontendType.equals(FrontendType.Standalone)) {

        if (store.containsKey(B2SSERVER_INSTALLATION_DIR) && !StringUtils.isEmpty(store.get(B2SSERVER_INSTALLATION_DIR))) {
          this.backglassServerFolder = new File(store.get(B2SSERVER_INSTALLATION_DIR));
        }
        else {
          this.backglassServerFolder = resolveBackglassServerFolder();
        }
      }
    }
    catch (LinuxConfigurationException e) {
      throw e;
    }
    catch (Exception e) {
      String msg = "Failed to initialize base folders: " + e.getMessage();
      LOG.error(msg, e);
      throw new VPinStudioException(msg, e);
    }
  }

  /**
   * The server on Linux only supports Standalone mode. Rather than start half-configured when
   * resources/system-linux.properties is missing or one of its values does not resolve to an
   * existing file or folder, collect every problem and stop the server with a single message.
   */
  private void validateLinuxProperties(@NonNull PropertiesStore store, @NonNull File propertiesFile) throws LinuxConfigurationException {
    List<String> errors = new ArrayList<>();

    if (!propertiesFile.exists()) {
      errors.add("the file does not exist. Create it, starting from the template resources/system-linux.properties (see LINUX-SERVER.md).");
    }
    else if (!store.containsNonEmptyKey(STANDALONE_INSTALLATION_DIR)) {
      errors.add(STANDALONE_INSTALLATION_DIR + " is required and must point to the VPX standalone installation folder.");
    }
    else {
      File installDir = new File(store.get(STANDALONE_INSTALLATION_DIR));
      if (!installDir.isDirectory()) {
        errors.add(STANDALONE_INSTALLATION_DIR + " (\"" + store.get(STANDALONE_INSTALLATION_DIR) + "\") does not exist or is not a directory.");
      }

      if (store.containsNonEmptyKey(STANDALONE_EXECUTABLE)) {
        String configured = store.get(STANDALONE_EXECUTABLE);
        File exe = new File(configured);
        if (!exe.isAbsolute()) {
          exe = new File(installDir, configured);
        }
        if (!exe.isFile()) {
          errors.add(STANDALONE_EXECUTABLE + " (\"" + configured + "\") does not resolve to an existing file.");
        }
      }

      if (store.containsNonEmptyKey(STANDALONE_TABLES_DIR)) {
        File tablesDir = new File(store.get(STANDALONE_TABLES_DIR));
        if (!tablesDir.isDirectory()) {
          errors.add(STANDALONE_TABLES_DIR + " (\"" + store.get(STANDALONE_TABLES_DIR) + "\") does not exist or is not a directory.");
        }
      }

      if (store.containsNonEmptyKey(STANDALONE_CONFIG_FILE)) {
        File configFile = new File(store.get(STANDALONE_CONFIG_FILE));
        File parent = configFile.getParentFile();
        if (parent == null || !parent.isDirectory()) {
          errors.add(STANDALONE_CONFIG_FILE + " (\"" + store.get(STANDALONE_CONFIG_FILE) + "\") is not in an existing folder.");
        }
      }
    }

    if (!errors.isEmpty()) {
      String msg = "Invalid Linux server configuration in " + propertiesFile.getAbsolutePath() + ":\n  - " + String.join("\n  - ", errors);
      throw new LinuxConfigurationException(msg);
    }
  }

  public FrontendType getFrontendType() {
    return frontendType;
  }

  public void setFrontendType(FrontendType frontendType) {
    this.frontendType = frontendType;
  }

  private void logSystemInfo() {
    LOG.info("********************************* Installation Overview ***********************************************");
    LOG.info(formatPathLog("Locale", Locale.getDefault().getDisplayName()));
    LOG.info(formatPathLog("TimeZone", TimeZone.getDefault().getDisplayName()));
    LOG.info(formatPathLog("Charset", Charset.defaultCharset().displayName()));
    LOG.info(formatPathLog("Frontend Type", this.getFrontendType().name()));
    if (pinupInstallationFolder != null) {
      LOG.info(formatPathLog("PinupSystem Folder", this.pinupInstallationFolder));
    }
    if (pinballXInstallationFolder != null) {
      LOG.info(formatPathLog("PinballX Folder", this.pinballXInstallationFolder));
    }
    if (pinballYInstallationFolder != null) {
      LOG.info(formatPathLog("PinballY Folder", this.pinballYInstallationFolder));
    }
    if (standaloneInstallationFolder != null) {
      LOG.info(formatPathLog("Standalone VPX Folder", this.standaloneInstallationFolder));
      LOG.info(formatPathLog("Standalone Config File", this.standaloneConfigFile));
    }
    LOG.info(formatPathLog("B2S Server", this.getBackglassServerFolder()));
    LOG.info(formatPathLog("Pinemhi Command", this.getPinemhiCommandFile()));
    LOG.info(formatPathLog("B2S Extraction Folder", this.getRawImageExtractionFolder()));
    LOG.info(formatPathLog("Service Version", VPinStudioServer.class.getPackage().getImplementationVersion()));
    LOG.info("*******************************************************************************************************");
  }

  public static String formatPathLog(String label, String value) {
    return formatPathLog(label, value, null, null);
  }

  private static String formatPathLog(String label, @Nullable File file) {
    if (file == null) {
      return formatPathLog(label, "-");
    }
    return formatPathLog(label, file.getAbsolutePath(), file.exists(), file.canRead());
  }

  public File getRawImageExtractionFolder() {
    return new File(RESOURCES, RAW_MEDIA_FOLDER);
  }

  public File getBackupFolder() {
    return backupFolder;
  }

  public File getBackglassServerFolder() {
    return backglassServerFolder;
  }

  public File getVpxFolder() {
    return vpxInstallationFolder;
  }

  private static String formatPathLog(String label, String value, Boolean exists, Boolean readable) {
    StringBuilder b = new StringBuilder(label);
    b.append(":");
    while (b.length() < 33) {
      b.append(" ");
    }
    b.append(value);

    if (exists != null) {
      while (b.length() < 89) {
        b.append(" ");
      }
      if (!exists) {
        b.append("   [NOT FOUND]");
      }
      else if (!readable) {
        b.append("[NOT READABLE]");
      }
      else {
        b.append("          [OK]");
      }
    }
    return b.toString();
  }

  @NonNull
  public File getPinemhiCommandFile() {
    return PINemHiService.getPinemhiExe();
  }

  public File getResettedNVRamsFolder() {
    return new File(RESOURCES, "nvrams");
  }

  @SuppressWarnings("unused")
  public Dimension getScreenSize() {
    return Toolkit.getDefaultToolkit().getScreenSize();
  }

  public File getPinupInstallationFolder() {
    return pinupInstallationFolder;
  }

  public File getPinballXInstallationFolder() {
    return pinballXInstallationFolder;
  }

  public File getPinballYInstallationFolder() {
    return pinballYInstallationFolder;
  }

  public File getStandaloneInstallationFolder() {
    return standaloneInstallationFolder;
  }

  public File getStandaloneConfigFile() {
    return standaloneConfigFile;
  }

  /**
   * @param standaloneInstallationFolder the folder of the default emulator, which may not be the one of the system properties anymore
   */
  public void setStandaloneInstallationFolder(File standaloneInstallationFolder) {
    this.standaloneInstallationFolder = standaloneInstallationFolder;
  }

  /**
   * @return the current content of the system properties file this server has been started with
   */
  @NonNull
  public PropertiesStore getSystemProperties() {
    return PropertiesStore.create(systemPropertiesFile);
  }

  public int getServerPort() {
    return port;
  }

  private void apply(FeaturesInfo features, String values, boolean enabled) {
    if (StringUtils.isNotEmpty(values)) {
      for (String value : StringUtils.split(values, ",")) {
        try {
          Field activeField = features.getClass().getDeclaredField(value.trim());
          activeField.setAccessible(true);
          activeField.setBoolean(features, enabled);
          LOG.info("{} feature {}", enabled ? "Enabled" : "Disabled", value.trim());
        }
        catch (Exception e) {
          LOG.error("Cannot change feature {} : {}", value.trim(), e.getMessage());
        }
      }
    }
  }

  /**
   * Checks to see if a specific port is available.
   *
   * @param port the port to check for availability
   */
  public static boolean isAvailable(int port) {
    ServerSocket ss = null;
    DatagramSocket ds = null;
    try {
      ss = new ServerSocket(port);
      ss.setReuseAddress(true);
      ds = new DatagramSocket(port);
      ds.setReuseAddress(true);
      return true;
    }
    catch (IOException e) {
      //ignore
    }
    finally {
      if (ds != null) {
        ds.close();
      }

      if (ss != null) {
        try {
          ss.close();
        }
        catch (IOException e) {
          /* should not be thrown */
        }
      }
    }

    return false;
  }


  public String getVersion() {
    return VersionUtil.getVersion();
  }

  public OperatingSystem getOperatingSystem() {
    if (OSUtil.isWindows()) {
      return OperatingSystem.WINDOWS;
    }
    if (OSUtil.isMac()) {
      return OperatingSystem.MAC;
    }
    if (OSUtil.isLinux()) {
      return OperatingSystem.LINUX;
    }
    return OperatingSystem.UNKNOWN;
  }

  public List<String> getCompetitionBadges() {
    File folder = new File(RESOURCES, COMPETITION_BADGES);
    File[] files = folder.listFiles((dir, name) -> name.endsWith("png"));
    if (files != null) {
      return Arrays.stream(files).sorted().map(f -> FilenameUtils.getBaseName(f.getName())).collect(Collectors.toList());
    }
    return Collections.emptyList();
  }

  public File getBadgeFile(String badge) {
    File folder = new File(RESOURCES, COMPETITION_BADGES);
    return new File(folder, badge + ".png");
  }

  /**
   * Asks the process to close its windows, so that it can save its data, and waits until it has exited.
   *
   * @param exeName the name of the executable, e.g. "PinVol.exe"
   * @return true if the process is not running anymore
   */
  public boolean closeProcess(String exeName, long timeoutMs) {
    if (!OSUtil.isWindows()) {
      return !isProcessRunning(exeName);
    }
    try {
      SystemCommandExecutor executor = new SystemCommandExecutor(Arrays.asList("taskkill", "/IM", exeName), false);
      executor.setIgnoreError(true);
      executor.executeCommand();

      long deadline = System.currentTimeMillis() + timeoutMs;
      while (isProcessRunning(exeName) && System.currentTimeMillis() < deadline) {
        Thread.sleep(100);
      }
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (Exception e) {
      LOG.warn("Failed to close {}: {}", exeName, e.getMessage());
    }
    return !isProcessRunning(exeName);
  }

  public boolean killProcesses(String name) {
    List<ProcessHandle> filteredProceses = ProcessHandle.allProcesses()
        .filter(p -> p.info().command().isPresent() && (p.info().command().get().contains(name)))
        .toList();
    boolean success = false;
    for (ProcessHandle process : filteredProceses) {
      String cmd = process.info().command().get();
      boolean b = process.destroyForcibly();
      LOG.info("Destroyed process '{}', result: {}", cmd, b);
      if (!success && b) {
        success = true;
      }
    }
    return !isProcessRunning(name);
  }

  public boolean isProcessRunning(String name) {
    List<ProcessHandle> filteredProceses = ProcessHandle.allProcesses()
        .filter(p -> p.info().command().isPresent() && (p.info().command().get().contains(name)))
        .toList();
    return !filteredProceses.isEmpty();
  }

  public boolean isPinUPPopperRunning() {
    return isProcessRunning("PinUPMenu");
  }

  public static List<ProcessHandle> getProcesses() {
    return ProcessHandle.allProcesses()
        .filter(p -> p.info().command().isPresent()).collect(Collectors.toList());
  }

  public boolean isWindowOpened(String name) {
    return WindowsUtil.isWindowOpened(name);
  }

  public static void main(String[] args) {
    System.out.println(SystemService.isPinballEmulatorRunning());
  }

  public boolean isFrontendOrEmulatorRunning() {
    boolean frontendRunning = false;
    if(getFrontendType() != null && getFrontendType().equals(FrontendType.Popper)) {
      frontendRunning = isPinUPPopperRunning();
    }
    return frontendRunning || SystemService.isPinballEmulatorRunning();
  }

  /**
   * Called periodically and while a table is played, so it must stay cheap: the VPX check is a window
   * lookup that short-circuits everything else, the other emulators are detected with a single pass over the
   * process list. ProcessHandle#info() is not cached and opens the process (reading its command line) on every
   * call, so it is invoked exactly once per process.
   */
  public static boolean isPinballEmulatorRunning() {
    if (isVPXRunning()) {
      return true;
    }
    return isProcessFileNameMatching(fileName -> isFPProcess(fileName) || isMameProcess(fileName)
        || isZenProcess(fileName) || isZaccariaProcess(fileName))
        || WindowsUtil.isProcessRunning(FP_WINDOW_TITLE);
  }

  public static boolean isFPRunning() {
    return isProcessFileNameMatching(SystemService::isFPProcess) || WindowsUtil.isProcessRunning(FP_WINDOW_TITLE);
  }

  public static boolean isVPXRunning() {
    if (!OSUtil.isWindows()) {
      //there is no window title lookup, the player is the only window of the standalone builds
      return isProcessFileNameMatching(SystemService::isVPXProcess);
    }
    return VpxPlayerWindow.isOpen();
  }

  /**
   * Whether a VPX build rendering with OpenGL (e.g. VPinballX_GL64.exe) is running.
   */
  public static boolean isVPXGLRunning() {
    return isProcessFileNameMatching(fileName -> fileName.startsWith("vpinball") && isGlExecutableName(fileName));
  }

  /**
   * Whether the given executable name (or path) is an OpenGL build, e.g. VPinballX_GL.exe or VPinballXGL64.exe.
   * Only the file name is checked, so folders like "Global" don't match.
   */
  public static boolean isGlExecutableName(@Nullable String exe) {
    if (exe == null) {
      return false;
    }
    String fileName = exe.substring(Math.max(exe.lastIndexOf('\\'), exe.lastIndexOf('/')) + 1).toLowerCase();
    return fileName.contains("_gl") || fileName.matches(".*gl(64)?(\\.exe)?");
  }

  private final static String FP_WINDOW_TITLE = "Future Pinball";

  /**
   * @param matcher receives the lower-cased executable file name of every process
   */
  private static boolean isProcessFileNameMatching(@NonNull Predicate<String> matcher) {
    return ProcessHandle.allProcesses().anyMatch(p -> {
      Optional<String> command = p.info().command();
      if (command.isEmpty()) {
        return false;
      }
      String cmdName = command.get();
      String fileName = cmdName.substring(Math.max(cmdName.lastIndexOf('\\'), cmdName.lastIndexOf('/')) + 1).toLowerCase();
      if (matcher.test(fileName)) {
        LOG.debug("Found active emulator process: {}", fileName);
        return true;
      }
      return false;
    });
  }

  static boolean isVPXProcess(@NonNull String fileName) {
    return fileName.startsWith("vpinballx");
  }

  private static boolean isFPProcess(@NonNull String fileName) {
    //FP tables are launched via BAM's FPLoader.exe by default (see FPCommandLineService/EmulatorFactory),
    //not "Future Pinball.exe", so both process names must be matched to reliably detect an active table.
    return fileName.contains("future pinball") || fileName.contains("fploader");
  }

  private static boolean isMameProcess(@NonNull String fileName) {
    return fileName.contains("mame");
  }

  private static boolean isZenProcess(@NonNull String fileName) {
    return fileName.contains("pinballfx") || fileName.contains("pinball fx") || fileName.contains("pinballm");
  }

  private static boolean isZaccariaProcess(@NonNull String fileName) {
    return fileName.contains("zaccaria");
  }

  /**
   * Reads the monitors again, they may have been turned on after the server has been started.
   */
  public void refreshMonitorInfos() {
    MonitorInfoUtil.refresh();
  }

  public List<MonitorInfo> getMonitorInfos() {
    List<MonitorInfo> monitors = MonitorInfoUtil.getMonitors();

//    //for pinup popper, all monitors left to the primary are irrelevant
//    if (frontendType.equals(FrontendType.Popper)) {
//      boolean primaryFound = false;
//      List<MonitorInfo> filtered = new ArrayList<>();
//      for (MonitorInfo monitor : monitors) {
//        if (!monitor.isPrimary() && !primaryFound) {
//          continue;
//        }
//
//        if (monitor.isPrimary()) {
//          primaryFound = true;
//        }
//        filtered.add(monitor);
//      }
//
//      monitors = filtered;
//    }
    return monitors;
  }

  public boolean isPrimaryMonitorRotated() {
    List<MonitorInfo> monitorInfos = getMonitorInfos();
    boolean rotate = false;
    Optional<MonitorInfo> first = monitorInfos.stream().filter(m -> m.isPrimary() && !m.isPortraitMode()).findFirst();
    if (first.isPresent()) {
      rotate = true;
    }
    return rotate;
  }

  public MonitorInfo getMonitor(int monitor) {
    List<MonitorInfo> monitors = MonitorInfoUtil.getMonitors();
    if (monitor < monitors.size()) {
      return monitors.get(monitor);
    }
    return null;
  }

  /**
   * Find a monitor by the windows index (used in VPX),
   * TODO how to match it with MonitorInfoUtils.getMonitor(), this is still unknown, uses getId() for time being but incorrect
   */
  public MonitorInfo getMonitorFromOS(int monitor) {
    List<MonitorInfo> monitors = MonitorInfoUtil.getMonitors();
    for (MonitorInfo monitorInfo : monitors) {
      if (monitorInfo.getId() == monitor) {
        return monitorInfo;
      }
    }
    return null;
  }


  /**
   * Checks to see if a specific port is available.
   *
   * @param port the port to check for availability
   */
  public static boolean available(int port) {
    ServerSocket ss = null;
    DatagramSocket ds = null;
    try {
      ss = new ServerSocket(port);
      ss.setReuseAddress(true);
      ds = new DatagramSocket(port);
      ds.setReuseAddress(true);
      return true;
    }
    catch (IOException e) {
      //ignore
    }
    finally {
      if (ds != null) {
        ds.close();
      }

      if (ss != null) {
        try {
          ss.close();
        }
        catch (IOException e) {
          /* should not be thrown */
        }
      }
    }

    return false;
  }

  public boolean waitForProcess(String name, int seconds) {
    return waitForProcess(name, seconds, 0);
  }

  public boolean waitForProcess(String name, int seconds, int postDelayMs) {
    return waitFor(() -> isProcessRunning(name), "process : " + name, seconds, postDelayMs);
  }

  public boolean waitForWindow(String name, int seconds, int postDelayMs) {
    return waitFor(() -> isWindowOpened(name), "window : " + name, seconds, postDelayMs);
  }

  public boolean waitFor(Supplier<Boolean> isRunning, String name, int seconds, int postDelayMs) {
    try {
      ExecutorService executor = Executors.newSingleThreadExecutor();
      Future<Boolean> submit = executor.submit(new Callable<Boolean>() {
        @Override
        public Boolean call() throws Exception {
          while (!isRunning.get()) {
            Thread.sleep(1000);
          }
          LOG.info("Found waiting for {}", name);
          if (postDelayMs > 0) {
            Thread.sleep(postDelayMs);
          }
          return true;
        }
      });
      return submit.get(seconds, TimeUnit.SECONDS);
    }
    catch (Exception e) {
      LOG.error("Waiting for {}, failed: {}", name, e.getMessage());
    }
    return false;
  }

  public boolean setMaintenanceMode(boolean enabled) {
    if (ServerFX.getInstance() != null && !GraphicsEnvironment.isHeadless()) {
      Platform.runLater(() -> {
        ServerFX.getInstance().setMaintenanceVisible(enabled);
      });
    }
    return enabled;
  }

  public void shutdown() {
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Future<?> submit = executor.submit(new Runnable() {
        @Override
        public void run() {
          try {
            Thread.currentThread().setName("VPin Studio Shutdown Thread");
            ServerFX.getInstance().shutdown();

            GameController.getInstance().shutdown();

            InputEventService inputEventService = context.getBean(InputEventService.class);
            inputEventService.shutdown();

            CompetitionService competitionService = context.getBean(CompetitionService.class);
            competitionService.shutdown();

            ManiaService maniaService = context.getBean(ManiaService.class);
            maniaService.shutdown();

            HighscoreMonitoringService monitoringService = context.getBean(HighscoreMonitoringService.class);
            monitoringService.shutdown();

            HikariDataSource dataSource = (HikariDataSource) context.getBean("dataSource");
            dataSource.close();
            LOG.info("Database connection has been closed.");
          }
          catch (Exception e) {
            LOG.error("Shutdown failed: {}", e.getMessage());
          }
        }
      });

      submit.get(3, TimeUnit.SECONDS);
    }
    catch (Exception e) {
      LOG.error("Server Shutdown Error: {}", e.getMessage(), e);
    }
    finally {
      executor.shutdownNow();
    }

    ExecutorService contextCloseExecutor = Executors.newSingleThreadExecutor();
    try {
      SpringApplication.exit(context, () -> 0);
      long contextCloseTimeoutSeconds = lifecycleShutdownTimeout.getSeconds() + 5;
      contextCloseExecutor.submit(() -> {
        try {
          ((ConfigurableApplicationContext) context).close();
        }
        catch (Exception e) {
          LOG.error("Server Context Shutdown failed: {}", e.getMessage());
        }
      }).get(contextCloseTimeoutSeconds, TimeUnit.SECONDS);
    }
    catch (Exception e) {
      LOG.error("Server Context Shutdown failed: {}", e.getMessage());
    }
    finally {
      contextCloseExecutor.shutdownNow();
    }

    System.exit(0);
  }

  public void systemShutdown() {
    ShutdownThread.shutdownSystem();
  }

  /**
   * e.g. KeyEvent.VK_P
   */
  public void sendKey(int keyCode) {
    robot.keyPress(keyCode);
    try {
      Thread.sleep(100);
    }
    catch (InterruptedException ex) {
      //ignore
    }
    robot.keyRelease(keyCode);
  }

  public File getComponentArchiveFolder(ComponentType type) {
    File folder = new File(RESOURCES, "component-archives/");
    if (!folder.exists()) {
      folder.mkdirs();
    }
    folder = new File(folder, type.name() + "/");
    if (!folder.exists()) {
      folder.mkdirs();
    }
    return folder;
  }

  public ScoringDB getScoringDatabase() {
    if (db == null) {
      db = new ScoringDB();
    }
    return db;
  }

  private void loadingScoringDB() {
    db = ScoringDB.load();
  }

  private static File getScoringDBFile() {
    return new File(RESOURCES, ScoringDB.SCORING_DB_NAME);
  }

  @Override
  public void setApplicationContext(ApplicationContext context) throws BeansException {
    this.context = context;
  }

  public String backup() {
    File source = new File(RESOURCES, "vpin-studio.db");
    DateTimeFormatter df = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss").withZone(ZoneId.systemDefault());
    String name = FilenameUtils.getBaseName(source.getName()) + "_" + df.format(Instant.now()) + ".db";
    File targetFolder = new File(RESOURCES, "backups/");
    File target = new File(targetFolder, name);
    try {
      targetFolder.mkdirs();
      FileUtils.copyFile(source, target);
    }
    catch (IOException e) {
      LOG.error("Failed to backup DB: {}", e.getMessage(), e);
    }
    return target.getName();
  }

  public NVRamsInfo resetNvRams() {
    return ServerUpdatePreProcessing.synchronizeNVRams(true);
  }

  public List<String> getNvRamIndex() {
    try {
      List<String> index = ServerUpdatePreProcessing.getNVRamIndex();
      return index != null ? index : Collections.emptyList();
    }
    catch (IOException e) {
      LOG.error("Failed to download nvram index: {}", e.getMessage(), e);
      return Collections.emptyList();
    }
  }

  public boolean resetNvRam(String nvRam) {
    if (!nvRam.matches("[\\w.-]+") || nvRam.contains("..")) {
      LOG.warn("Rejected invalid nvram name \"{}\"", nvRam);
      return false;
    }
    return ServerUpdatePreProcessing.synchronizeNVRam(nvRam, true);
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    try {
      if (!available(port)) {
        LOG.warn("----------------------------------------------");
        LOG.warn("Instance already running, terminating server.");
        LOG.warn("==============================================");
        this.shutdown();
        return;
      }

      this.loadingScoringDB();
      new Thread(() -> {
        Thread.currentThread().setName("ScoringDB Updater");
        if (!new File("./").getAbsolutePath().contains("workspace")) {
          ScoringDB.update();
        }
        this.loadingScoringDB();
      }).start();

      initBaseFolders();
      logSystemInfo();
    }
    catch (LinuxConfigurationException e) {
      LOG.error("----------------------------------------------");
      LOG.error(e.getMessage());
      LOG.error("Stopping the server.");
      LOG.error("==============================================");
      this.shutdown();
      return;
    }
    catch (Exception e) {
      LOG.error("Failed to initialize system service: {}", e.getMessage(), e);
    }
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}