package de.mephisto.vpin.server.vr;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.vr.VRFilesInfo;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.emulators.EmulatorDetailsService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendStatusChangeListener;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.io.FileUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static de.mephisto.vpin.commons.SystemInfo.RESOURCES;

@Service
public class VRService implements InitializingBean, PreferenceChangedListener, TableStatusChangeListener, FrontendStatusChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static String TABLE_INI_SWAP_JOURNAL = "active-table-ini-swaps.txt";
  private final static String FILE_SWAP_JOURNAL = "active-file-swaps.txt";

  private final static long VPX_EXIT_POLL_MS = 3000;

  /**
   * Holds the VR files of the emulators (one subfolder per emulator id) and the swap journals.
   */
  private File vrFolder = new File(RESOURCES, "vr");

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private EmulatorDetailsService emulatorDetailsService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  /**
   * The "vrEnabled" flag is owned by this service: it is only changed by {@link #toggleVRMode()} and when the VR
   * support is disabled, settings written by clients can not change it.
   */
  private volatile VRSettings vrSettings;

  /**
   * Serializes all VR mode switches. Never acquire it while holding the lock of the {@link PreferencesService}.
   */
  private final Object toggleLock = new Object();

  private VRTableIniSwapper tableIniSwapper;

  private VRFileSwapper fileSwapper;

  /**
   * VR mode is active when the VR feature is enabled and the user has toggled into VR.
   */
  public boolean isVRModeActive() {
    VRSettings settings = vrSettings;
    return settings != null && settings.isEnabled() && settings.isVrEnabled();
  }

  /**
   * @return true if the VR support is enabled in the preferences
   */
  public boolean isVRModeEnabled() {
    VRSettings settings = vrSettings;
    return settings != null && settings.isEnabled();
  }

  /**
   * VPX writes its VPinballX.ini when it exits, so the files must not be switched before.
   */
  public boolean isVpxRunning() {
    return vpxSettingsService.isVpxRunning();
  }

  /**
   * @return true if the VR mode is active afterwards
   * @throws IllegalStateException if VPX is running, nothing is changed then
   */
  public boolean toggleVRMode() {
    synchronized (toggleLock) {
      VRSettings settings = vrSettings;
      if (settings == null || !settings.isEnabled()) {
        LOG.info("Skipped VR mode toggle, the VR support is not enabled.");
        return false;
      }
      if (isVpxRunning()) {
        throw new IllegalStateException("VPX is running and overwrites its settings when it exits. Close it first.");
      }
      boolean enable = !settings.isVrEnabled();
      applyVRMode(enable);
      return enable;
    }
  }

  /**
   * Switches all VR files and scripts, the caller must hold the toggle lock.
   */
  private void applyVRMode(boolean enable) {
    LOG.info("Switching VR mode {}", enable ? "on" : "off");
    VRSettings settings = preferencesService.getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
    settings.setVrEnabled(enable);
    //set before saving, so that preferenceChanged() keeps the new value
    vrSettings = settings;
    try {
      preferencesService.savePreference(settings, true);
    }
    catch (Exception e) {
      LOG.error("Failed to save VR settings: {}", e.getMessage(), e);
    }

    for (GameEmulator gameEmulator : new ArrayList<>(emulatorService.getGameEmulators())) {
      //a failing emulator must not leave the other emulators in the old mode
      try {
        toggleEmulator(gameEmulator, enable);
      }
      catch (Exception e) {
        LOG.error("Failed to switch VR mode for emulator \"{}\": {}", gameEmulator.getName(), e.getMessage(), e);
      }
    }
    emulatorService.clearCache();

    if (!enable) {
      //swaps of config files the emulators do not resolve anymore
      fileSwapper.restoreAll();
      //table ini files are swapped on table launch, leaving VR must not leave any of them behind
      tableIniSwapper.restoreAll();
    }
  }

  /**
   * Waits for a running VPX, see {@link #isVpxRunning()}. If the server is stopped meanwhile, {@link #reconcile()} does it.
   */
  private void leaveVRMode() {
    try {
      while (isVpxRunning()) {
        Thread.sleep(VPX_EXIT_POLL_MS);
      }
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return;
    }
    synchronized (toggleLock) {
      VRSettings settings = vrSettings;
      if (settings != null && settings.isVrEnabled() && !settings.isEnabled()) {
        LOG.info("The VR support has been disabled while the VR mode is active, leaving VR mode.");
        applyVRMode(false);
      }
    }
  }

  public GameEmulatorScript getEmulatorVRLaunchScript(int emulatorId) {
    GameEmulatorScript vrLaunchScript = emulatorDetailsService.getGameEmulatorVRLaunchScript(emulatorId);
    GameEmulator gameEmulator = emulatorService.getGameEmulator(emulatorId);
    if (gameEmulator == null) {
      return null;
    }

    GameEmulatorScript launchScript = gameEmulator.getLaunchScript();

    if (vrLaunchScript == null && launchScript != null) {
      vrLaunchScript = emulatorDetailsService.cloneScript(launchScript);
    }
    return vrLaunchScript;
  }

  public File getVRResourcesFolder(int emulatorId) {
    File resources = new File(vrFolder, String.valueOf(emulatorId));
    resources.mkdirs();
    return resources;
  }

  public GameEmulatorScript saveVRLaunchScript(int emulatorId, GameEmulatorScript script) {
    return emulatorDetailsService.saveEmulatorVRLaunchScript(emulatorId, script);
  }

  private void toggleEmulator(GameEmulator gameEmulator, boolean enable) {
    if (gameEmulator.isVpxEmulator()) {
      LOG.info("Toggling VR mode {} for emulator \"{}\"", enable ? "on" : "off", gameEmulator.getName());
      toggleEmulatorScripts(gameEmulator, enable);
      toggleVRFiles(gameEmulator, enable);
    }
    else {
      LOG.info("Skipped VR mode toggle for emulator \"{}\", it is not a VPX emulator.", gameEmulator.getName());
    }
  }

  //-------------------- Global config files --------------------------------------------------------------------------

  /**
   * @return the config files of the emulator that have a VR variant: [active file, VR source file]
   */
  @NonNull
  private List<File[]> getConfigFiles(@NonNull GameEmulator gameEmulator) {
    List<File[]> result = new ArrayList<>();
    File dmdDeviceIni = dmdDeviceIniService.getDmdDeviceIniFile(gameEmulator);
    if (dmdDeviceIni != null) {
      result.add(new File[]{dmdDeviceIni, getVRSourceFile(gameEmulator.getId(), dmdDeviceIni)});
    }
    File vpxIni = vpxService.getVPXFile(gameEmulator);
    if (vpxIni != null) {
      result.add(new File[]{vpxIni, getVRSourceFile(gameEmulator.getId(), vpxIni)});
    }
    return result;
  }

  /**
   * The VR version of a config file, looked up case-insensitively (the runtime file name decides).
   */
  @NonNull
  private File getVRSourceFile(int emulatorId, @NonNull File activeFile) {
    File folder = getVRResourcesFolder(emulatorId);
    File[] matches = folder.listFiles(f -> f.isFile() && f.getName().equalsIgnoreCase(activeFile.getName()));
    if (matches != null && matches.length > 0) {
      return matches[0];
    }
    return new File(folder, activeFile.getName());
  }

  private void toggleVRFiles(GameEmulator gameEmulator, boolean enable) {
    for (File[] files : getConfigFiles(gameEmulator)) {
      if (enable) {
        fileSwapper.swapIn(files[0], files[1]);
      }
      else {
        fileSwapper.swapOut(files[0]);
      }
    }
  }

  /**
   * Resolves where an uploaded VR file of the emulator has to be stored.
   *
   * @return null if the file name does not match one of the supported config files
   */
  @Nullable
  public File getVRUploadTarget(int emulatorId, @Nullable String fileName) {
    GameEmulator gameEmulator = emulatorService.getGameEmulator(emulatorId);
    if (gameEmulator == null || !gameEmulator.isVpxEmulator() || fileName == null) {
      return null;
    }
    String name = new File(fileName).getName();
    for (File[] files : getConfigFiles(gameEmulator)) {
      if (files[0].getName().equalsIgnoreCase(name)) {
        //replace a file with a different spelling
        if (files[1].exists() && !files[1].getName().equals(files[0].getName()) && !files[1].delete()) {
          LOG.warn("Failed to delete {}", files[1].getAbsolutePath());
        }
        return new File(getVRResourcesFolder(emulatorId), files[0].getName());
      }
    }
    return null;
  }

  /**
   * Applies an uploaded VR file immediately while the VR mode is active.
   */
  public void vrFileUploaded(int emulatorId, @NonNull File vrSourceFile) {
    if (!isVRModeActive()) {
      return;
    }
    synchronized (toggleLock) {
      GameEmulator gameEmulator = emulatorService.getGameEmulator(emulatorId);
      if (gameEmulator == null) {
        return;
      }
      for (File[] files : getConfigFiles(gameEmulator)) {
        if (files[1].getAbsolutePath().equals(vrSourceFile.getAbsolutePath())) {
          if (!fileSwapper.refresh(files[0], files[1]) && !fileSwapper.isSwapped(files[0])) {
            fileSwapper.swapIn(files[0], files[1]);
          }
        }
      }
    }
  }

  public VRFilesInfo getVRFiles(int emulatorId) {
    GameEmulator gameEmulator = emulatorService.getGameEmulator(emulatorId);
    if (gameEmulator != null && gameEmulator.isVpxEmulator()) {
      VRFilesInfo info = new VRFilesInfo();

      File dmdDeviceIniFile = dmdDeviceIniService.getDmdDeviceIniFile(gameEmulator);
      if (dmdDeviceIniFile != null) {
        File vrFile = getVRSourceFile(emulatorId, dmdDeviceIniFile);
        info.setDmdDeviceIni(dmdDeviceIniFile.getAbsolutePath());
        info.setDmdDeviceIniVr(vrFile.getAbsolutePath());
        info.setDmdDeviceIniVrAvailable(vrFile.exists());
        info.setDmdDeviceIniVrActive(isActiveSource(dmdDeviceIniFile, vrFile));
        info.setDmdDeviceIniSharedWith(getEmulatorsSharing(gameEmulator, dmdDeviceIniFile));
        info.setDmdDeviceIniVrUsedOf(getAppliedVREmulator(dmdDeviceIniFile));
        if (vrFile.exists()) {
          info.setDmdDeviceIniVrFile(vrFile);
        }
        if (dmdDeviceIniFile.exists()) {
          info.setDmdDeviceIniFile(dmdDeviceIniFile);
        }
      }

      File vpxIniFile = vpxService.getVPXFile(gameEmulator);
      if (vpxIniFile != null) {
        File vrFile = getVRSourceFile(emulatorId, vpxIniFile);
        info.setvPinballXIni(vpxIniFile.getAbsolutePath());
        info.setvPinballXIniVr(vrFile.getAbsolutePath());
        info.setvPinballXIniVrAvailable(vrFile.exists());
        info.setvPinballXIniVrActive(isActiveSource(vpxIniFile, vrFile));
        info.setvPinballXIniSharedWith(getEmulatorsSharing(gameEmulator, vpxIniFile));
        info.setvPinballXIniVrUsedOf(getAppliedVREmulator(vpxIniFile));
        if (vrFile.exists()) {
          info.setvPinballXIniVrFile(vrFile);
        }
        if (vpxIniFile.exists()) {
          info.setvPinballXIniFile(vpxIniFile);
        }
      }
      return info;
    }
    return null;
  }

  /**
   * Emulators can share a config file, e.g. the DmdDevice.ini of the VPinMAME installation.
   *
   * @return the names of the other emulators that use the given file
   */
  @NonNull
  private List<String> getEmulatorsSharing(@NonNull GameEmulator gameEmulator, @NonNull File configFile) {
    return emulatorService.getGameEmulators().stream()
        .filter(e -> e.getId() != gameEmulator.getId() && e.isVpxEmulator() && findVRSourceFile(e, configFile) != null)
        .map(GameEmulator::getName)
        .toList();
  }

  /**
   * Only one VR version of a shared file can be active: the one that is in place, otherwise the first one in the order of
   * {@link #applyVRMode(boolean)}.
   *
   * @return the name of the emulator the VR version belongs to, null if there is none
   */
  @Nullable
  private String getAppliedVREmulator(@NonNull File configFile) {
    boolean swapped = fileSwapper.isSwapped(configFile);
    for (GameEmulator emulator : emulatorService.getGameEmulators()) {
      File vrFile = emulator.isVpxEmulator() ? findVRSourceFile(emulator, configFile) : null;
      if (vrFile != null && (swapped ? isActiveSource(configFile, vrFile) : vrFile.exists())) {
        return emulator.getName();
      }
    }
    return null;
  }

  /**
   * @return the VR version (it may not exist) of the config file, null if the emulator does not use the file
   */
  @Nullable
  private File findVRSourceFile(@NonNull GameEmulator emulator, @NonNull File configFile) {
    return getConfigFiles(emulator).stream()
        .filter(files -> files[0].getAbsoluteFile().equals(configFile.getAbsoluteFile()))
        .map(files -> files[1])
        .findFirst()
        .orElse(null);
  }

  private boolean isActiveSource(@NonNull File activeFile, @NonNull File vrFile) {
    File source = fileSwapper.getActiveSource(activeFile);
    return source != null && source.getAbsolutePath().equalsIgnoreCase(vrFile.getAbsolutePath());
  }

  //-------------------- Launch scripts -------------------------------------------------------------------------------

  private void toggleEmulatorScripts(GameEmulator gameEmulator, boolean enable) {
    GameEmulatorScript launchScript = gameEmulator.getLaunchScript();
    GameEmulatorScript vrLaunchScript = emulatorDetailsService.getGameEmulatorVRLaunchScript(gameEmulator.getId());
    if (vrLaunchScript == null) {
      LOG.info("No VR launch script found for emulator \"{}\", keeping the launch script.", gameEmulator.getName());
      return;
    }

    //the VR script is in place, if the launch script equals it
    boolean vrScriptApplied = isSameScript(launchScript, vrLaunchScript);

    if (enable) {
      if (vrScriptApplied) {
        //never back up the VR script as the original one
        LOG.info("The VR launch script is already applied to emulator \"{}\".", gameEmulator.getName());
        return;
      }
      if (launchScript != null) {
        emulatorDetailsService.saveEmulatorLaunchScript(gameEmulator.getId(), emulatorDetailsService.cloneScript(launchScript));
        LOG.info("Backed up launch script of emulator \"{}\"", gameEmulator.getName());
      }
      gameEmulator.setLaunchScript(vrLaunchScript);
      emulatorService.save(gameEmulator);
      LOG.info("Applied VR launch script to emulator \"{}\"", gameEmulator.getName());
    }
    else {
      if (!vrScriptApplied) {
        //the backup belongs to an older VR session, restoring it would revert later changes
        LOG.info("The VR launch script is not applied to emulator \"{}\", keeping the launch script.", gameEmulator.getName());
        return;
      }
      GameEmulatorScript launchScriptBackup = emulatorDetailsService.getGameEmulatorLaunchScript(gameEmulator.getId());
      if (launchScriptBackup == null) {
        LOG.warn("No launch script backup found for emulator \"{}\", keeping the VR launch script.", gameEmulator.getName());
        return;
      }
      gameEmulator.setLaunchScript(launchScriptBackup);
      emulatorService.save(gameEmulator);
      LOG.info("Restored launch script of emulator \"{}\"", gameEmulator.getName());
    }
  }

  static boolean isSameScript(@Nullable GameEmulatorScript a, @Nullable GameEmulatorScript b) {
    if (a == null || b == null) {
      return a == b;
    }
    try {
      return Objects.equals(JsonSettings.objectMapper.writeValueAsString(a), JsonSettings.objectMapper.writeValueAsString(b));
    }
    catch (Exception e) {
      LOG.error("Failed to compare launch scripts: {}", e.getMessage());
      return false;
    }
  }

  //-------------------- Preferences ----------------------------------------------------------------------------------

  /**
   * Called while the lock of the {@link PreferencesService} is held, so the toggle lock must not be acquired here.
   */
  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (PreferenceNames.VR_SETTINGS.equals(propertyName)) {
      VRSettings incoming = preferencesService.getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
      VRSettings current = vrSettings;
      boolean vrEnabled = current != null && current.isVrEnabled();
      if (incoming.isVrEnabled() != vrEnabled) {
        //e.g. a client saved settings it loaded before the last toggle
        LOG.info("Ignored the VR mode value of the saved VR settings, the VR mode is only switched by the VR toggle.");
        incoming.setVrEnabled(vrEnabled);
        preferencesService.savePreference(incoming, true);
      }
      vrSettings = incoming;

      if (!incoming.isEnabled() && vrEnabled) {
        Thread thread = new Thread(this::leaveVRMode, "VR Mode Reset");
        thread.setDaemon(true);
        thread.start();
      }
    }
  }

  //-------------------- Table VR ini ---------------------------------------------------------------------------------

  /**
   * The ini the VR ini of the table is or would be swapped with: the one VPX reads for this table, but never a folder
   * ini. An active swap decides, as the ini of the table may have been resolved with another profile before.
   */
  @NonNull
  private File getSwappableIniFile(@NonNull Game game) {
    File swappedIni = tableIniSwapper.findSwappedIni(game.getVRIniFile());
    return swappedIni != null ? swappedIni : game.getTableIniFile();
  }

  /**
   * @return the ini the VR ini of the table is currently in place of, null if it is not in use
   */
  @Nullable
  public File getSwappedTableIni(@NonNull Game game) {
    return tableIniSwapper.findSwappedIni(game.getVRIniFile());
  }

  /**
   * Creates the VR ini of the table as a copy of the ini VPX uses for it, or as an empty file if there is none.
   */
  public boolean createTableVRIni(@NonNull Game game) {
    File iniFile = getSwappableIniFile(game);
    File vrIniFile = game.getVRIniFile();
    if (tableIniSwapper.isSwapped(iniFile)) {
      LOG.warn("Cannot create VR ini {}, the VR ini is currently in use.", vrIniFile.getAbsolutePath());
      return false;
    }
    if (vrIniFile.exists()) {
      LOG.info("VR ini {} already exists.", vrIniFile.getAbsolutePath());
      return true;
    }

    try {
      //the VR ini replaces all settings of the table, also the ones of a folder ini
      File sourceFile = game.getEffectiveIniFile();
      if (sourceFile.exists()) {
        FileUtils.copyFile(sourceFile, vrIniFile);
        LOG.info("Created VR ini {} → {}", sourceFile.getAbsolutePath(), vrIniFile.getAbsolutePath());
      }
      else {
        FileUtils.touch(vrIniFile);
        LOG.info("Created empty VR ini {}", vrIniFile.getAbsolutePath());
      }
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to create VR ini {}: {}", vrIniFile.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  /**
   * @return true while the VR ini of the table is in place of the table ini
   */
  public boolean isTableIniSwapped(@NonNull Game game) {
    return tableIniSwapper.isSwapped(getSwappableIniFile(game));
  }

  /**
   * Puts the desktop ini of the table back in place, called before the table files are renamed, moved, copied,
   * deleted or replaced.
   *
   * @return true if the desktop ini is in place afterwards
   */
  public boolean restoreTableIni(@NonNull Game game) {
    File iniFile = getSwappableIniFile(game);
    if (!tableIniSwapper.isSwapped(iniFile)) {
      return true;
    }
    LOG.info("Restoring the desktop ini of \"{}\" before its files are changed.", game.getGameDisplayName());
    tableIniSwapper.swapOut(iniFile);
    return !tableIniSwapper.isSwapped(iniFile);
  }

  /**
   * Manually switches the table ini between the desktop and the VR variant.
   *
   * @return true if the VR ini is active afterwards
   */
  public boolean toggleTableIni(@NonNull Game game) {
    File iniFile = getSwappableIniFile(game);
    GameStatus status = frontendStatusService.getGameStatus();
    if (status != null && status.isActive() && status.getGameId() == game.getId()) {
      LOG.warn("Cannot switch the ini of \"{}\", the table is currently running.", game.getGameDisplayName());
      return tableIniSwapper.isSwapped(iniFile);
    }

    if (tableIniSwapper.isSwapped(iniFile)) {
      LOG.info("Switching to the desktop ini for \"{}\"", game.getGameDisplayName());
      tableIniSwapper.swapOut(iniFile);
    }
    else {
      LOG.info("Switching to the VR ini for \"{}\"", game.getGameDisplayName());
      tableIniSwapper.swapIn(iniFile, game.getVRIniFile());
    }
    return tableIniSwapper.isSwapped(iniFile);
  }

  public boolean deleteTableVRIni(@NonNull Game game) {
    File vrIniFile = game.getVRIniFile();
    if (tableIniSwapper.isSwapped(getSwappableIniFile(game))) {
      LOG.warn("Cannot delete VR ini {}, the VR ini is currently in use.", vrIniFile.getAbsolutePath());
      return false;
    }
    if (vrIniFile.exists() && vrIniFile.delete()) {
      LOG.info("Deleted VR ini {}", vrIniFile.getAbsolutePath());
      return true;
    }
    return false;
  }

  //-------------------- TableStatusChangeListener ---------------------------------------------------------------------

  /**
   * Puts the VR ini of the table in place. This runs synchronously before the emulator is started.
   */
  @Override
  public void tableLaunching(@NonNull Game game) {
    if (!isVRModeActive()) {
      return;
    }
    if (!game.isVpxGame()) {
      LOG.info("Skipped VR ini swap for \"{}\", it is not a VPX table.", game.getGameDisplayName());
      return;
    }

    //swaps of tables that never received an exit event, e.g. after a launch from the Studio
    File iniFile = getSwappableIniFile(game);
    for (File activeSwap : tableIniSwapper.getActiveSwaps()) {
      if (!activeSwap.getAbsolutePath().equals(iniFile.getAbsolutePath())) {
        tableIniSwapper.swapOut(activeSwap);
      }
    }

    LOG.info("VR mode is active, preparing VR ini for \"{}\"", game.getGameDisplayName());
    tableIniSwapper.swapIn(iniFile, game.getVRIniFile());
  }

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    //the swap is done in tableLaunching() before the emulator is started
  }

  /**
   * Restores the desktop ini. This is not bound to the VR mode, so a swap is never left behind.
   */
  @Override
  public void tableExited(TableStatusChangedEvent event) {
    Game game = event.getGame();
    if (tableIniSwapper.isSwapped(getSwappableIniFile(game))) {
      LOG.info("Table \"{}\" exited, restoring desktop ini", game.getGameDisplayName());
      tableIniSwapper.swapOut(getSwappableIniFile(game));
    }
  }

  /**
   * The desktop ini must be back before any other listener reads table files.
   */
  @Override
  public int getPriority() {
    return 1000;
  }

  //-------------------- FrontendStatusChangeListener ------------------------------------------------------------------

  @Override
  public void frontendLaunched() {
    restoreDanglingTableIniSwaps();
  }

  @Override
  public void frontendExited() {
    restoreDanglingTableIniSwaps();
  }

  @Override
  public void frontendRestarted() {
    restoreDanglingTableIniSwaps();
  }

  /**
   * Restores swaps that have not been reverted by an exit event, as long as no table is running.
   */
  private void restoreDanglingTableIniSwaps() {
    if (tableIniSwapper.getActiveSwaps().isEmpty()) {
      return;
    }
    GameStatus status = frontendStatusService.getGameStatus();
    if (status != null && status.isActive()) {
      LOG.info("Skipped restoring VR ini swaps, a table is still running.");
      return;
    }
    tableIniSwapper.restoreAll();
  }

  //-------------------- Startup --------------------------------------------------------------------------------------

  /**
   * Brings the config files in line with the stored VR mode, e.g. after a crash during a toggle.
   * Launch scripts are left alone, they may have been changed in the frontend in the meantime.
   */
  void reconcile() {
    synchronized (toggleLock) {
      VRSettings settings = vrSettings;
      if (settings == null) {
        return;
      }
      if (!settings.isEnabled() && settings.isVrEnabled()) {
        //older versions allowed disabling the VR support while the VR mode was active
        applyVRMode(false);
      }
      else if (!settings.isVrEnabled()) {
        fileSwapper.restoreAll();
      }
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    vrSettings = preferencesService.getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);

    preferencesService.addChangeListener(this);
    frontendStatusService.addTableStatusChangeListener(this);
    frontendStatusService.addFrontendStatusChangeListener(this);

    tableIniSwapper = new VRTableIniSwapper(new File(vrFolder, TABLE_INI_SWAP_JOURNAL));
    fileSwapper = new VRFileSwapper(new File(vrFolder, FILE_SWAP_JOURNAL));

    //no table can be running yet, so leftovers of a crash or server restart are restored
    tableIniSwapper.restoreAll();
    try {
      reconcile();
    }
    catch (Exception e) {
      LOG.error("Failed to reconcile the VR mode: {}", e.getMessage(), e);
    }
  }
}
