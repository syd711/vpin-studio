package de.mephisto.vpin.server.vr;

import de.mephisto.vpin.commons.fx.notifications.NotificationFactory;
import de.mephisto.vpin.commons.utils.VpxPlayerWindow;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.vr.VRFilesInfo;
import de.mephisto.vpin.restclient.vr.VRProfile;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.emulators.EmulatorDetailsService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.FrontendStatusChangeListener;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.frontend.popper.PinUPConnector;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.server.vpx.VPXCommandLineService;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static de.mephisto.vpin.commons.SystemInfo.RESOURCES;

@Service
public class VRService implements InitializingBean, PreferenceChangedListener, TableStatusChangeListener, FrontendStatusChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static String TABLE_INI_SWAP_JOURNAL = "active-table-ini-swaps.txt";
  private final static String FILE_SWAP_JOURNAL = "active-file-swaps.txt";

  private final static String INI_OVERRIDES_JOURNAL = "active-ini-overrides.json";

  /**
   * The titles of the playfield window the launch scripts wait for, there is no such window in VR.
   */
  private final static Pattern TABLE_WINDOW_TITLE = Pattern.compile("([=\"])(?:[^=\"\\r\\n]* - Visual Pinball|Visual Pinball Player)(?=\")");

  /**
   * The default names of the DX9 builds, renamed executables may be any build.
   */
  private final static Pattern DX9_EXE = Pattern.compile("vpinballx(64|32)?\\.exe");

  private final static long VPX_EXIT_POLL_MS = 3000;

  private final static String PROFILES_FOLDER = "profiles";

  private final static int MAX_PROFILE_NAME_LENGTH = 40;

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

  @Autowired
  private VPXCommandLineService vpxCommandLineService;

  @Lazy
  @Autowired
  private NotificationService notificationService;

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

  private VRIniOverrides iniOverrides;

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

  //-------------------- Profiles -------------------------------------------------------------------------------------

  @NonNull
  public String getActiveProfileId() {
    VRSettings settings = vrSettings;
    return settings != null ? settings.getActiveProfileId() : VRProfile.DEFAULT_ID;
  }

  /**
   * @return the name of the active profile, null for the default profile
   */
  @Nullable
  public String getActiveProfileName() {
    VRSettings settings = vrSettings;
    return settings != null ? settings.getActiveProfileName() : null;
  }

  /**
   * Creates a profile with a copy of the VR files of the active one and activates it.
   *
   * @throws IllegalArgumentException if the name is empty or used already
   * @throws IllegalStateException    if VPX is running, nothing is changed then
   */
  @NonNull
  public VRSettings createProfile(@Nullable String name) {
    synchronized (toggleLock) {
      String profileName = checkProfileName(name, null);
      String id = createProfileId(profileName);
      switchProfile(id, settings -> {
        copyProfileFiles(settings.getActiveProfileId(), id);
        settings.getProfiles().add(new VRProfile(id, profileName));
      });
      LOG.info("Created VR profile \"{}\" ({})", profileName, id);
      return vrSettings;
    }
  }

  @NonNull
  public VRSettings renameProfile(@NonNull String id, @Nullable String name) {
    synchronized (toggleLock) {
      String profileName = checkProfileName(name, id);
      VRSettings settings = loadSettings();
      findProfile(settings, id).setName(profileName);
      saveSettings(settings);
      return settings;
    }
  }

  /**
   * Uses the files of another profile, right away if the VR mode is active.
   *
   * @throws IllegalStateException if VPX is running, nothing is changed then
   */
  @NonNull
  public VRSettings activateProfile(@NonNull String id) {
    synchronized (toggleLock) {
      if (!VRProfile.DEFAULT_ID.equals(id)) {
        findProfile(vrSettings, id);
      }
      if (!id.equals(getActiveProfileId())) {
        switchProfile(id, settings -> {
        });
      }
      return vrSettings;
    }
  }

  /**
   * Deletes the profile and its config files. The VR inis next to the tables are kept, they are used again if a profile
   * with the same name is created.
   */
  @NonNull
  public VRSettings deleteProfile(@NonNull String id) {
    synchronized (toggleLock) {
      VRProfile profile = findProfile(vrSettings, id);
      if (id.equals(getActiveProfileId())) {
        activateProfile(VRProfile.DEFAULT_ID);
      }
      VRSettings settings = loadSettings();
      settings.getProfiles().removeIf(p -> p.getId().equals(id));
      saveSettings(settings);
      for (File emulatorFolder : getEmulatorFolders()) {
        File folder = getProfileFolder(emulatorFolder, id);
        if (folder.isDirectory() && !FileUtils.deleteQuietly(folder)) {
          LOG.warn("Failed to delete the VR profile folder {}", folder.getAbsolutePath());
        }
      }
      LOG.info("Deleted VR profile \"{}\" ({})", profile.getName(), id);
      return settings;
    }
  }

  /**
   * The caller must hold the toggle lock.
   *
   * @param update called when the files of the old profile are not in use anymore, with the settings that are saved
   */
  private void switchProfile(@NonNull String id, @NonNull ProfileUpdate update) {
    if (isVpxRunning()) {
      throw new IllegalStateException("VPX is running and overwrites its settings when it exits. Close it first.");
    }
    boolean active = isVRModeActive();
    try {
      if (active) {
        restoreFiles();
        if (iniOverrides.hasActive() || !fileSwapper.getActiveSwaps().isEmpty()) {
          throw new IllegalStateException("The files of the active VR profile could not be saved, see the server log for details.");
        }
      }
      //the VR inis of the tables are resolved by the profile
      tableIniSwapper.restoreAll();

      VRSettings settings = loadSettings();
      update.apply(settings);
      settings.setActiveProfileId(id);
      saveSettings(settings);
      LOG.info("Activated VR profile \"{}\"", id);
    }
    catch (IOException e) {
      LOG.error("Failed to switch to the VR profile \"{}\": {}", id, e.getMessage(), e);
      throw new IllegalStateException("Failed to copy the files of the VR profile: " + e.getMessage(), e);
    }
    finally {
      if (active) {
        forEachVpxEmulator(gameEmulator -> toggleVRFiles(gameEmulator, true));
      }
    }
  }

  @FunctionalInterface
  private interface ProfileUpdate {
    void apply(@NonNull VRSettings settings) throws IOException;
  }

  private void restoreFiles() {
    forEachVpxEmulator(gameEmulator -> toggleVRFiles(gameEmulator, false));
    //swaps of config files the emulators do not resolve anymore
    fileSwapper.restoreAll();
    iniOverrides.revertAll();
  }

  /**
   * @return a copy, so that other threads never see incomplete changes
   */
  @NonNull
  private VRSettings loadSettings() {
    VRSettings settings = preferencesService.getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
    VRSettings current = vrSettings;
    if (current != null) {
      settings.setVrEnabled(current.isVrEnabled());
      settings.setActiveProfileId(current.getActiveProfileId());
      settings.setProfiles(copyProfiles(current));
    }
    return settings;
  }

  private void saveSettings(@NonNull VRSettings settings) {
    //set before saving, so that preferenceChanged() keeps the new values
    vrSettings = settings;
    try {
      preferencesService.savePreference(settings, true);
    }
    catch (Exception e) {
      LOG.error("Failed to save VR settings: {}", e.getMessage(), e);
    }
  }

  @NonNull
  private static List<VRProfile> copyProfiles(@NonNull VRSettings settings) {
    return new ArrayList<>(settings.getProfiles().stream().map(p -> new VRProfile(p.getId(), p.getName())).toList());
  }

  @NonNull
  private static VRProfile findProfile(@NonNull VRSettings settings, @NonNull String id) {
    return settings.getProfiles().stream().filter(p -> p.getId().equals(id)).findFirst()
        .orElseThrow(() -> new IllegalArgumentException("There is no VR profile \"" + id + "\"."));
  }

  @NonNull
  private String checkProfileName(@Nullable String name, @Nullable String ownId) {
    String result = name != null ? name.trim() : "";
    if (result.isEmpty() || result.length() > MAX_PROFILE_NAME_LENGTH) {
      throw new IllegalArgumentException("The name of a VR profile must have 1 to " + MAX_PROFILE_NAME_LENGTH + " characters.");
    }
    if (vrSettings.getProfiles().stream().anyMatch(p -> !p.getId().equals(ownId) && result.equalsIgnoreCase(p.getName()))) {
      throw new IllegalArgumentException("There is already a VR profile \"" + result + "\".");
    }
    return result;
  }

  /**
   * The id is part of folder names and of the names of the table VR inis.
   */
  @NonNull
  private String createProfileId(@NonNull String name) {
    String base = Normalizer.normalize(name, Normalizer.Form.NFD).toLowerCase(Locale.ROOT)
        .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    if (base.isEmpty()) {
      base = "profile";
    }
    String id = base;
    for (int i = 2; isProfileIdUsed(id); i++) {
      id = base + "-" + i;
    }
    return id;
  }

  private boolean isProfileIdUsed(@NonNull String id) {
    return VRProfile.DEFAULT_ID.equals(id) || vrSettings.getProfiles().stream().anyMatch(p -> p.getId().equals(id));
  }

  /**
   * The default profile uses the folder of the emulator itself, like the versions without profiles.
   */
  @NonNull
  private static File getProfileFolder(@NonNull File emulatorFolder, @NonNull String profileId) {
    return VRProfile.DEFAULT_ID.equals(profileId) ? emulatorFolder : new File(new File(emulatorFolder, PROFILES_FOLDER), profileId);
  }

  @NonNull
  private List<File> getEmulatorFolders() {
    File[] folders = vrFolder.listFiles(f -> f.isDirectory() && f.getName().matches("\\d+"));
    return folders != null ? List.of(folders) : List.of();
  }

  private void copyProfileFiles(@NonNull String fromId, @NonNull String toId) throws IOException {
    for (File emulatorFolder : getEmulatorFolders()) {
      File target = getProfileFolder(emulatorFolder, toId);
      //left behind if it could not be deleted with a profile of the same name
      FileUtils.deleteDirectory(target);
      File[] files = getProfileFolder(emulatorFolder, fromId).listFiles(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".ini"));
      for (File file : files != null ? files : new File[0]) {
        FileUtils.copyFile(file, new File(target, file.getName()));
      }
    }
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
    VRSettings settings = loadSettings();
    settings.setVrEnabled(enable);
    saveSettings(settings);

    forEachVpxEmulator(gameEmulator -> {
      LOG.info("Toggling VR mode {} for emulator \"{}\"", enable ? "on" : "off", gameEmulator.getName());
      toggleEmulatorScripts(gameEmulator, enable);
    });
    //the launch script decides about the VPX version and the location of its settings
    emulatorService.clearCache();
    if (enable) {
      forEachVpxEmulator(gameEmulator -> toggleVRFiles(gameEmulator, true));
    }
    else {
      restoreFiles();
    }
    emulatorService.clearCache();

    if (!enable) {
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

    GameEmulatorScript desktopScript = isVRModeActive() ? emulatorDetailsService.getGameEmulatorLaunchScript(emulatorId) : launchScript;
    vrLaunchScript = resolveVRScript(gameEmulator, vrLaunchScript, desktopScript);
    if (vrLaunchScript == null && launchScript != null) {
      vrLaunchScript = emulatorDetailsService.cloneScript(launchScript);
    }
    return vrLaunchScript;
  }

  /**
   * @param stored the saved VR script. The emulator view also saves it if it is only a copy of the desktop script.
   * @return the VR script to use, null if there is none
   */
  @Nullable
  private GameEmulatorScript resolveVRScript(@NonNull GameEmulator gameEmulator, @Nullable GameEmulatorScript stored, @Nullable GameEmulatorScript desktopScript) {
    if (stored == null || isSameScript(stored, desktopScript)) {
      GameEmulatorScript defaultScript = createDefaultVRScript(gameEmulator, desktopScript);
      return defaultScript != null ? defaultScript : stored;
    }
    return stored;
  }

  /**
   * The launch scripts of VPX 10.9 wait for the window of the table, which has another title in VR.
   *
   * @return the launch script for VR, null if the desktop script can be used
   */
  @Nullable
  private GameEmulatorScript createDefaultVRScript(@NonNull GameEmulator gameEmulator, @Nullable GameEmulatorScript launchScript) {
    if (launchScript == null || launchScript.getScript() == null || !EmulatorVersion.isVpx109CommandLine(gameEmulator.getEmulatorVersion())) {
      return null;
    }
    String script = replaceWindowTitle(launchScript.getScript());
    if (script.equals(launchScript.getScript())) {
      return null;
    }
    GameEmulatorScript vrLaunchScript = emulatorDetailsService.cloneScript(launchScript);
    if (vrLaunchScript != null) {
      vrLaunchScript.setScript(script);
    }
    return vrLaunchScript;
  }

  @NonNull
  static String replaceWindowTitle(@NonNull String script) {
    return TABLE_WINDOW_TITLE.matcher(script).replaceAll("$1" + Matcher.quoteReplacement(VpxPlayerWindow.VR_TITLE));
  }

  /**
   * Since VPX 10.9, only the BGFX build supports VR.
   *
   * @return true if tables started with this executable can not be played in VR
   */
  static boolean isBuildWithoutVR(@Nullable String exeName, @Nullable String version) {
    if (exeName == null || !EmulatorVersion.isVpx109CommandLine(version)) {
      return false;
    }
    String name = new File(exeName).getName().toLowerCase(Locale.ROOT);
    return name.startsWith("vpinballx") && (SystemService.isGlExecutableName(name) || DX9_EXE.matcher(name).matches());
  }

  /**
   * @return the executable the emulator starts in VR mode if it does not support VR, null otherwise
   */
  @Nullable
  public String findExeWithoutVR(@NonNull GameEmulator gameEmulator) {
    if (!isVRModeEnabled() || !gameEmulator.isVpxEmulator()) {
      return null;
    }
    GameEmulatorScript vrLaunchScript = emulatorDetailsService.getGameEmulatorVRLaunchScript(gameEmulator.getId());
    String exeName = vrLaunchScript != null ? PinUPConnector.getLaunchScriptExe(vrLaunchScript.getScript()) : null;
    if (exeName == null) {
      exeName = gameEmulator.getExeName();
    }
    if (exeName == null) {
      return null;
    }
    //the VR script may start another VPX version than the desktop one
    File exe = new File(exeName).isAbsolute() ? new File(exeName) : new File(gameEmulator.getInstallationFolder(), exeName);
    String version = EmulatorVersion.resolveExe(exe);
    return isBuildWithoutVR(exeName, version != null ? version : gameEmulator.getEmulatorVersion()) ? exe.getName() : null;
  }

  /**
   * @return the folder with the VR files of the active profile
   */
  public File getVRResourcesFolder(int emulatorId) {
    File resources = getProfileFolder(new File(vrFolder, String.valueOf(emulatorId)), getActiveProfileId());
    resources.mkdirs();
    return resources;
  }

  public GameEmulatorScript saveVRLaunchScript(int emulatorId, GameEmulatorScript script) {
    return emulatorDetailsService.saveEmulatorVRLaunchScript(emulatorId, script);
  }

  private void forEachVpxEmulator(@NonNull Consumer<GameEmulator> consumer) {
    for (GameEmulator gameEmulator : new ArrayList<>(emulatorService.getGameEmulators())) {
      if (!gameEmulator.isVpxEmulator()) {
        continue;
      }
      //a failing emulator must not leave the other emulators in the old mode
      try {
        consumer.accept(gameEmulator);
      }
      catch (Exception e) {
        LOG.error("Failed to switch VR mode for emulator \"{}\": {}", gameEmulator.getName(), e.getMessage(), e);
      }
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
      if (!enable) {
        //the file may also have been swapped by an older version
        fileSwapper.swapOut(files[0]);
        iniOverrides.revert(files[0]);
      }
      else if (isIniOverridden(gameEmulator, files[0])) {
        applyIniOverrides(files[0]);
      }
      else if (!iniOverrides.isApplied(files[0])) {
        fileSwapper.swapIn(files[0], files[1]);
      }
    }
  }

  /**
   * The VPinballX.ini of VPX 10.9 is not replaced by the VR version, see {@link VRIniOverrides}.
   */
  private boolean isIniOverridden(@NonNull GameEmulator gameEmulator, @NonNull File configFile) {
    if (!configFile.equals(vpxService.getVPXFile(gameEmulator))) {
      return false;
    }
    String version = gameEmulator.getEmulatorVersion();
    if (version == null && configFile.getParentFile() != null && configFile.getParentFile().getName().matches("\\d+\\.\\d+")) {
      //only known on Windows, but the settings are in a folder of the version
      version = configFile.getParentFile().getName();
    }
    return EmulatorVersion.isVpx109CommandLine(version);
  }

  private void applyIniOverrides(@NonNull File ini) {
    if (fileSwapper.isSwapped(ini)) {
      //by an older version or for an older VPX using the same file
      return;
    }
    //emulators can share the file, the first VR version is used. If there is none, it is created for the settings that
    //are changed in VR.
    List<File> sources = emulatorService.getGameEmulators().stream()
        .filter(GameEmulator::isVpxEmulator)
        .map(e -> findVRSourceFile(e, ini))
        .filter(Objects::nonNull)
        .toList();
    File source = sources.stream().filter(File::isFile).findFirst().orElse(sources.isEmpty() ? null : sources.getFirst());
    iniOverrides.apply(ini, source);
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
   * Makes the current config file of the emulator the VR version of the active profile. For VPX 10.9, only the VR and
   * graphics settings of the VPinballX.ini are taken over, see {@link VRIniSettings}.
   *
   * @param vpxIni true for the VPinballX.ini, false for the DMDDevice.ini
   * @throws IllegalStateException if VPX is running or the file does not exist, nothing is changed then
   */
  public void useCurrentFile(int emulatorId, boolean vpxIni) throws IOException {
    synchronized (toggleLock) {
      GameEmulator gameEmulator = emulatorService.getGameEmulator(emulatorId);
      if (gameEmulator == null || !gameEmulator.isVpxEmulator()) {
        throw new IllegalArgumentException("There is no VPX emulator " + emulatorId + ".");
      }
      if (isVpxRunning()) {
        throw new IllegalStateException("VPX is running and saves its settings when it exits. Close it first.");
      }
      File activeFile = vpxIni ? vpxService.getVPXFile(gameEmulator) : dmdDeviceIniService.getDmdDeviceIniFile(gameEmulator);
      if (activeFile == null || !activeFile.isFile()) {
        throw new IllegalStateException("The file " + (activeFile != null ? activeFile.getAbsolutePath() : vpxIni ? "VPinballX.ini" : "DMDDevice.ini") + " does not exist.");
      }

      File vrFile = getVRSourceFile(emulatorId, activeFile);
      if (isIniOverridden(gameEmulator, activeFile) && !fileSwapper.isSwapped(activeFile)) {
        Map<String, Map<String, String>> settings = iniOverrides.getCurrentSettings(activeFile);
        if (settings.isEmpty()) {
          throw new IllegalStateException("The VPinballX.ini has no VR or graphics settings that are changed for VR.");
        }
        //the values of the desktop must be in place when the new ones are set
        if (!iniOverrides.revert(activeFile)) {
          throw new IllegalStateException("The desktop settings could not be restored, see the server log for details.");
        }
        VRIniOverrides.writeSettings(vrFile, settings);
      }
      else {
        FileUtils.copyFile(activeFile, vrFile);
        if (vpxIni) {
          VRIniOverrides.enableVR(vrFile);
        }
      }
      LOG.info("Saved the current {} as VR version {}", activeFile.getAbsolutePath(), vrFile.getAbsolutePath());
      vrFileUploaded(emulatorId, vrFile);
    }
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
          if (isIniOverridden(gameEmulator, files[0]) && !fileSwapper.isSwapped(files[0])) {
            applyIniOverrides(files[0]);
          }
          else if (!fileSwapper.refresh(files[0], files[1]) && !fileSwapper.isSwapped(files[0])) {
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
        info.setvPinballXIniOverridden(isIniOverridden(gameEmulator, vpxIniFile) && !fileSwapper.isSwapped(vpxIniFile));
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
    boolean swapped = fileSwapper.isSwapped(configFile) || iniOverrides.getActiveSource(configFile) != null;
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
    if (source == null) {
      source = iniOverrides.getActiveSource(activeFile);
    }
    return source != null && source.getAbsolutePath().equalsIgnoreCase(vrFile.getAbsolutePath());
  }

  //-------------------- Launch scripts -------------------------------------------------------------------------------

  private void toggleEmulatorScripts(GameEmulator gameEmulator, boolean enable) {
    GameEmulatorScript launchScript = gameEmulator.getLaunchScript();
    GameEmulatorScript vrLaunchScript = emulatorDetailsService.getGameEmulatorVRLaunchScript(gameEmulator.getId());
    //when leaving the VR mode, the launch script is the VR one already
    GameEmulatorScript backup = emulatorDetailsService.getGameEmulatorLaunchScript(gameEmulator.getId());
    if (!enable) {
      vrLaunchScript = resolveVRScript(gameEmulator, vrLaunchScript, backup);
    }
    else if (vrLaunchScript == null || backup == null || isSameScript(backup, launchScript)) {
      //with another backup, the launch script may still be the VR one
      vrLaunchScript = resolveVRScript(gameEmulator, vrLaunchScript, launchScript);
    }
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
      boolean profilesChanged = current != null && (!current.getActiveProfileId().equals(incoming.getActiveProfileId()) || !isSameProfiles(current, incoming));
      if (incoming.isVrEnabled() != vrEnabled || profilesChanged) {
        //e.g. a client saved settings it loaded before the last toggle
        LOG.info("Ignored the VR mode and the profiles of the saved VR settings, they are only changed by the VR service.");
        incoming.setVrEnabled(vrEnabled);
        if (current != null) {
          incoming.setActiveProfileId(current.getActiveProfileId());
          incoming.setProfiles(copyProfiles(current));
        }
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

  private static boolean isSameProfiles(@NonNull VRSettings a, @NonNull VRSettings b) {
    return a.getProfiles().stream().map(p -> p.getId() + "=" + p.getName()).toList()
        .equals(b.getProfiles().stream().map(p -> p.getId() + "=" + p.getName()).toList());
  }

  //-------------------- Table VR ini ---------------------------------------------------------------------------------

  /**
   * The ini the VR ini of the table is or would be swapped with: the one VPX reads for this table, but never a folder
   * ini. An active swap decides, as the ini of the table may have been resolved with another profile before.
   */
  @NonNull
  private File getSwappableIniFile(@NonNull Game game) {
    File swappedIni = getSwappedTableIni(game);
    return swappedIni != null ? swappedIni : game.getTableIniFile();
  }

  /**
   * @return the ini the VR ini of the table is currently in place of, null if it is not in use
   */
  @Nullable
  public File getSwappedTableIni(@NonNull Game game) {
    File vrIniFile = getSwappedVRIni(game);
    return vrIniFile != null ? tableIniSwapper.findSwappedIni(vrIniFile) : null;
  }

  /**
   * @return the VR ini that is currently in place of the table ini (so the file itself does not exist), null if there is none
   */
  @Nullable
  public File getSwappedVRIni(@NonNull Game game) {
    for (File vrIniFile : getVRIniCandidates(game)) {
      if (tableIniSwapper.findSwappedIni(vrIniFile) != null) {
        return vrIniFile;
      }
    }
    return null;
  }

  /**
   * The VR ini of the active profile, followed by the one of the default profile, which is used if there is no other.
   */
  @NonNull
  private static List<File> getVRIniCandidates(@NonNull Game game) {
    File vrIniFile = game.getVRIniFile();
    File defaultIniFile = VRTableIniSwapper.getVRIniFile(game.getIniFile());
    return vrIniFile.equals(defaultIniFile) ? List.of(vrIniFile) : List.of(vrIniFile, defaultIniFile);
  }

  /**
   * @return true if VPX 10.9 reads and writes the VR ini of the table right now
   */
  private boolean isTableRunningInVR(@NonNull Game game) {
    GameStatus status = isVRModeActive() ? frontendStatusService.getGameStatus() : null;
    return status != null && status.isActive() && status.getGameId() == game.getId();
  }

  /**
   * Creates the VR ini of the table as a copy of the ini VPX uses for it, or as an empty file if there is none.
   */
  public boolean createTableVRIni(@NonNull Game game) {
    File iniFile = getSwappableIniFile(game);
    File vrIniFile = game.getVRIniFile();
    if (tableIniSwapper.isSwapped(iniFile) || isTableRunningInVR(game)) {
      LOG.warn("Cannot create VR ini {}, the VR ini is currently in use.", vrIniFile.getAbsolutePath());
      return false;
    }
    if (vrIniFile.exists()) {
      LOG.info("VR ini {} already exists.", vrIniFile.getAbsolutePath());
      return true;
    }

    try {
      //the VR ini replaces all settings of the table, also the ones of a folder ini
      File defaultVrIni = VRTableIniSwapper.getVRIniFile(game.getIniFile());
      File sourceFile = defaultVrIni.isFile() ? defaultVrIni : game.getEffectiveIniFile();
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
      tableIniSwapper.swapIn(iniFile, findVRIni(game));
    }
    return tableIniSwapper.isSwapped(iniFile);
  }

  public boolean deleteTableVRIni(@NonNull Game game) {
    File vrIniFile = game.getVRIniFile();
    if (tableIniSwapper.isSwapped(getSwappableIniFile(game)) || isTableRunningInVR(game)) {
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
   * Makes VPX use the VR ini of the table. This runs synchronously before the emulator is started.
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

    File vpxIni = prepareLaunch(game);

    //swaps of tables that never received an exit event, e.g. after a launch from the Studio
    File iniFile = getSwappableIniFile(game);
    for (File activeSwap : tableIniSwapper.getActiveSwaps()) {
      if (!activeSwap.getAbsolutePath().equals(iniFile.getAbsolutePath())) {
        tableIniSwapper.swapOut(activeSwap);
      }
    }

    LOG.info("VR mode is active, preparing VR ini for \"{}\"", game.getGameDisplayName());
    File vrIni = findVRIni(game);
    //the profile of the desktop if there is no VR ini, or if it is in place of the table ini already
    boolean useProfile = vrIni.isFile() && !tableIniSwapper.isSwapped(iniFile);
    if (vpxIni != null && iniOverrides.setTableProfile(vpxIni, useProfile ? getProfileName(vrIni) : null) && useProfile) {
      LOG.info("VPX reads the VR ini {}", vrIni.getAbsolutePath());
      return;
    }
    tableIniSwapper.swapIn(iniFile, vrIni);
  }

  @NonNull
  private static File findVRIni(@NonNull Game game) {
    List<File> candidates = getVRIniCandidates(game);
    return candidates.stream().filter(File::isFile).findFirst().orElse(candidates.getFirst());
  }

  /**
   * @return the value of {@code [Global] ProfileName} that makes VPX 10.9 read the given VR ini, e.g. ".vr" for "Table.vr.ini"
   */
  @NonNull
  private static String getProfileName(@NonNull File vrIni) {
    return FilenameUtils.removeExtension(Objects.requireNonNull(VRTableIniSwapper.findSuffix(vrIni.getName())));
  }

  /**
   * VPX may have created its ini in the meantime, or the VR version has been edited. A table can also have its own
   * executable, which may not support VR.
   *
   * @return the VPinballX.ini with the VR values if VPX 10.9 is started, null if the files must be swapped
   */
  @Nullable
  private File prepareLaunch(@NonNull Game game) {
    File preparedIni = null;
    try {
      GameEmulator gameEmulator = emulatorService.getGameEmulator(game.getEmulatorId());
      if (gameEmulator == null) {
        return null;
      }
      File ini = vpxService.getVPXFile(gameEmulator);
      if (ini != null && isIniOverridden(gameEmulator, ini) && !isVpxRunning()) {
        synchronized (toggleLock) {
          if (isVRModeActive()) {
            applyIniOverrides(ini);
            preparedIni = iniOverrides.isApplied(ini) ? ini : null;
          }
        }
      }

      File exe = vpxCommandLineService.getLaunchExe(game, null);
      String exeVersion = exe != null ? EmulatorVersion.resolveExe(exe) : null;
      if (exeVersion != null && !EmulatorVersion.isVpx109CommandLine(exeVersion)) {
        //an older version for this table only, it does not know the profiles
        preparedIni = null;
      }
      if (exe != null && isBuildWithoutVR(exe.getName(), gameEmulator.getEmulatorVersion())) {
        LOG.warn("\"{}\" is started with {}, which does not support VR. Only the BGFX build of VPX 10.9 does.", game.getGameDisplayName(), exe.getName());
        Locale locale = ServerMessages.resolveLocalLocale();
        notificationService.showNotificationNow(NotificationFactory.createNotification(null, game.getGameDisplayName(),
            ServerMessages.get("vr.notification.title", locale), ServerMessages.get("vr.notification.build_without_vr", locale, exe.getName())));
      }
    }
    catch (Exception e) {
      LOG.error("Failed to prepare the VR launch of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
    }
    return preparedIni;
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
        iniOverrides.revertAll();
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
    iniOverrides = new VRIniOverrides(new File(vrFolder, INI_OVERRIDES_JOURNAL));

    Game.setVRProfileSupplier(this::getActiveProfileId);
    vpxSettingsService.setDesktopProfileResolver((ini, profile) -> iniOverrides.getDesktopProfile(new File(ini), profile));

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
