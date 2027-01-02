package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.directb2s.TableBackglassPlugin;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.directb2s.B2SPluginSettings;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni.Location;
import de.mephisto.vpin.server.vpx.VpxLaunchOptions.LaunchLine;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.Predicate;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where a VPX emulator keeps its settings: the VPinballX.ini it reads (also with {@code -PrefPath} / {@code -Ini} in
 * its launch line) and the plugin folders set in it, see {@link VpxLaunchOptions} and {@link VpxPluginFolders}.
 */
@Service
public class VpxSettingsService implements org.springframework.beans.factory.InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(VpxSettingsService.class);

  /**
   * The first release that uses an ini without a version next to the executable directly and resolves relative folders
   * against the installation folder (vpinball commit 36d0ac1ab).
   */
  private static final String PORTABLE_INI_VERSION = "10.9.0.7565";

  @Autowired
  @Lazy
  private FrontendService frontendService;

  @Autowired
  private SystemService systemService;

  @Override
  public void afterPropertiesSet() {
    // the effective table ini of a game depends on the profile of its emulator
    de.mephisto.vpin.server.games.Game.setProfileNameResolver(this::getProfileName);
  }

  /**
   * The profile of the VPinballX.ini of the emulator, {@code [Global] ProfileName}: VPX 10.9 prefers the table ini
   * {@code <table><profile>.ini} then, see {@link de.mephisto.vpin.server.games.Game#findEffectiveIniFile(File, String)}.
   *
   * @return null if none is set or the emulator is no VPX 10.8.1+ emulator
   */
  @Nullable
  public String getProfileName(@Nullable GameEmulator emulator) {
    if (emulator == null || !emulator.isVpxEmulator() || !EmulatorVersion.isVpxPerTableFileLayoutSupported(emulator.getEmulatorVersion())) {
      return null;
    }
    try {
      File ini = findIniFile(emulator);
      if (ini == null) {
        return null;
      }
      // read for every game of a list (see Game#getIniPath), so cached until the ini changes
      String key = ini.getAbsolutePath();
      long lastModified = ini.lastModified();
      CachedProfile cached = profileCache.get(key);
      if (cached != null && cached.lastModified() == lastModified) {
        return cached.profile();
      }
      String profile = VpxIni.readValues(ini).getOrDefault("global", Map.of()).get("profilename");
      profile = profile != null && !profile.trim().isEmpty() ? profile.trim() : null;
      BinaryOperator<String> resolver = desktopProfileResolver;
      if (profile != null && resolver != null) {
        profile = resolver.apply(key, profile);
      }
      profileCache.put(key, new CachedProfile(lastModified, profile));
      return profile;
    }
    catch (Exception e) {
      LOG.warn("Failed to read the profile of \"{}\": {}", emulator.getName(), e.getMessage());
      return null;
    }
  }

  /**
   * The VR mode sets the profile for the VR ini of the table that is played, which is not the ini of the table.
   *
   * @param resolver gets the path of the VPinballX.ini and its profile, returns the profile without VR
   */
  public void setDesktopProfileResolver(@NonNull BinaryOperator<String> resolver) {
    desktopProfileResolver = resolver;
    profileCache.clear();
  }

  @Nullable
  private volatile BinaryOperator<String> desktopProfileResolver;

  private final Map<String, CachedFolders> folderCache = new ConcurrentHashMap<>();

  private record CachedProfile(long lastModified, @Nullable String profile) {
  }

  private final Map<String, CachedProfile> profileCache = new ConcurrentHashMap<>();
  private final Map<String, CachedValues> valuesCache = new ConcurrentHashMap<>();

  @NonNull
  public VpxLaunchOptions getLaunchOptions(@Nullable GameEmulator emulator) {
    VpxLaunchOptions options = VpxLaunchOptions.of(emulator);
    // visualPinball.configFile of the system properties applies to all emulators, see VPXService#getVPXFile
    File configFile = !OSUtil.isWindows() && systemService != null ? systemService.getStandaloneConfigFile() : null;
    return configFile != null ? new VpxLaunchOptions(options.prefPath(), configFile) : options;
  }

  /**
   * @return the existing VPinballX.ini VPX reads for the given emulator, null if there is none (yet)
   */
  @Nullable
  public File findIniFile(@NonNull GameEmulator emulator) {
    return VpxIni.find(appData(), emulator.getInstallationFolder(), emulator.getEmulatorVersion(), getLaunchOptions(emulator));
  }

  /**
   * @return the VPinballX.ini the launch line of the emulator points to, whether it exists or not (VPX creates it on
   * its first start), null if the launch line does not set the settings location
   */
  @Nullable
  public File getLaunchLineIniFile(@NonNull GameEmulator emulator) {
    VpxLaunchOptions options = getLaunchOptions(emulator);
    if (options.iniFile() != null) {
      return options.iniFile();
    }
    if (options.prefPath() != null) {
      return new File(options.prefPath(), VpxIni.INI);
    }
    return null;
  }

  /**
   * @return the launch line options with their raw text and unresolved values
   */
  @NonNull
  public LaunchLine getLaunchLine(@Nullable GameEmulator emulator) {
    return VpxLaunchOptions.inspect(emulator);
  }

  /**
   * @return the VPinballX.ini VPX reads for the given emulator and where it comes from, null if there is none (yet)
   */
  @Nullable
  public Location locateIniFile(@NonNull GameEmulator emulator) {
    return VpxIni.locate(appData(), emulator.getInstallationFolder(), emulator.getEmulatorVersion(), getLaunchOptions(emulator));
  }

  /**
   * The preference folder of VPX 10.8.1+ ({@code FileLocator::m_prefPath}): the {@code -PrefPath} folder of the launch line,
   * otherwise {@code %APPDATA%/VPinballX/<major.minor>}. VPX also searches scripts in it, its user and its scripts folder.
   *
   * @return null for older or unknown versions
   */
  @Nullable
  public File getPrefFolder(@NonNull GameEmulator emulator) {
    if (!EmulatorVersion.isVpxPerTableFileLayoutSupported(emulator.getEmulatorVersion())) {
      return null;
    }
    VpxLaunchOptions options = getLaunchOptions(emulator);
    if (options.prefPath() != null) {
      return options.prefPath();
    }
    Location expected = VpxIni.expected(appData(), emulator.getEmulatorVersion(), VpxLaunchOptions.NONE);
    return expected != null ? expected.file().getParentFile() : null;
  }

  /**
   * @return the files VPX can write its log to: next to the settings (vpinball {@code Logger::SetupLogger}) or, for
   * portable installations, next to the executable. They don't have to exist.
   */
  @NonNull
  public List<File> getLogFiles(@NonNull GameEmulator emulator) {
    File ini = findIniFile(emulator);
    return java.util.stream.Stream.of(getPrefFolder(emulator), ini != null ? ini.getParentFile() : null, emulator.getInstallationFolder())
        .filter(Objects::nonNull).distinct().map(folder -> new File(folder, "vpinball.log")).toList();
  }

  /**
   * The "AppOnly" file layout of VPX 10.8.1+ (vpinball {@code FileLocator::UpdateFileLayoutMode}): there is no
   * VPinballX.ini in the preference folder ({@code -PrefPath} or {@code %APPDATA%/VPinballX/<major.minor>}), but one
   * next to the executable. VPX then keeps the user files in the user folder of the installation like before 10.9;
   * otherwise ("AppPrefData") in the user folder next to each table.
   */
  public boolean isAppOnlyFileLayout(@NonNull GameEmulator emulator) {
    File installationFolder = emulator.getInstallationFolder();
    if (installationFolder == null || !new File(installationFolder, VpxIni.INI).isFile()) {
      return false;
    }
    VpxLaunchOptions options = getLaunchOptions(emulator);
    File prefIni;
    if (options.prefPath() != null) {
      prefIni = new File(options.prefPath(), VpxIni.INI);
    }
    else {
      VpxIni.Location expected = VpxIni.expected(appData(), emulator.getEmulatorVersion(), VpxLaunchOptions.NONE);
      if (expected == null) {
        return false;
      }
      prefIni = expected.file();
    }
    return !prefIni.isFile();
  }

  /**
   * @return the VPinballX.ini VPX creates on its first start, null if the version is unknown and the launch line does
   * not set the location
   */
  @Nullable
  public Location getExpectedIniFile(@NonNull GameEmulator emulator) {
    return VpxIni.expected(appData(), emulator.getEmulatorVersion(), getLaunchOptions(emulator));
  }

  /**
   * @return the VPinballX.ini VPX uses if it is started without the options of the frontend, e.g. from the Explorer
   */
  @Nullable
  public File getDefaultIniFile(@NonNull GameEmulator emulator) {
    Location location = VpxIni.expected(appData(), emulator.getEmulatorVersion(), VpxLaunchOptions.NONE);
    return location != null ? location.file() : null;
  }

  /**
   * VPX 10.9+ creates its VPinballX.ini with the first start, by copying the one of an older version (vpinball
   * {@code FileLocator::SetupPrefPath}). Until then {@link #findIniFile(GameEmulator)} may return the ini of the older
   * version: changes in it would affect that version instead. Since build 7565, an ini without a version next to the
   * executable (e.g. an empty one) selects the portable layout and is used from the first start on.
   *
   * @return true if the ini VPX really uses for this emulator exists
   */
  public boolean isIniCreated(@NonNull GameEmulator emulator) {
    Location location = locateIniFile(emulator);
    if (location == null) {
      return false;
    }
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      // the location changed between the 10.8 builds, any of them may be in use
      return true;
    }
    return switch (location.source()) {
      case APPDATA_LEGACY -> false;
      case EXE_FOLDER -> {
        // used if the preference folder exists without an ini, otherwise it is copied into the new folder by older builds or
        // if another version wrote it
        File prefFolder = getPrefFolder(emulator);
        yield (prefFolder != null && prefFolder.isDirectory()) || isPortableIni(emulator, location.file());
      }
      default -> true;
    };
  }

  private static boolean isPortableIni(@NonNull GameEmulator emulator, @NonNull File ini) {
    if (VpxIni.compareVersion(emulator.getEmulatorVersion(), PORTABLE_INI_VERSION) < 0) {
      return false;
    }
    try {
      // an empty version counts as one for VPX
      return VpxIni.readSections(ini).entrySet().stream()
          .filter(section -> section.getKey().equalsIgnoreCase("Version"))
          .noneMatch(section -> section.getValue().keySet().stream().anyMatch("VPinball"::equalsIgnoreCase));
    }
    catch (IOException e) {
      LOG.warn("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage());
      return false;
    }
  }

  /**
   * @throws IllegalStateException if VPX has not created its own ini yet, see {@link #isIniCreated(GameEmulator)}
   */
  public void checkIniCreated(@NonNull GameEmulator emulator) {
    if (!isIniCreated(emulator)) {
      throw new IllegalStateException("VPX has not created the VPinballX.ini of \"" + emulator.getName() + "\" yet. Start VPX once to create it.");
    }
  }

  /**
   * @return the other existing VPinballX.ini files VPX does not read for this emulator (e.g. the one of 10.8 in
   * AppData after an update to 10.9)
   */
  @NonNull
  public List<File> getIgnoredIniFiles(@NonNull GameEmulator emulator) {
    File used = findIniFile(emulator);
    File usedAbsolute = used != null ? used.getAbsoluteFile() : null;
    return VpxIni.existingInis(appData(), emulator.getInstallationFolder(), getLaunchOptions(emulator)).stream()
        .filter(f -> !f.equals(usedAbsolute))
        .toList();
  }

  /**
   * @return all values of the VPinballX.ini of the emulator (lowercase section and key), empty if there is no ini
   */
  @NonNull
  public Map<String, Map<String, String>> getIniValues(@NonNull GameEmulator emulator) {
    File ini = findIniFile(emulator);
    if (ini == null) {
      return Map.of();
    }
    try {
      return VpxIni.readValues(ini);
    }
    catch (Exception e) {
      LOG.error("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
      return Map.of();
    }
  }

  /**
   * @return the plugin folders set in the VPinballX.ini of the given emulator, {@link VpxPluginFolders#NONE} for
   * other emulators or if there is no ini
   */
  @NonNull
  public VpxPluginFolders getPluginFolders(@Nullable GameEmulator emulator) {
    if (emulator == null || !emulator.isVpxEmulator()) {
      return VpxPluginFolders.NONE;
    }
    File ini = findIniFile(emulator);
    if (ini == null) {
      return VpxPluginFolders.NONE;
    }
    String key = emulator.getId() + "|" + ini.getAbsolutePath();
    long lastModified = ini.lastModified();
    CachedFolders cached = folderCache.get(key);
    if (cached != null && cached.lastModified == lastModified && Objects.equals(cached.version, emulator.getEmulatorVersion())) {
      return cached.folders;
    }

    VpxPluginFolders folders = VpxPluginFolders.NONE;
    try {
      folders = VpxPluginFolders.of(VpxIni.readValues(ini), emulator.getEmulatorVersion(), emulator.getInstallationFolder());
      if (!folders.isEmpty()) {
        LOG.info("VPX plugin folders of \"{}\" ({}): {}", emulator.getName(), ini.getAbsolutePath(), folders);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read the plugin folders of {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
    }
    folderCache.put(key, new CachedFolders(lastModified, emulator.getEmulatorVersion(), folders));
    return folders;
  }

  /**
   * @return true if the given plugin is enabled in the VPinballX.ini of the emulator, see
   * {@link VpxPluginFolders#isPluginEnabled(Map, String, String)} (VPX 10.9 enables its core plugins by default, also
   * without an ini). The values are cached until the ini changes. The plugins that are not part of VPX must
   * be installed too, their section stays in the ini if they are removed.
   */
  public boolean isPluginEnabled(@NonNull GameEmulator emulator, @NonNull String pluginId) {
    return VpxPluginFolders.isPluginEnabled(getCachedIniValues(emulator), pluginId, emulator.getEmulatorVersion())
        && (!VpxPlugins.isExternalPlugin(pluginId) || isPluginFolderInstalled(emulator, pluginId));
  }

  /**
   * @return the state of the plugin for a table whose ini has a value for it. The value is ignored if it enables a
   * backglass plugin that is not installed, e.g. because the ini comes from another emulator.
   */
  public boolean isTablePluginEnabled(@NonNull GameEmulator emulator, @NonNull String pluginId, boolean tableValue) {
    return tableValue && (!VpxPlugins.isExternalBackglassPlugin(pluginId) || isPluginFolderInstalled(emulator, pluginId));
  }

  /**
   * @return true if one of the plugins folders VPX scans has the folder of the plugin
   */
  public boolean isPluginFolderInstalled(@NonNull GameEmulator emulator, @NonNull String pluginId) {
    return java.util.stream.Stream.of(emulator.getInstallationFolder(), getPrefFolder(emulator))
        .filter(Objects::nonNull)
        .anyMatch(folder -> new File(folder, "plugins/" + pluginId.toLowerCase(java.util.Locale.ROOT) + "/plugin.cfg").isFile());
  }

  /** the plugins tables depend on, only these are enabled by {@link #enablePlugins(GameEmulator, List)} */
  static final List<String> TABLE_PLUGINS = List.of("PinMAME", VpxPlugins.B2S, VpxPlugins.B2S_PRO, "PUP", "Serum", "VNI", "AltSound", "FlexDMD");

  /**
   * Enables the given plugins in the VPinballX.ini of the emulator, the ones already enabled and unknown ones are
   * skipped. VPX writes the ini when it exits, so it must not run. Only one of the backglass plugins is enabled: B2S is
   * skipped if a plugin that replaces it is used, the others are disabled if B2S Pro gets enabled.
   *
   * @throws IllegalStateException if a plugin has to be enabled, but VPX is running or has not created its ini yet
   */
  public void enablePlugins(@NonNull GameEmulator emulator, @Nullable List<String> pluginIds) throws java.io.IOException {
    if (pluginIds == null || pluginIds.isEmpty()) {
      return;
    }
    File ini = findIniFile(emulator);
    Map<String, Map<String, String>> values = ini != null && ini.isFile() ? VpxIni.readValues(ini) : Map.of();
    boolean proInstalled = isPluginFolderInstalled(emulator, VpxPlugins.B2S_PRO);
    List<String> replacements = VpxPlugins.EXTERNAL_BACKGLASS_PLUGINS.stream()
        .filter(id -> isPluginFolderInstalled(emulator, id) && VpxPluginFolders.isPluginEnabled(values, id, emulator.getEmulatorVersion()))
        .toList();
    boolean b2sReplaced = !replacements.isEmpty() || (proInstalled && pluginIds.stream().anyMatch(VpxPlugins.B2S_PRO::equalsIgnoreCase));
    List<String> disabled = TABLE_PLUGINS.stream()
        .filter(id -> !VpxPlugins.B2S_PRO.equals(id) || proInstalled)
        .filter(id -> !VpxPlugins.B2S.equals(id) || !b2sReplaced)
        .filter(id -> pluginIds.stream().anyMatch(id::equalsIgnoreCase))
        .filter(id -> !VpxPluginFolders.isPluginEnabled(values, id, emulator.getEmulatorVersion()))
        .toList();
    if (disabled.isEmpty()) {
      return;
    }
    checkIniCreated(emulator);
    if (isVpxRunning()) {
      throw new IllegalStateException("The VPX plugins can not be enabled while VPX is running. Close it first.");
    }
    for (String id : disabled) {
      VpxIni.setPluginEnabled(ini, id, true);
    }
    if (disabled.contains(VpxPlugins.B2S_PRO)) {
      // written with a section, the plugin is enabled without one
      VpxIni.setValues(ini, "Plugin." + VpxPlugins.B2S, Map.of("Enable", "0"));
      boolean legacyUsed = replacements.contains(VpxPlugins.B2S_LEGACY)
          && !VpxPluginFolders.isPluginEnabled(values, VpxPlugins.B2S, emulator.getEmulatorVersion());
      if (replacements.contains(VpxPlugins.B2S_LEGACY)) {
        VpxIni.setPluginEnabled(ini, VpxPlugins.B2S_LEGACY, false);
      }
      copyBackglassPluginSettings(emulator, legacyUsed ? VpxPlugins.B2S_LEGACY : VpxPlugins.B2S, VpxPlugins.B2S_PRO);
    }
    LOG.info("Enabled the plugins {} in {}", disabled, ini.getAbsolutePath());
  }

  /**
   * Every backglass plugin reads its own section, so the settings of the tables of the emulator are copied if another
   * plugin is used, see {@link B2SPluginSettings#copySettings(File, String, String)}. Tables without an ini use the settings of
   * the VPinballX.ini, which are not copied. A folder ini is changed once for all tables that read it.
   */
  void copyBackglassPluginSettings(@NonNull GameEmulator emulator, @NonNull String fromPluginId, @NonNull String toPluginId) {
    int copied = updateTableInis(emulator,
        ini -> B2SPluginSettings.copySettings(ini, getBackglassPluginSection(fromPluginId), getBackglassPluginSection(toPluginId)));
    LOG.info("Copied the {} settings of {} table ini file(s) of \"{}\" to the {} plugin", fromPluginId, copied, emulator.getName(), toPluginId);
  }

  /**
   * For a plugin that has been replaced in the VPinballX.ini, see
   * {@link B2SPluginSettings#clearReplacedPlugin(File, String, String)}.
   */
  void clearReplacedBackglassPlugin(@NonNull GameEmulator emulator, @NonNull String replacedPluginId, @NonNull String pluginId) {
    updateTableInis(emulator,
        ini -> B2SPluginSettings.clearReplacedPlugin(ini, getBackglassPluginSection(replacedPluginId), getBackglassPluginSection(pluginId)));
  }

  /**
   * The tables that use the plugin although it has been uninstalled use the one of the VPinballX.ini again.
   */
  void resetTableBackglassPlugin(@NonNull GameEmulator emulator, @NonNull String pluginId) {
    int reset = updateTableInis(emulator, ini -> resetTableBackglassPlugin(ini, emulator, pluginId));
    LOG.info("Reset the backglass plugin {} of {} table ini file(s) of \"{}\"", pluginId, reset, emulator.getName());
  }

  private boolean resetTableBackglassPlugin(@NonNull File ini, @NonNull GameEmulator emulator, @NonNull String pluginId) throws java.io.IOException {
    String section = getBackglassPluginSection(pluginId);
    if (!Boolean.TRUE.equals(B2SPluginSettings.getEnabled(ini, section))) {
      return false;
    }
    return B2SPluginSettings.selectPlugin(ini, null, section, toSection(getUsedPlugin(id -> isPluginEnabled(emulator, id))));
  }

  /**
   * A table ini that comes from another emulator may select a backglass plugin this emulator does not have: the one of the
   * VPinballX.ini is used then.
   *
   * @return true if the ini was changed
   */
  public boolean resetMissingBackglassPlugin(@NonNull File ini, @NonNull GameEmulator emulator) throws java.io.IOException {
    boolean changed = false;
    for (String id : VpxPlugins.EXTERNAL_BACKGLASS_PLUGINS) {
      if (!isPluginFolderInstalled(emulator, id)) {
        changed |= resetTableBackglassPlugin(ini, emulator, id);
      }
    }
    return changed;
  }

  /**
   * Updates the inis of all tables of the emulator. A folder ini is changed once for all tables that read it.
   *
   * @return the number of changed files
   */
  private int updateTableInis(@NonNull GameEmulator emulator, Game.@NonNull IniUpdate update) {
    Set<File> inis = new LinkedHashSet<>();
    for (Game game : frontendService.getGamesByEmulator(emulator.getId())) {
      File ini = game.getEffectiveIniFile();
      if (ini.isFile()) {
        inis.add(ini);
      }
    }
    int changed = 0;
    for (File ini : inis) {
      try {
        if (update.apply(ini)) {
          changed++;
        }
      }
      catch (Exception e) {
        LOG.error("Failed to update the backglass plugin settings of {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
      }
    }
    return changed;
  }

  /**
   * Which backglass plugin VPX uses for the table: the ini of the table overrides the VPinballX.ini.
   */
  @NonNull
  public TableBackglassPlugin getTableBackglassPlugin(@NonNull Game game) {
    TableBackglassPlugin result = new TableBackglassPlugin();
    result.setGameId(game.getId());
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !emulator.isVpxEmulator() || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      return result;
    }
    result.setSupported(true);
    result.setInstalledPlugins(VpxPlugins.BACKGLASS_PLUGINS.stream().filter(id -> isPluginFolderInstalled(emulator, id)).toList());
    result.setDefaultPlugin(getUsedPlugin(id -> isPluginEnabled(emulator, id)));

    boolean tableValues = false;
    List<String> enabled = new java.util.ArrayList<>();
    for (String id : VpxPlugins.BACKGLASS_PLUGINS) {
      Boolean tableValue = VpxIni.parseBool(getTableIniValue(game, "Plugin." + id, "Enable"));
      tableValues |= tableValue != null;
      if (tableValue != null ? isTablePluginEnabled(emulator, id, tableValue) : isPluginEnabled(emulator, id)) {
        enabled.add(id);
      }
      else if (Boolean.TRUE.equals(tableValue)) {
        result.setMissingPlugin(id);
      }
    }
    result.setSelectedPlugin(tableValues ? getUsedPlugin(enabled::contains) : null);
    result.setConflict(enabled.size() > 1);
    return result;
  }

  /**
   * Selects the backglass plugin of a table in its ini, the other ones are disabled for the table. The settings of the
   * table are copied to the plugin.
   *
   * @param pluginId an installed backglass plugin, null to use the one of the VPinballX.ini
   * @throws IllegalArgumentException if the plugin is not installed
   * @throws IllegalStateException    if VPX is running, it writes its settings when it exits
   */
  public void setTableBackglassPlugin(@NonNull Game game, @Nullable String pluginId) throws java.io.IOException {
    TableBackglassPlugin current = getTableBackglassPlugin(game);
    if (!current.isSupported() || (pluginId != null && !current.getInstalledPlugins().contains(pluginId))) {
      throw new IllegalArgumentException("The backglass plugin \"" + pluginId + "\" is not installed for \"" + game.getGameDisplayName() + "\".");
    }
    if (isVpxRunning()) {
      throw new IllegalStateException("VPX is running and overwrites its settings when it exits. Close it first.");
    }
    String former = current.getSelectedPlugin() != null ? current.getSelectedPlugin() : current.getDefaultPlugin();
    String used = pluginId != null ? pluginId : current.getDefaultPlugin();
    // only into the ini of this table, a folder ini is read by the other tables of the folder too
    game.updateTableIni(ini -> B2SPluginSettings.selectPlugin(ini, pluginId, toSection(former), toSection(used)));
    LOG.info("Set the backglass plugin of \"{}\" to {}", game.getGameDisplayName(), pluginId != null ? pluginId : "the default (" + used + ")");
  }

  /**
   * @return the plugin that shows the backglass, {@link TableBackglassPlugin#NONE} if none is enabled
   */
  @NonNull
  private static String getUsedPlugin(@NonNull Predicate<String> enabled) {
    return VpxPlugins.BACKGLASS_PLUGINS.stream().anyMatch(enabled)
        ? B2SPluginSettings.getSection(enabled).substring("Plugin.".length()) : TableBackglassPlugin.NONE;
  }

  @Nullable
  private static String toSection(@NonNull String pluginId) {
    return TableBackglassPlugin.NONE.equals(pluginId) ? null : getBackglassPluginSection(pluginId);
  }

  /** with the id as the plugin spells it */
  @NonNull
  private static String getBackglassPluginSection(@NonNull String pluginId) {
    return "Plugin." + VpxPlugins.BACKGLASS_PLUGINS.stream().filter(pluginId::equalsIgnoreCase).findFirst().orElseThrow();
  }

  public boolean isVpxRunning() {
    return de.mephisto.vpin.server.system.SystemService.isVPXRunning();
  }

  /**
   * Like {@link #getIniValues(GameEmulator)}, but the values are cached until the ini changes: for checks that run for
   * many tables or backglasses.
   */
  @NonNull
  public Map<String, Map<String, String>> getCachedIniValues(@NonNull GameEmulator emulator) {
    Map<String, Map<String, String>> values = Map.of();
    File ini = findIniFile(emulator);
    if (ini != null) {
      String key = ini.getAbsolutePath();
      long lastModified = ini.lastModified();
      CachedValues cached = valuesCache.get(key);
      if (cached != null && cached.lastModified == lastModified) {
        values = cached.values;
      }
      else {
        try {
          values = VpxIni.readValues(ini);
        }
        catch (Exception e) {
          LOG.error("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
        }
        valuesCache.put(key, new CachedValues(lastModified, values));
      }
    }
    return values;
  }

  /**
   * @param values the values of the VPinballX.ini, see {@link #getCachedIniValues(GameEmulator)}
   * @param game   the table whose ini overrides them, null for the values of all tables
   * @return the values VPX uses for the table
   */
  @NonNull
  public static Map<String, Map<String, String>> mergeTableIniValues(@NonNull Map<String, Map<String, String>> values, @Nullable Game game) {
    File ini = game != null ? game.getEffectiveIniFile() : null;
    if (ini == null || !ini.isFile()) {
      return values;
    }
    try {
      Map<String, Map<String, String>> merged = new HashMap<>(values);
      // blank values are left out, VPX uses the ones of the VPinballX.ini for them
      VpxIni.readValues(ini).forEach((name, tableSection) -> {
        Map<String, String> section = new HashMap<>(values.getOrDefault(name, Map.of()));
        section.putAll(tableSection);
        merged.put(name, section);
      });
      return merged;
    }
    catch (Exception e) {
      LOG.warn("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage());
      return values;
    }
  }

  /**
   * @return the value the ini of the table overrides, null if the one of the VPinballX.ini is used (also for empty values)
   */
  @Nullable
  public String getTableIniValue(@NonNull Game game, @NonNull String section, @NonNull String key) {
    File ini = game.getEffectiveIniFile();
    if (!ini.isFile()) {
      return null;
    }
    try {
      String value = VpxIni.readValues(ini).getOrDefault(section.toLowerCase(Locale.ROOT), Map.of()).get(key.toLowerCase(Locale.ROOT));
      return value != null && !value.isBlank() ? value.strip() : null;
    }
    catch (Exception e) {
      LOG.warn("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  /**
   * Overrides a value of the VPinballX.ini in the ini of this table only, the ini is created if there is none.
   *
   * @param value null to use the value of the VPinballX.ini again
   */
  public void setTableIniValue(@NonNull Game game, @NonNull String section, @NonNull String key, @Nullable String value) throws IOException {
    if (Objects.equals(value, getTableIniValue(game, section, key))) {
      return;
    }
    if (isVpxRunning()) {
      throw new IllegalStateException("VPX is running and overwrites its settings when it exits. Close it first.");
    }
    // VPX uses the VPinballX.ini for empty values
    String text = value != null ? value : "";
    game.updateTableIni(ini -> {
      if (!ini.isFile()) {
        Files.writeString(ini.toPath(), "[" + section + "]\r\n" + key + " = " + text + "\r\n", StandardCharsets.UTF_8);
        return true;
      }
      return VpxIni.setValues(ini, section, Map.of(key, text));
    });
    LOG.info("Set [{}] {} of \"{}\" to \"{}\"", section, key, game.getGameDisplayName(), text);
  }

  /**
   * Changes a value of the VPinballX.ini of the emulator.
   *
   * @throws IllegalStateException if VPX is running or has not created its ini yet
   */
  public void setIniValue(@NonNull GameEmulator emulator, @NonNull String section, @NonNull String key, @NonNull String value) throws IOException {
    setIniValues(emulator, section, Map.of(key, value));
  }

  /**
   * The text to store for a folder of the VPinballX.ini, so that portable installations can be moved. Like VPX, the current
   * text is kept as long as it is the same folder. Another folder is stored relative to the installation folder if the
   * current value is relative, or if it is part of an installation that has its ini in the installation folder. All other
   * folders are absolute, also for builds that don't resolve relative ones against the installation folder.
   */
  @NonNull
  public String toFolderValue(@NonNull GameEmulator emulator, @NonNull File ini, @NonNull String section, @NonNull String key, @NonNull File folder) throws IOException {
    File installationFolder = emulator.getInstallationFolder();
    if (installationFolder == null || VpxIni.compareVersion(emulator.getEmulatorVersion(), PORTABLE_INI_VERSION) < 0) {
      return folder.getAbsolutePath();
    }
    Map<String, Map<String, String>> values = VpxIni.readValues(ini);
    String stored = values.getOrDefault(section.toLowerCase(Locale.ROOT), Map.of()).get(key.toLowerCase(Locale.ROOT));
    boolean storedRelative = stored != null && !new File(stored).isAbsolute();
    Path root = installationFolder.getAbsoluteFile().toPath().normalize();
    Path target = folder.getAbsoluteFile().toPath().normalize();
    if (storedRelative) {
      File current = VpxPluginFolders.folderValue(values, section, key, installationFolder);
      if (current != null && current.getAbsoluteFile().toPath().normalize().equals(target)) {
        return stored;
      }
    }
    boolean portable = ini.getAbsoluteFile().toPath().normalize().startsWith(root);
    // there is no relative path to another drive
    if ((storedRelative && Objects.equals(root.getRoot(), target.getRoot())) || (portable && target.startsWith(root))) {
      String relative = root.relativize(target).toString();
      // an empty value means that no folder is set
      return relative.isEmpty() ? "." : relative;
    }
    return folder.getAbsolutePath();
  }

  /**
   * Changes several values of a section, see {@link #setIniValue(GameEmulator, String, String, String)}.
   */
  public void setIniValues(@NonNull GameEmulator emulator, @NonNull String section, @NonNull Map<String, String> values) throws IOException {
    File ini = findIniFile(emulator);
    if (ini == null || !ini.isFile()) {
      throw new IllegalStateException("No VPinballX.ini found for \"" + emulator.getName() + "\". Start VPX once to create it.");
    }
    if (isVpxRunning()) {
      throw new IllegalStateException("VPX is running and overwrites its settings when it exits. Close it first.");
    }
    if (VpxIni.setValues(ini, section, values)) {
      LOG.info("Set [{}] {} in {}", section, values, ini.getAbsolutePath());
    }
  }

  /**
   * The parent of the preference folder "VPinballX", {@code SDL_GetPrefPath} on Linux and macOS.
   */
  @NonNull
  File appData() {
    if (OSUtil.isLinux()) {
      return linuxAppData(System.getenv("XDG_DATA_HOME"), System.getProperty("user.home"));
    }
    if (OSUtil.isMac()) {
      return new File(System.getProperty("user.home"), "Library/Application Support");
    }
    String appData = System.getenv("APPDATA");
    return appData != null ? new File(appData) : new File(System.getProperty("user.home"), "AppData/Roaming");
  }

  @NonNull
  static File linuxAppData(@Nullable String dataHome, @NonNull String userHome) {
    return dataHome != null && !dataHome.isBlank() ? new File(dataHome) : new File(userHome, ".local/share");
  }

  private record CachedFolders(long lastModified, @Nullable String version, @NonNull VpxPluginFolders folders) {
  }

  private record CachedValues(long lastModified, @NonNull Map<String, Map<String, String>> values) {
  }
}
