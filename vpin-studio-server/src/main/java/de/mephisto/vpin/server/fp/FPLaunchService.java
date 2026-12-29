package de.mephisto.vpin.server.fp;

import de.mephisto.vpin.commons.utils.WinRegistry;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.fp.FuturePinballSettings;
import de.mephisto.vpin.restclient.fp.FuturePinballSettings.DmdExtMode;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Prepares the start of Future Pinball tables like the launch and close scripts of PinUP Popper do: the backbox and the
 * arcade mode are disabled and DOFLinx is closed for PinEvent tables, dmdext is started for the external DMD.
 * Everything is reverted once Future Pinball has exited.
 */
@Service
public class FPLaunchService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(FPLaunchService.class);

  static final String REGISTRY_KEY = "Software\\Future Pinball\\GamePlayer";
  /**
   * The backbox of Future Pinball covers the PUP pack, unless both are disabled.
   */
  static final List<String> BACKBOX_VALUES = List.of("ArcadeMode", "SecondMonitorEnable");

  static final String TAG_PIN_EVENT = "PinEvent";
  static final String TAG_DMDEXT = "FP_DMDExt";
  static final String TAG_NO_DMDEXT = "NO_DMDExt";

  private static final String DMDEXT_EXE = "dmdext.exe";
  private static final String DMD_DEVICE_INI = "DmdDevice.ini";
  private static final String STATE_DOFLINX = "doflinx";

  private static final long START_TIMEOUT_MS = 60000;
  private static final long POLL_INTERVAL_MS = 1000;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private DOFLinxService dofLinxService;

  @Lazy
  @Autowired
  private VPinMameService vPinMameService;

  /**
   * What has to be reverted. Stored in a file, because the server may be restarted while the table is running.
   */
  private File stateFile = new File(SystemService.RESOURCES, "fp-launch.properties");

  @Nullable
  private SystemCommandExecutor dmdExt;

  /**
   * Incremented by every launch, so the monitor of an older one does not revert the current one.
   */
  private int launchId = 0;

  /**
   * @param popper true if the table data has the custom launch parameters of Popper, they decide alone then
   */
  public synchronized void prepareLaunch(@NonNull Game game, @Nullable TableDetails tableDetails, boolean popper) {
    if (!OSUtil.isWindows()) {
      return;
    }
    //the previous table may have been terminated for this one
    revert();
    launchId++;

    try {
      if (isPinEvent(game, tableDetails, popper)) {
        LOG.info("\"{}\" is started as PinEvent table: no backbox, no arcade mode and no DOFLinx.", game.getGameDisplayName());
        preparePinEvent();
      }
      FuturePinballSettings settings = preferencesService.getJsonPreference(PreferenceNames.FUTURE_PINBALL_SETTINGS, FuturePinballSettings.class);
      if (isDmdExtEnabled(settings.getDmdExtMode(), game, tableDetails)) {
        startDmdExt(game);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to prepare the launch of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Reverts the preparations once Future Pinball has exited.
   */
  public synchronized void monitorLaunch() {
    if (!stateFile.exists() && dmdExt == null) {
      return;
    }
    int id = launchId;
    Thread monitor = new Thread(() -> {
      try {
        waitForExit();
      }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
      synchronized (this) {
        if (id == launchId) {
          revert();
        }
      }
    }, "Future Pinball Launch Monitor");
    monitor.setDaemon(true);
    monitor.start();
  }

  static boolean isPinEvent(@NonNull Game game, @Nullable TableDetails tableDetails, boolean popper) {
    if (tableDetails != null && TAG_PIN_EVENT.equals(StringUtils.trim(tableDetails.getLaunchCustomVar()))) {
      return true;
    }
    if (popper) {
      return false;
    }
    if (game.getFpPinEvent() != null) {
      return game.getFpPinEvent();
    }
    return !StringUtils.isEmpty(game.getPupPackName()) && !game.isPupPackDisabled();
  }

  static boolean isDmdExtEnabled(@NonNull DmdExtMode mode, @NonNull Game game, @Nullable TableDetails tableDetails) {
    String tag = tableDetails != null ? StringUtils.trim(tableDetails.getCustom2()) : null;
    Boolean table = game.getFpDmdExt();
    if (TAG_DMDEXT.equals(tag)) {
      table = true;
    }
    else if (TAG_NO_DMDEXT.equals(tag)) {
      table = false;
    }

    return switch (mode) {
      case OFF -> false;
      case ALL -> !Boolean.FALSE.equals(table);
      case SELECTED -> Boolean.TRUE.equals(table);
    };
  }

  private void preparePinEvent() throws IOException {
    Properties state = new Properties();
    Map<String, Object> values = readRegistry();
    for (String name : BACKBOX_VALUES) {
      Object value = values.get(name);
      if (!Integer.valueOf(0).equals(value)) {
        state.setProperty(name, value instanceof Integer ? String.valueOf(value) : "");
      }
    }
    boolean dofLinx = dofLinxService.isRunning();
    if (dofLinx) {
      state.setProperty(STATE_DOFLINX, "true");
    }
    if (state.isEmpty()) {
      return;
    }

    //nothing is changed if it could not be reverted later
    try (OutputStream out = new FileOutputStream(stateFile)) {
      state.store(out, null);
    }
    for (String name : BACKBOX_VALUES) {
      if (state.containsKey(name)) {
        writeRegistry(name, 0);
      }
    }
    if (dofLinx && !dofLinxService.killDOFLinx()) {
      LOG.warn("DOFLinx is still running, it may interfere with the DOF support of the table.");
    }
  }

  private void startDmdExt(@NonNull Game game) throws InterruptedException {
    List<File> folders = new ArrayList<>();
    folders.add(game.getEmulator().getInstallationFolder());
    folders.add(vPinMameService.getMameFolder());
    File exe = folders.stream().filter(f -> f != null).map(f -> new File(f, DMDEXT_EXE)).filter(File::isFile).findFirst().orElse(null);
    if (exe == null) {
      LOG.warn("The DMD of \"{}\" is not shown, no {} found in {}", game.getGameDisplayName(), DMDEXT_EXE, folders);
      return;
    }

    File ini = new File(exe.getParentFile(), DMD_DEVICE_INI);
    if (!ini.isFile()) {
      ini = vPinMameService.getDmdDeviceIni();
    }
    dmdExt = runDmdExt(exe, getDmdExtCommand(exe, ini, game.getGameName()));
    //same delay as in the launch script of Popper
    Thread.sleep(1000);
  }

  /**
   * The arguments must not be quoted, this is done for the ones with blanks when the process is created.
   */
  @NonNull
  static List<String> getDmdExtCommand(@NonNull File exe, @Nullable File ini, @NonNull String gameName) {
    List<String> command = new ArrayList<>(List.of(exe.getAbsolutePath(), "mirror", "--source=futurepinball", "-q",
        "--virtual-stay-on-top", "--fps", "60", "-g", gameName));
    if (ini != null && ini.isFile()) {
      command.add("--use-ini=" + ini.getAbsolutePath());
    }
    return command;
  }

  /**
   * Restores the state before the launch, does nothing if there is nothing to revert.
   */
  synchronized void revert() {
    if (dmdExt != null) {
      dmdExt.killProcess();
      dmdExt = null;
    }
    if (!stateFile.exists()) {
      return;
    }

    Properties state = new Properties();
    try (InputStream in = new FileInputStream(stateFile)) {
      state.load(in);
    }
    catch (Exception e) {
      LOG.error("Failed to read {}: {}", stateFile.getAbsolutePath(), e.getMessage(), e);
      return;
    }

    for (String name : BACKBOX_VALUES) {
      String value = state.getProperty(name);
      if (value != null) {
        writeRegistry(name, value.isEmpty() ? null : Integer.valueOf(value));
      }
    }
    if (!stateFile.delete()) {
      LOG.error("Failed to delete {}", stateFile.getAbsolutePath());
    }
    LOG.info("Restored the Future Pinball settings.");

    if (state.containsKey(STATE_DOFLINX) && !dofLinxService.startDOFLinx()) {
      LOG.warn("DOFLinx was closed for the table, but could not be started again.");
    }
  }

  private void waitForExit() throws InterruptedException {
    long deadline = System.currentTimeMillis() + START_TIMEOUT_MS;
    List<ProcessHandle> processes = getFPProcesses();
    while (processes.isEmpty() && System.currentTimeMillis() < deadline) {
      Thread.sleep(POLL_INTERVAL_MS);
      processes = getFPProcesses();
    }

    //the process list is only read again after an exit: the loader may have started Future Pinball in the meantime
    while (!processes.isEmpty()) {
      while (processes.stream().anyMatch(ProcessHandle::isAlive)) {
        Thread.sleep(POLL_INTERVAL_MS);
      }
      Thread.sleep(POLL_INTERVAL_MS);
      processes = getFPProcesses();
    }
  }

  @NonNull
  private static List<ProcessHandle> getFPProcesses() {
    return ProcessHandle.allProcesses()
        .filter(p -> p.info().command().map(FilenameUtils::getName).filter(FPLaunchService::isFPExe).isPresent()).toList();
  }

  static boolean isFPExe(@NonNull String fileName) {
    String name = fileName.toLowerCase();
    return name.startsWith("future pinball") || name.startsWith("fploader");
  }

  //------------ overridden by tests

  @NonNull
  Map<String, Object> readRegistry() {
    return WinRegistry.getCurrentUserValues(REGISTRY_KEY);
  }

  void writeRegistry(@NonNull String name, @Nullable Integer value) {
    if (value == null) {
      WinRegistry.deleteUserValue(REGISTRY_KEY, name);
    }
    else {
      WinRegistry.setUserIntValue(REGISTRY_KEY, name, value);
    }
  }

  @NonNull
  SystemCommandExecutor runDmdExt(@NonNull File exe, @NonNull List<String> command) {
    SystemCommandExecutor executor = new SystemCommandExecutor(command, false);
    executor.setDir(exe.getParentFile());
    executor.executeCommandAsync();
    return executor;
  }

  void setStateFile(@NonNull File stateFile) {
    this.stateFile = stateFile;
  }

  @Override
  public void afterPropertiesSet() {
    if (OSUtil.isWindows() && stateFile.exists()) {
      LOG.info("The server was stopped while a Future Pinball table was running.");
      if (getFPProcesses().isEmpty()) {
        revert();
      }
      else {
        monitorLaunch();
      }
    }
  }
}
