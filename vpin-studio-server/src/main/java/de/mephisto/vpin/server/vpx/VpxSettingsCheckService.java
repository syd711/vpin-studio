package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Code;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayWindow;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.RendererPriority;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderKind;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.SetBy;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Severity;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.dof.DOFService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.directb2s.B2SPluginSettings;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Check of the settings of a VPX emulator (#1135): which VPinballX.ini VPX reads, where VPX 10.9 looks for each kind
 * of file (see {@link VpxPluginFolders}), which renderer fills its display windows, and where this differs from what
 * the Studio or the frontend expects. The check writes nothing, only
 * {@link #applyRecommendedPriorities(GameEmulator)}, {@link #savePriorities(GameEmulator, Map)},
 * {@link #setPluginFolder(GameEmulator, FolderKind, String)} and {@link #fix(GameEmulator, Code)} change the ini on request.
 * <p>
 * The lookup order of the plugins (vpinball sources, plugins/pinmame, altsound, serum, vni, pup, dof): the files next
 * to the table first, then the folder set in VPinballX.ini. Without such a folder, VPX 10.9 does not read the shared
 * VPinMAME altsound / altcolor folders or the PinUP Popper PUPVideos folder.
 */
@Service
public class VpxSettingsCheckService {
  private final static Logger LOG = LoggerFactory.getLogger(VpxSettingsCheckService.class);

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private SystemService systemService;

  /** the emulator validation uses this service */
  @Lazy
  @Autowired
  private EmulatorService emulatorService;

  @Lazy
  @Autowired
  private DOFService dofService;

  /**
   * The settings file and folder sections, without the tables.
   */
  @NonNull
  public VpxSettingsCheck check(@NonNull GameEmulator emulator) {
    return check(emulator, null);
  }

  /**
   * @param games the tables of the emulator, null to skip the table section
   */
  @NonNull
  public VpxSettingsCheck check(@NonNull GameEmulator emulator, @Nullable List<Game> games) {
    long start = System.currentTimeMillis();
    String version = emulator.getEmulatorVersion();
    VpxSettingsCheck check = new VpxSettingsCheck();
    check.setEmulatorId(emulator.getId());
    check.setVpxVersion(version);
    check.setPluginsSupported(EmulatorVersion.isVpxPerTableFileLayoutSupported(version));
    check.setDefaultsEnabled(EmulatorVersion.isVpx109CommandLine(version));

    File ini = checkIni(emulator, check);
    if (check.isPluginsSupported()) {
      Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
      Context context = new Context(emulator, values, ini);
      checkFolders(context, check);
      if (context.enabledByDefault()) {
        if (games != null) {
          systemService.refreshMonitorInfos();
        }
        checkDisplays(context, check);
      }
      if (games != null) {
        findVPinMameFallbacks(context, check);
        checkTables(context, games, check);
      }
    }

    for (FolderCheck folder : check.getFolders()) {
      if (folder.getCode() != null) {
        check.getFindings().add(new VpxSettingsCheck.Finding(folder.getCode(), folder.getArgs()));
      }
    }
    for (DisplayCheck display : check.getDisplays()) {
      check.getFindings().addAll(display.getFindings());
    }
    if (check.getTables() != null) {
      for (VpxSettingsCheck.TableFinding finding : check.getTables().getFindings()) {
        check.getFindings().add(new VpxSettingsCheck.Finding(finding.getCode(), List.of(String.valueOf(finding.getGameIds().size()))));
      }
    }
    // without the tables, the check runs for every request of the emulator list
    if (games != null) {
      LOG.info("VPX settings check of \"{}\" finished in {}ms, {} finding(s)", emulator.getName(), System.currentTimeMillis() - start, check.getFindings().size());
    }
    else {
      LOG.debug("VPX settings check of \"{}\" finished in {}ms, {} finding(s)", emulator.getName(), System.currentTimeMillis() - start, check.getFindings().size());
    }
    return check;
  }

  /**
   * The cheap findings that are reported as emulator validations, see {@link Code#isEmulatorValidation()}.
   */
  @NonNull
  public List<VpxSettingsCheck.Finding> getEmulatorFindings(@NonNull GameEmulator emulator) {
    if (!emulator.isVpxEmulator()) {
      return List.of();
    }
    try {
      return check(emulator).getFindings().stream().filter(f -> f.getCode().isEmulatorValidation()).toList();
    }
    catch (Exception e) {
      LOG.error("VPX settings check of \"{}\" failed: {}", emulator.getName(), e.getMessage(), e);
      return List.of();
    }
  }

  //------------------------------------------- A. settings file ------------------------------------------------------

  /**
   * @return the ini VPX reads or creates, null if unknown
   */
  @Nullable
  private File checkIni(@NonNull GameEmulator emulator, @NonNull VpxSettingsCheck check) {
    VpxSettingsCheck.IniInfo info = check.getIni();
    VpxLaunchOptions.LaunchLine launchLine = vpxSettingsService.getLaunchLine(emulator);
    if (!launchLine.options().isEmpty()) {
      info.setLaunchOption(String.join(" ", launchLine.options()));
    }
    for (String value : launchLine.unresolved()) {
      check.getFindings().add(new VpxSettingsCheck.Finding(Code.LAUNCH_OPTION_UNRESOLVED, List.of(value)));
    }

    VpxIni.Location location = vpxSettingsService.locateIniFile(emulator);
    if (location == null) {
      location = vpxSettingsService.getExpectedIniFile(emulator);
      if (location != null) {
        check.getFindings().add(new VpxSettingsCheck.Finding(Code.INI_NOT_CREATED, List.of(location.file().getAbsolutePath())));
      }
    }
    if (location != null) {
      info.setPath(location.file().getAbsolutePath());
      info.setExists(location.file().isFile());
      info.setSource(location.source());
    }
    info.setCreated(vpxSettingsService.isIniCreated(emulator));
    VpxIni.Location expected = vpxSettingsService.getExpectedIniFile(emulator);
    info.setExpectedPath(expected != null ? expected.file().getAbsolutePath() : null);

    List<File> ignored = vpxSettingsService.getIgnoredIniFiles(emulator);
    for (File f : ignored) {
      info.getIgnoredInis().add(new VpxSettingsCheck.IgnoredIni(f.getAbsolutePath(), f.lastModified()));
    }
    if (!ignored.isEmpty()) {
      check.getFindings().add(new VpxSettingsCheck.Finding(Code.INI_IGNORED, List.of(String.valueOf(ignored.size()))));
    }
    VpxInputSettings.Difference inputSettings = findIgnoredInputSettings(emulator);
    if (inputSettings != null) {
      check.getFindings().add(new VpxSettingsCheck.Finding(Code.INPUT_SETTINGS_IGNORED,
          List.of(String.valueOf(inputSettings.count()), inputSettings.source().getAbsolutePath())));
    }
    checkLegacySettings(emulator, check);
    return location != null ? location.file() : null;
  }

  /**
   * The settings of VPX 10.8 that VPX 10.9 ignores.
   */
  private void checkLegacySettings(@NonNull GameEmulator emulator, @NonNull VpxSettingsCheck check) {
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion()) || !vpxSettingsService.isIniCreated(emulator)) {
      return;
    }
    Map<String, Map<String, String>> values = vpxSettingsService.getCachedIniValues(emulator);
    LegacyInput legacy = findLegacyInput(emulator, values);
    if (legacy != null) {
      if (legacy.conversion() != null) {
        check.getFindings().add(new VpxSettingsCheck.Finding(Code.INPUT_SETTINGS_LEGACY,
            List.of(String.valueOf(legacy.conversion().count()), legacy.source().getAbsolutePath(), legacy.conversion().preview())));
      }
      if (legacy.sensorMissing()) {
        check.getFindings().add(new VpxSettingsCheck.Finding(Code.INPUT_SENSORS_UNSET, List.of()));
      }
    }
    Map<String, String> soundDevices = getInvalidSoundDevices(values);
    if (!soundDevices.isEmpty()) {
      check.getFindings().add(new VpxSettingsCheck.Finding(Code.SOUND_DEVICE_INVALID,
          List.of(soundDevices.entrySet().stream().map(e -> e.getKey() + " = " + e.getValue()).collect(Collectors.joining(", ")))));
    }
  }

  private record LegacyInput(@NonNull File source, VpxLegacyInput.@Nullable Conversion conversion, boolean sensorMissing) {
  }

  /**
   * VPX 10.9 copies the ini of the older version, so the old keys are usually in its own ini, otherwise in one it ignores.
   */
  @Nullable
  private LegacyInput findLegacyInput(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values) {
    File ini = vpxSettingsService.findIniFile(emulator);
    if (ini != null && VpxLegacyInput.hasKeys(values)) {
      return new LegacyInput(ini, VpxLegacyInput.convert(values, values), VpxLegacyInput.isSensorMissing(values, values));
    }
    for (File ignored : vpxSettingsService.getIgnoredIniFiles(emulator)) {
      try {
        Map<String, Map<String, String>> legacy = VpxIni.readValues(ignored);
        if (VpxLegacyInput.hasKeys(legacy)) {
          return new LegacyInput(ignored, VpxLegacyInput.convert(legacy, values), VpxLegacyInput.isSensorMissing(legacy, values));
        }
      }
      catch (Exception e) {
        LOG.warn("Failed to read {}: {}", ignored.getAbsolutePath(), e.getMessage());
      }
    }
    return null;
  }

  /**
   * VPX 10.9 searches the sound devices by name and uses the default device of the system if there is none.
   */
  @NonNull
  private static Map<String, String> getInvalidSoundDevices(@NonNull Map<String, Map<String, String>> values) {
    Map<String, String> player = values.getOrDefault("player", Map.of());
    Map<String, String> result = new LinkedHashMap<>();
    for (String key : List.of("SoundDevice", "SoundDeviceBG")) {
      String value = player.get(key.toLowerCase(Locale.ROOT));
      if (value != null && value.matches("-?\\d+")) {
        result.put(key, value);
      }
    }
    return result;
  }

  private VpxInputSettings.@Nullable Difference findIgnoredInputSettings(@NonNull GameEmulator emulator) {
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion()) || !vpxSettingsService.isIniCreated(emulator)) {
      return null;
    }
    return VpxInputSettings.findNewer(vpxSettingsService.getDefaultIniFile(emulator), vpxSettingsService.findIniFile(emulator));
  }

  //------------------------------------------- B. folders ------------------------------------------------------------

  private final class Context {
    final GameEmulator emulator;
    final Map<String, Map<String, String>> values;
    final File installationFolder;
    final String version;
    @Nullable
    final File ini;

    Context(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values, @Nullable File ini) {
      this.emulator = emulator;
      this.values = values;
      this.installationFolder = emulator.getInstallationFolder();
      this.version = emulator.getEmulatorVersion();
      this.ini = ini;
    }

    /** VPX 10.9 enables the core plugins without an Enable key */
    boolean enabledByDefault() {
      return EmulatorVersion.isVpx109CommandLine(version);
    }

    boolean enabled(@NonNull String pluginId) {
      return VpxPluginFolders.isPluginEnabled(values, pluginId, version);
    }

    @Nullable
    File folder(@NonNull String pluginId, @NonNull String key) {
      return VpxPluginFolders.folderValue(values, "plugin." + pluginId, key, installationFolder);
    }

    /**
     * The shared VPinMAME folder, the one of the emulator first.
     */
    @Nullable
    File mameFolder() {
      return !StringUtils.isEmpty(emulator.getMameDirectory()) ? emulator.getMameFolder() : vPinMameService.getMameFolder();
    }

    @Nullable
    File pinupFolder() {
      File folder = systemService.getPinupInstallationFolder();
      return folder != null && folder.isDirectory() ? folder : null;
    }
  }

  private void checkFolders(@NonNull Context c, @NonNull VpxSettingsCheck check) {
    List<FolderCheck> folders = check.getFolders();
    folders.add(checkPinMame(c));
    folders.add(checkPluginFolder(c, FolderKind.ALTSOUND, "AltSound", "Folder"));
    folders.add(checkPluginFolder(c, FolderKind.SERUM, "Serum", "SerumPath"));
    folders.add(checkPluginFolder(c, FolderKind.VNI, "VNI", "VniPath"));
    folders.add(checkPup(c));
    folders.add(checkDof(c));
    folders.add(checkTableFolders(c));
  }

  /** a VPinMAME folder and the version of the VPX installation it belongs to, null if unknown */
  private record MameSource(@NonNull File folder, @Nullable String version) {
  }

  /**
   * Offers the VPinMAME folders of older VPX installations (10.8) as fallback for the plugins that can use them, with
   * the files the plugins read: PinMAME, ALT sound and the colorizations.
   */
  private void findVPinMameFallbacks(@NonNull Context c, @NonNull VpxSettingsCheck check) {
    List<MameSource> sources = new ArrayList<>();
    for (GameEmulator other : emulatorService.getGameEmulators()) {
      String version = VpxVersions.getMinorVersion(other.getEmulatorVersion());
      if (other.isVpxEmulator() && other.getId() != c.emulator.getId() && version != null && !VpxVersions.isVpx109(version)
          && !StringUtils.isEmpty(other.getMameDirectory())) {
        sources.add(new MameSource(other.getMameFolder(), version));
      }
    }
    for (File folder : new File[]{c.mameFolder(), vPinMameService.getMameFolder()}) {
      if (folder != null) {
        sources.add(new MameSource(folder, null));
      }
    }

    for (FolderCheck row : check.getFolders()) {
      if (!row.isPluginEnabled()) {
        continue;
      }
      File current = row.getFolder() != null ? new File(row.getFolder()) : null;
      for (MameSource source : sources) {
        File folder = getVPinMameFallback(row.getKind(), source.folder());
        if (folder == null) {
          continue;
        }
        // the first usable one is offered, unless it is used already or the fix of the finding sets it
        boolean fixed = row.getCode() == Code.PINMAME_PATH_MISSING && row.getArgs().size() > 1 && isSameFolder(new File(row.getArgs().getLast()), folder);
        if (!fixed && (current == null || !isSameFolder(current, folder))) {
          row.setVpinMameFolder(folder.getAbsolutePath());
          row.setVpinMameVersion(source.version());
        }
        break;
      }
    }
  }

  /**
   * @return the folder in the VPinMAME folder the plugin can use, null if it finds no files there: the Serum plugin
   * only loads .cROMc files, the VNI plugin needs a .pal file
   */
  @Nullable
  private static File getVPinMameFallback(@NonNull FolderKind kind, @NonNull File mameFolder) {
    File altSound = new File(mameFolder, "altsound");
    File altColor = new File(mameFolder, "altcolor");
    return switch (kind) {
      case PINMAME -> containsFiles(new File(mameFolder, "roms")) ? mameFolder : null;
      case ALTSOUND -> hasSubfolders(altSound) ? altSound : null;
      case SERUM -> hasRomFile(altColor, UploaderAnalysis.CROMC_SUFFIX) ? altColor : null;
      case VNI -> hasRomFile(altColor, UploaderAnalysis.PAL_SUFFIX) ? altColor : null;
      default -> null;
    };
  }

  /** @return true if one of the ROM folders has a file with the given suffix */
  private static boolean hasRomFile(@NonNull File folder, @NonNull String suffix) {
    File[] romFolders = folder.listFiles(File::isDirectory);
    return romFolders != null && Arrays.stream(romFolders).anyMatch(romFolder -> {
      String[] names = romFolder.list();
      return names != null && Arrays.stream(names).anyMatch(name -> suffix.equalsIgnoreCase(FilenameUtils.getExtension(name)));
    });
  }

  @NonNull
  private FolderCheck checkPinMame(@NonNull Context c) {
    FolderCheck row = row(FolderKind.PINMAME, c.enabled("PinMAME"));
    File pinMamePath = c.folder("PinMAME", "PinMAMEPath");
    if (row.isPluginEnabled() && pinMamePath != null) {
      setFolder(row, pinMamePath, SetBy.INI);
      if (!new File(pinMamePath, "roms").isDirectory()) {
        // the VPinMAME folder is only recommended if it has the ROMs
        File mameFolder = c.mameFolder();
        if (mameFolder != null && new File(mameFolder, "roms").isDirectory()) {
          warn(row, Code.PINMAME_PATH_MISSING, pinMamePath.getAbsolutePath(), mameFolder.getAbsolutePath());
        }
        else {
          warn(row, Code.PINMAME_PATH_MISSING, pinMamePath.getAbsolutePath());
        }
      }
      return row;
    }

    // the plugin falls back to the VPinMAME folders, VPinMAME itself runs if the plugin is off
    File mameFolder = c.mameFolder();
    if (mameFolder != null) {
      setFolder(row, mameFolder, SetBy.VPINMAME);
    }
    if (!row.isPluginEnabled() && c.enabledByDefault()) {
      row.setStatus(Severity.INFO);
      row.setCode(Code.PINMAME_PLUGIN_OFF);
    }
    else if (mameFolder == null || !mameFolder.isDirectory()) {
      row.setStatus(Severity.INFO);
    }
    return row;
  }

  @NonNull
  private FolderCheck checkPluginFolder(@NonNull Context c, @NonNull FolderKind kind, @NonNull String pluginId, @NonNull String key) {
    FolderCheck row = row(kind, c.enabled(pluginId));
    if (!row.isPluginEnabled()) {
      row.setStatus(Severity.INFO);
      return row;
    }
    File folder = c.folder(pluginId, key);
    if (folder == null) {
      // only the folders next to the tables
      row.setStatus(Severity.INFO);
      return row;
    }
    setFolder(row, folder, SetBy.INI);
    if (!folder.isDirectory()) {
      warn(row, Code.PLUGIN_FOLDER_MISSING, kind.name(), folder.getAbsolutePath());
    }
    else if (kind == FolderKind.ALTSOUND && !VpxPluginFolders.isAltSoundFolderName(folder)) {
      warn(row, Code.ALTSOUND_FOLDER_NAME, folder.getAbsolutePath());
    }
    return row;
  }

  @NonNull
  private FolderCheck checkPup(@NonNull Context c) {
    FolderCheck row = checkPluginFolder(c, FolderKind.PUP, "PUP", "PUPFolder");
    if (!row.isPluginEnabled() || row.getCode() != null) {
      return row;
    }
    File pinupFolder = c.pinupFolder();
    if (pinupFolder == null) {
      return row;
    }
    if (row.getFolder() != null) {
      if (!isSameFolder(new File(row.getFolder()), pinupFolder)) {
        warn(row, Code.PUP_FOLDER_MISMATCH, row.getFolder(), pinupFolder.getAbsolutePath());
      }
    }
    else if (hasSubfolders(new File(pinupFolder, "PUPVideos"))) {
      warn(row, Code.PUP_FOLDER_UNSET, pinupFolder.getAbsolutePath());
    }
    return row;
  }

  @NonNull
  private FolderCheck checkDof(@NonNull Context c) {
    FolderCheck row = row(FolderKind.DOF, c.enabled("DOF"));
    if (!row.isPluginEnabled()) {
      row.setStatus(Severity.INFO);
      if (dofService.isVpxPluginNeeded(c.emulator, c.values)) {
        File source = dofService.getCopyableConfigFolder();
        File target = getDofTarget(c);
        if (source != null && target != null) {
          warn(row, Code.DOF_PLUGIN_OFF, source.getAbsolutePath(), target.getAbsolutePath());
        }
        else if (source != null) {
          warn(row, Code.DOF_PLUGIN_OFF, source.getAbsolutePath());
        }
      }
      return row;
    }
    File folder = c.folder("DOF", "DOFPath");
    if (folder != null) {
      setFolder(row, folder, SetBy.INI);
    }
    else if (c.ini != null) {
      // the plugin uses the preference folder, also if the ini is next to the executable or set with -Ini
      File prefFolder = vpxSettingsService.getPrefFolder(c.emulator);
      setFolder(row, prefFolder != null ? prefFolder : c.ini.getParentFile(), SetBy.PREF_PATH);
    }
    File checked = row.getFolder() != null ? new File(row.getFolder()) : null;
    if (checked == null || !new File(checked, "directoutputconfig").isDirectory()) {
      File source = dofService.getCopyableConfigFolder();
      File target = getDofTarget(c);
      if (checked != null && source != null && target != null) {
        warn(row, Code.DOF_PATH_MISSING, checked.getAbsolutePath(), source.getAbsolutePath(), target.getAbsolutePath());
      }
      else {
        warn(row, Code.DOF_PATH_MISSING, checked != null ? checked.getAbsolutePath() : "");
      }
    }
    return row;
  }

  /**
   * @return the config folder of the DOF plugin, null if the folder it has to be in does not exist
   */
  @Nullable
  private File getDofTarget(@NonNull Context c) {
    File folder = c.folder("DOF", "DOFPath");
    if (folder == null) {
      folder = vpxSettingsService.getPrefFolder(c.emulator);
    }
    return folder != null && folder.isDirectory() ? new File(folder, DOFService.VPX_CONFIG_FOLDER) : null;
  }

  @NonNull
  private FolderCheck checkTableFolders(@NonNull Context c) {
    FolderCheck row = row(FolderKind.TABLES, true);
    List<File> tableFolders = VpxPluginFolders.of(c.values, c.version, c.installationFolder).tableFolders();
    if (tableFolders.isEmpty()) {
      return row;
    }
    row.setFolder(tableFolders.stream().map(File::getAbsolutePath).collect(Collectors.joining("; ")));
    row.setExists(tableFolders.stream().allMatch(File::isDirectory));
    row.setSetBy(SetBy.INI);
    File gamesFolder = !StringUtils.isEmpty(c.emulator.getGamesDirectory()) ? c.emulator.getGamesFolder() : null;
    if (gamesFolder != null && tableFolders.stream().noneMatch(f -> isSameOrParent(f, gamesFolder))) {
      row.setStatus(Severity.INFO);
      row.setCode(Code.TABLE_FOLDERS_MISMATCH);
      row.setArgs(List.of(row.getFolder(), gamesFolder.getAbsolutePath()));
    }
    else if (!row.isExists()) {
      row.setStatus(Severity.INFO);
    }
    return row;
  }

  //------------------------------------------- C. displays -----------------------------------------------------------

  /** the renderer of the frontend of VPX, only active in its mini frontend */
  static final String RENDERER_FRONTEND = RendererPriority.FRONTEND;

  /**
   * The renderers VPX 10.9 asks for each display window ({@code Priority.<id>} in the section of the window) with the
   * recommended priority, highest first. VPX shows the first renderer (highest priority) that has content, ties are
   * decided by the order in which the renderers register (Nixie before B2S, see {@link DisplayCheck#hasB2SBeforeNixie()}).
   * ScoreView: PUP packs, they only take it if they have an active FullDMD or DMD screen. Then the DMD image of the
   * directb2s with the DMD placed on it, the plain DMD (Nixie) for tables without DMD image. Backglass and topper: PUP
   * before the directb2s. The static media of the frontend is always last.
   */
  static final Map<DisplayWindow, Map<String, Integer>> RECOMMENDED_PRIORITIES = new EnumMap<>(DisplayWindow.class);

  /** the highest renderer priority VPX accepts */
  private static final int MAX_PRIORITY = RendererPriority.MAX;

  /** the plugin of a renderer, enabled by default in VPX 10.9 */
  private static final Map<String, String> RENDERER_PLUGINS = Map.of("B2S", "B2S", "PUP", "PUP", "Nixie", "Nixie");

  static {
    Map<String, Integer> scoreView = new LinkedHashMap<>();
    scoreView.put("PUP", 30);
    scoreView.put("B2S", 20);
    scoreView.put("Nixie", 10);
    scoreView.put(RENDERER_FRONTEND, 0);
    RECOMMENDED_PRIORITIES.put(DisplayWindow.ScoreView, scoreView);

    Map<String, Integer> backglass = new LinkedHashMap<>();
    backglass.put("PUP", 30);
    backglass.put("B2S", 20);
    backglass.put("Nixie", 10);
    backglass.put(RENDERER_FRONTEND, 0);
    RECOMMENDED_PRIORITIES.put(DisplayWindow.Backglass, backglass);

    // B2S does not render on the topper
    Map<String, Integer> topper = new LinkedHashMap<>();
    topper.put("PUP", 20);
    topper.put("Nixie", 10);
    topper.put(RENDERER_FRONTEND, 0);
    RECOMMENDED_PRIORITIES.put(DisplayWindow.Topper, topper);
  }

  private void checkDisplays(@NonNull Context c, @NonNull VpxSettingsCheck check) {
    List<MonitorInfo> monitors = systemService.getMonitorInfos();
    check.setMonitors(VPinScreenService.getVpxWindowMonitors(c.version, c.values, monitors));
    FrontendPlayerDisplay playfield = VPinScreenService.toVpxPlayfieldDisplay(c.version, c.values.getOrDefault("player", Map.of()), monitors);
    check.setPlayfieldMonitorId(playfield != null ? playfield.getMonitor() : -1);
    for (DisplayWindow window : DisplayWindow.values()) {
      DisplayCheck display = checkDisplay(c.values, c.version, window);
      String prefix = window.name().toLowerCase(Locale.ROOT);
      MonitorInfo monitor = VPinScreenService.findVpxDisplay(c.values.getOrDefault(prefix, Map.of()).get(prefix + "display"), monitors);
      display.setMonitorId(monitor != null ? monitor.getId() : -1);
      check.getDisplays().add(display);
    }
  }

  /**
   * The B2S Pro plugin registers its renderer with the id of the B2S plugin, B2SLegacy has an own one for each window.
   *
   * @param values the values of the VPinballX.ini, for a table with the ones of its ini
   * @param id     the renderer, "B2S" for the backglass plugin that is used
   * @return the key in the section of the window
   */
  @NonNull
  public static String getPriorityKey(@NonNull Map<String, Map<String, String>> values, @Nullable String version, @NonNull DisplayWindow window, @NonNull String id) {
    if ("B2S".equals(id) && B2SPluginSettings.isLegacy(B2SPluginSettings.getSection(p -> VpxPluginFolders.isPluginEnabled(values, p, version)))) {
      return window == DisplayWindow.ScoreView ? "Priority.B2SLegacyDMD" : "Priority.B2SLegacy";
    }
    return "Priority." + id;
  }

  /**
   * @see #getPriorityKey(Map, String, DisplayWindow, String)
   */
  @NonNull
  public static List<String> getPriorityKeys(@NonNull Map<String, Map<String, String>> values, @Nullable String version, @NonNull DisplayWindow window, @NonNull List<String> ids) {
    return ids.stream().map(id -> getPriorityKey(values, version, window, id)).toList();
  }

  @NonNull
  public static DisplayCheck checkDisplay(@NonNull Map<String, Map<String, String>> values, @Nullable String version, @NonNull DisplayWindow window) {
    Map<String, String> section = values.getOrDefault(window.name().toLowerCase(Locale.ROOT), Map.of());
    DisplayCheck display = new DisplayCheck();
    display.setWindow(window);
    display.setOutputMode(intValue(section.get(window.getOutputKey().toLowerCase(Locale.ROOT)), 0));
    display.setFullScreenMode(intValue(section.get(window.getFullScreenKey().toLowerCase(Locale.ROOT)), 0));

    for (Map.Entry<String, Integer> recommended : RECOMMENDED_PRIORITIES.get(window).entrySet()) {
      String id = recommended.getKey();
      String plugin = RENDERER_PLUGINS.get(id);
      // "B2S" is the backglass plugin that is used, see getPriorityKey()
      boolean enabled = plugin == null || ("B2S".equals(id)
          ? VpxPluginFolders.isBackglassPluginEnabled(values, version) : VpxPluginFolders.isPluginEnabled(values, plugin, version));
      String raw = section.get(getPriorityKey(values, version, window, id).toLowerCase(Locale.ROOT));
      Integer priority = raw != null ? intValue(raw, 0) : null;
      display.getRenderers().add(new RendererPriority(id, enabled, priority, recommended.getValue()));
    }

    if (!display.isEnabled()) {
      display.setStatus(Severity.INFO);
      return display;
    }

    List<String> tied = display.findTiedRenderers();
    if (!tied.isEmpty()) {
      display.getFindings().add(new VpxSettingsCheck.Finding(Code.RENDERER_PRIORITY_TIE, List.of(window.name(), String.join(", ", tied))));
    }

    if (window == DisplayWindow.ScoreView && display.getOutputMode() == 1 && display.getFullScreenMode() != 0) {
      display.getFindings().add(new VpxSettingsCheck.Finding(Code.SCOREVIEW_FULLSCREEN, List.of()));
    }

    display.setStatus(display.getFindings().stream().map(VpxSettingsCheck.Finding::getSeverity)
        .max(Comparator.naturalOrder()).orElse(Severity.OK));
    return display;
  }

  /**
   * Enables or disables a display window for all tables. VPX writes the ini when it exits, so it must not run. The size
   * and position are kept, unless the window would cover the playfield, see {@link VPinScreenService#toVpxOutputValues}.
   *
   * @param outputMode 0 = disabled, 1 = floating window, 2 = embedded in the playfield
   * @throws IllegalStateException if VPX is running or has not created its own ini yet
   */
  public void setWindowOutput(@NonNull GameEmulator emulator, @NonNull DisplayWindow window, int outputMode) throws Exception {
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      throw new IllegalStateException("The display windows need VPX 10.9 or newer.");
    }
    if (outputMode < 0 || outputMode > 2) {
      throw new IllegalArgumentException("Invalid output mode " + outputMode + " for the " + window + " window.");
    }
    vpxSettingsService.checkIniCreated(emulator);
    vpxSettingsService.setIniValues(emulator, window.name(), VPinScreenService.toVpxOutputValues(emulator.getEmulatorVersion(),
        vpxSettingsService.getIniValues(emulator), window, outputMode, systemService.getMonitorInfos()));
  }

  /**
   * Changes the screen and the display mode of a floating display window for all tables, see
   * {@link VPinScreenService#toVpxPlacementValues}. VPX writes the ini when it exits, so it must not run.
   *
   * @param monitorId      one of {@link VpxSettingsCheck#getMonitors()}
   * @param fullScreenMode 0 = windowed, 1 = borderless fullscreen. The exclusive fullscreen mode (2) is not supported by all
   *                       builds of VPX and needs a video mode, so it can only be kept if it has been selected in VPX.
   * @throws IllegalStateException if VPX is running or has not created its own ini yet
   */
  public void setWindowPlacement(@NonNull GameEmulator emulator, @NonNull DisplayWindow window, int monitorId, int fullScreenMode) throws Exception {
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      throw new IllegalStateException("The display windows need VPX 10.9 or newer.");
    }
    vpxSettingsService.checkIniCreated(emulator);
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    int current = checkDisplay(values, emulator.getEmulatorVersion(), window).getFullScreenMode();
    if (fullScreenMode < 0 || (fullScreenMode > 1 && fullScreenMode != current)) {
      throw new IllegalArgumentException("Invalid display mode " + fullScreenMode + " for the " + window + " window.");
    }
    vpxSettingsService.setIniValues(emulator, window.name(), VPinScreenService.toVpxPlacementValues(emulator.getEmulatorVersion(),
        values, window, monitorId, fullScreenMode, systemService.getMonitorInfos()));
  }

  /**
   * Writes the recommended renderer priorities into the VPinballX.ini of the emulator, for the display windows whose
   * priorities tie (see {@link Code#RENDERER_PRIORITY_TIE}). VPX writes the ini when it exits, so it must not run.
   *
   * @return the windows that have been changed
   */
  @NonNull
  public List<DisplayWindow> applyRecommendedPriorities(@NonNull GameEmulator emulator) throws Exception {
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      throw new IllegalStateException("The renderer priorities need VPX 10.9 or newer.");
    }
    File ini = vpxSettingsService.findIniFile(emulator);
    if (ini == null || !ini.isFile()) {
      throw new IllegalStateException("No VPinballX.ini found for \"" + emulator.getName() + "\".");
    }
    vpxSettingsService.checkIniCreated(emulator);
    Map<String, Map<String, String>> values = VpxIni.readValues(ini);
    List<DisplayWindow> changed = new ArrayList<>();
    for (DisplayWindow window : DisplayWindow.values()) {
      DisplayCheck display = checkDisplay(values, emulator.getEmulatorVersion(), window);
      if (!display.hasPriorityTie()) {
        continue;
      }
      checkVpxNotRunning();
      Map<String, String> priorities = new LinkedHashMap<>();
      RECOMMENDED_PRIORITIES.get(window).forEach((id, priority) -> priorities.put(getPriorityKey(values, emulator.getEmulatorVersion(), window, id), String.valueOf(priority)));
      if (VpxIni.setValues(ini, window.name(), priorities)) {
        changed.add(window);
      }
    }
    LOG.info("Applied the recommended renderer priorities to {} of {}", changed, ini.getAbsolutePath());
    return changed;
  }

  /**
   * Writes the given renderer priorities into the VPinballX.ini of the emulator, all others are left as they are.
   * Nothing is written if one of them is invalid. VPX writes the ini when it exits, so it must not run.
   *
   * @param priorities the priorities by renderer id for each display window to change
   */
  public void savePriorities(@NonNull GameEmulator emulator, @NonNull Map<DisplayWindow, Map<String, Integer>> priorities) throws Exception {
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      throw new IllegalStateException("The renderer priorities need VPX 10.9 or newer.");
    }
    File ini = vpxSettingsService.findIniFile(emulator);
    if (ini == null || !ini.isFile()) {
      throw new IllegalStateException("No VPinballX.ini found for \"" + emulator.getName() + "\".");
    }
    vpxSettingsService.checkIniCreated(emulator);
    Map<String, Map<String, String>> iniValues = VpxIni.readValues(ini);
    Map<DisplayWindow, Map<String, String>> values = new EnumMap<>(DisplayWindow.class);
    priorities.forEach((window, renderers) -> renderers.forEach((id, priority) -> {
      if (!RECOMMENDED_PRIORITIES.get(window).containsKey(id)) {
        throw new IllegalArgumentException("Unknown renderer \"" + id + "\" for the " + window + " window.");
      }
      if (priority == null || priority < RendererPriority.MIN || priority > RendererPriority.MAX) {
        throw new IllegalArgumentException("Invalid priority " + priority + " of " + id + ", it must be between "
            + RendererPriority.MIN + " and " + RendererPriority.MAX + ".");
      }
      values.computeIfAbsent(window, w -> new LinkedHashMap<>()).put(getPriorityKey(iniValues, emulator.getEmulatorVersion(), window, id), String.valueOf(priority));
    }));
    checkVpxNotRunning();
    for (Map.Entry<DisplayWindow, Map<String, String>> entry : values.entrySet()) {
      VpxIni.setValues(ini, entry.getKey().name(), entry.getValue());
    }
    LOG.info("Set the renderer priorities {} in {}", values, ini.getAbsolutePath());
  }

  @NonNull
  public DisplayCheck checkScoreView(@NonNull GameEmulator emulator) {
    return checkScoreView(vpxSettingsService.getCachedIniValues(emulator), emulator, null);
  }

  /**
   * @param values the values of the VPinballX.ini
   * @param game   the table whose ini can override the output and the priorities, null for the settings of all tables
   */
  @NonNull
  public static DisplayCheck checkScoreView(@NonNull Map<String, Map<String, String>> values, @NonNull GameEmulator emulator, @Nullable Game game) {
    return checkDisplay(VpxSettingsService.mergeTableIniValues(values, game), emulator.getEmulatorVersion(), DisplayWindow.ScoreView);
  }

  private void checkVpxNotRunning() {
    if (vpxSettingsService.isVpxRunning()) {
      throw new IllegalStateException("VPX is running and overwrites the VPinballX.ini when it exits. Close it first.");
    }
  }

  /**
   * Gives B2S a higher priority than Nixie on the ScoreView, so the DMD images of the backglasses are shown there. PUP
   * stays the first renderer if it is. VPX writes the ini when it exits, so it must not run.
   *
   * @return false if B2S is drawn before Nixie already
   */
  public boolean prioritizeB2SOnScoreView(@NonNull GameEmulator emulator) throws Exception {
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      throw new IllegalStateException("The renderer priorities need VPX 10.9 or newer.");
    }
    File ini = vpxSettingsService.findIniFile(emulator);
    if (ini == null || !ini.isFile()) {
      throw new IllegalStateException("No VPinballX.ini found for \"" + emulator.getName() + "\".");
    }
    Map<String, Map<String, String>> values = VpxIni.readValues(ini);
    DisplayCheck display = checkDisplay(values, emulator.getEmulatorVersion(), DisplayWindow.ScoreView);
    if (display.hasB2SBeforeNixie()) {
      return false;
    }
    checkVpxNotRunning();
    Map<String, Integer> ranked = display.hasPriorityTie() ? RECOMMENDED_PRIORITIES.get(DisplayWindow.ScoreView) : rankScoreView(display, "B2S", true);
    Map<String, String> priorities = new LinkedHashMap<>();
    ranked.forEach((id, priority) ->
        priorities.put(getPriorityKey(values, emulator.getEmulatorVersion(), DisplayWindow.ScoreView, id), String.valueOf(priority)));
    VpxIni.setValues(ini, DisplayWindow.ScoreView.name(), priorities);
    LOG.info("Set the ScoreView priorities {} in {}", priorities, ini.getAbsolutePath());
    return true;
  }

  /**
   * The priorities of B2S, Nixie and PUP that let the given one draw the ScoreView. The order of the other ones is kept,
   * and the values if possible.
   *
   * @param keepPup true to leave PUP the first renderer if no other one has a higher priority: it only has content for
   *                tables with a PUP pack, so the given renderer is the first one for all other tables
   */
  @NonNull
  static Map<String, Integer> rankScoreView(@NonNull DisplayCheck display, @NonNull String renderer, boolean keepPup) {
    Map<String, Integer> current = new HashMap<>();
    display.getRenderers().stream().filter(r -> !RENDERER_FRONTEND.equals(r.getId())).forEach(r -> current.put(r.getId(), r.getEffectivePriority()));
    // removed from the window by a negative priority
    if (!"PUP".equals(renderer) && current.getOrDefault("PUP", 0) < 0) {
      current.remove("PUP");
    }
    current.replaceAll((id, priority) -> Math.max(priority, 0));

    List<String> order = new ArrayList<>(RECOMMENDED_PRIORITIES.get(DisplayWindow.ScoreView).keySet());
    order.retainAll(current.keySet());
    order.sort(Comparator.comparing((String id) -> current.get(id)).reversed());
    boolean pupFirst = keepPup && order.getFirst().equals("PUP");
    order.remove(renderer);
    order.add(pupFirst && !"PUP".equals(renderer) ? 1 : 0, renderer);

    Map<String, Integer> result = new LinkedHashMap<>();
    int previous = -1;
    for (String id : order.reversed()) {
      previous = Math.max(current.get(id), previous + 1);
      result.put(id, previous);
    }
    if (previous > MAX_PRIORITY) {
      int priority = 0;
      for (String id : order.reversed()) {
        priority += 10;
        result.put(id, priority);
      }
    }
    return result;
  }

  /**
   * Writes the recommended folder of a finding into the VPinballX.ini of the emulator: the PinUP folder as PUPFolder,
   * the VPinMAME folder as PinMAMEPath. The keys of VPX 10.8 are converted, invalid sound devices are reset and the DOF plugin is
   * enabled with a copy of the existing config. VPX writes the ini when it exits, so it must not run.
   *
   * @return false if the emulator does not have the finding (anymore)
   * @throws IllegalStateException if there is no automatic fix or no ini yet
   */
  public boolean fix(@NonNull GameEmulator emulator, @NonNull Code code) throws Exception {
    checkVpxNotRunning();
    if (code == Code.INPUT_SETTINGS_LEGACY || code == Code.SOUND_DEVICE_INVALID) {
      return fixLegacySettings(emulator, code);
    }
    if (code == Code.INPUT_SETTINGS_IGNORED) {
      VpxInputSettings.Difference inputSettings = findIgnoredInputSettings(emulator);
      if (inputSettings == null) {
        return false;
      }
      File ini = vpxSettingsService.findIniFile(emulator);
      for (Map.Entry<String, Map<String, String>> section : inputSettings.values().entrySet()) {
        VpxIni.setValues(ini, section.getKey(), section.getValue());
      }
      LOG.info("Copied {} input setting(s) from {} to {}: {}", inputSettings.count(), inputSettings.source().getAbsolutePath(), ini.getAbsolutePath(), inputSettings.values());
      return true;
    }
    FolderCheck folder = check(emulator).getFolders().stream().filter(f -> f.getCode() == code).findFirst().orElse(null);
    if (folder == null) {
      return false;
    }
    List<String> args = folder.getArgs();
    if (folder.getKind() == FolderKind.DOF && VpxSettingsCheck.getFixDescription(code, args) != null) {
      vpxSettingsService.checkIniCreated(emulator);
      dofService.copyConfig(new File(args.getLast()));
      if (code == Code.DOF_PLUGIN_OFF) {
        vpxSettingsService.setIniValue(emulator, "Plugin.DOF", "Enable", "1");
      }
      return true;
    }
    String key = switch (code) {
      case PUP_FOLDER_UNSET, PUP_FOLDER_MISMATCH -> "PUPFolder";
      case PINMAME_PATH_MISSING -> args.size() > 1 ? "PinMAMEPath" : null;
      default -> null;
    };
    if (key == null) {
      throw new IllegalStateException("There is no automatic fix for this issue.");
    }
    File ini = vpxSettingsService.findIniFile(emulator);
    if (ini == null || !ini.isFile()) {
      throw new IllegalStateException("No VPinballX.ini found for \"" + emulator.getName() + "\". Start VPX once to create it.");
    }
    vpxSettingsService.checkIniCreated(emulator);
    String section = folder.getKind() == FolderKind.PUP ? "Plugin.PUP" : "Plugin.PinMAME";
    Map<String, String> values = Map.of(key, vpxSettingsService.toFolderValue(emulator, ini, section, key, new File(args.getLast())));
    VpxIni.setValues(ini, section, values);
    LOG.info("Fixed {}: set [{}] {} in {}", code, section, values, ini.getAbsolutePath());
    return true;
  }

  private boolean fixLegacySettings(@NonNull GameEmulator emulator, @NonNull Code code) throws Exception {
    vpxSettingsService.checkIniCreated(emulator);
    File ini = vpxSettingsService.findIniFile(emulator);
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    Map<String, Map<String, String>> changes = Map.of();
    if (code == Code.INPUT_SETTINGS_LEGACY) {
      LegacyInput legacy = findLegacyInput(emulator, values);
      if (legacy != null && legacy.conversion() != null) {
        changes = legacy.conversion().values();
      }
    }
    else {
      Map<String, String> soundDevices = getInvalidSoundDevices(values);
      if (!soundDevices.isEmpty()) {
        soundDevices.replaceAll((key, value) -> "");
        changes = Map.of("Player", soundDevices);
      }
    }
    if (ini == null || changes.isEmpty()) {
      return false;
    }
    for (Map.Entry<String, Map<String, String>> section : changes.entrySet()) {
      VpxIni.setValues(ini, section.getKey(), section.getValue());
    }
    LOG.info("Fixed {} in {}: {}", code, ini.getAbsolutePath(), changes);
    return true;
  }

  /**
   * Sets the fallback folder of a plugin in the VPinballX.ini of the emulator. VPX writes the ini when it exits, so it
   * must not run. The plugins expect different levels of the folder tree: if the subfolder or parent folder next to the
   * expected one has been selected (e.g. "pupvideos" instead of the folder that holds it), it is corrected.
   *
   * @return the folder that has been set
   */
  @NonNull
  public File setPluginFolder(@NonNull GameEmulator emulator, @NonNull FolderKind kind, @Nullable String path) throws Exception {
    File selected = StringUtils.isBlank(path) ? null : new File(path.strip());
    if (selected == null || !selected.isAbsolute() || !selected.isDirectory()) {
      throw new IllegalArgumentException("The folder \"" + path + "\" does not exist.");
    }
    String section;
    String key;
    File folder = selected;
    switch (kind) {
      case PINMAME -> {
        section = "Plugin.PinMAME";
        key = "PinMAMEPath";
        folder = parentOf(selected, "roms");
      }
      case ALTSOUND -> {
        section = "Plugin.AltSound";
        key = "Folder";
        if (!VpxPluginFolders.isAltSoundFolderName(selected)) {
          folder = new File(selected, "altsound");
          if (!folder.isDirectory()) {
            throw new IllegalArgumentException("The folder must be named \"altsound\", the plugin finds no ALT sound otherwise.");
          }
        }
      }
      case SERUM -> {
        section = "Plugin.Serum";
        key = "SerumPath";
      }
      case VNI -> {
        section = "Plugin.VNI";
        key = "VniPath";
      }
      case PUP -> {
        section = "Plugin.PUP";
        key = "PUPFolder";
        folder = parentOf(selected, "pupvideos");
      }
      case DOF -> {
        section = "Plugin.DOF";
        key = "DOFPath";
        folder = parentOf(selected, "directoutputconfig");
      }
      default -> throw new IllegalArgumentException("The folder of " + kind + " can not be set.");
    }
    File ini = vpxSettingsService.findIniFile(emulator);
    if (ini == null || !ini.isFile()) {
      throw new IllegalStateException("No VPinballX.ini found for \"" + emulator.getName() + "\". Start VPX once to create it.");
    }
    vpxSettingsService.checkIniCreated(emulator);
    checkVpxNotRunning();
    String value = vpxSettingsService.toFolderValue(emulator, ini, section, key, folder);
    VpxIni.setValues(ini, section, Map.of(key, value));
    LOG.info("Set [{}] {} = {} in {}", section, key, value, ini.getAbsolutePath());
    return folder;
  }

  /** the plugin adds the given subfolder itself */
  @NonNull
  private static File parentOf(@NonNull File folder, @NonNull String subfolder) {
    boolean isSubfolder = subfolder.equalsIgnoreCase(folder.getName()) && !new File(folder, subfolder).isDirectory();
    return isSubfolder && folder.getParentFile() != null ? folder.getParentFile() : folder;
  }

  private static int intValue(@Nullable String raw, int defaultValue) {
    if (raw == null) {
      return defaultValue;
    }
    try {
      return Integer.parseInt(raw.strip());
    }
    catch (NumberFormatException e) {
      try {
        return (int) Math.round(Double.parseDouble(raw.strip()));
      }
      catch (NumberFormatException e2) {
        return defaultValue;
      }
    }
  }

  //------------------------------------------- D. tables -------------------------------------------------------------

  private enum TableIssue {
    ALTSOUND(Code.SHARED_ALTSOUND_UNUSED), ALTCOLOR(Code.SHARED_ALTCOLOR_UNUSED), PUP(Code.SHARED_PUP_UNUSED);

    final Code code;

    TableIssue(Code code) {
      this.code = code;
    }
  }

  private record TableResult(@NonNull Game game, boolean perTable, @NonNull List<TableIssue> issues) {
  }

  private void checkTables(@NonNull Context c, @NonNull List<Game> games, @NonNull VpxSettingsCheck check) {
    boolean pinMame = c.enabled("PinMAME");
    boolean altSound = pinMame && c.enabled("AltSound") && c.folder("AltSound", "Folder") == null;
    boolean serum = pinMame && c.enabled("Serum") && c.folder("Serum", "SerumPath") == null;
    boolean vni = pinMame && c.enabled("VNI") && c.folder("VNI", "VniPath") == null;
    File mameFolder = c.mameFolder();
    File sharedAltSound = mameFolder != null && altSound ? existingDir(new File(mameFolder, "altsound")) : null;
    File sharedAltColor = mameFolder != null && (serum || vni) ? existingDir(new File(mameFolder, "altcolor")) : null;

    File pinupVideos = null;
    File pupFolderVideos = null;
    if (c.enabled("PUP")) {
      File pinupFolder = c.pinupFolder();
      pinupVideos = pinupFolder != null ? existingDir(new File(pinupFolder, "PUPVideos")) : null;
      File pupFolder = c.folder("PUP", "PUPFolder");
      pupFolderVideos = pupFolder != null ? new File(pupFolder, "pupvideos") : null;
    }
    File gamesFolder = c.emulator.getGamesFolder();
    File finalPinupVideos = pinupVideos;
    File finalPupFolderVideos = pupFolderVideos;

    List<TableResult> results = games.parallelStream()
        .filter(g -> g.getGameFolder() != null)
        .map(g -> checkTable(g, gamesFolder, sharedAltSound, sharedAltColor, serum, vni, finalPinupVideos, finalPupFolderVideos))
        .toList();

    VpxSettingsCheck.Tables tables = new VpxSettingsCheck.Tables();
    tables.setPerTable((int) results.stream().filter(TableResult::perTable).count());
    tables.setShared(results.size() - tables.getPerTable());
    Map<TableIssue, VpxSettingsCheck.TableFinding> findings = new EnumMap<>(TableIssue.class);
    results.stream()
        .sorted(Comparator.comparing(r -> StringUtils.defaultString(r.game().getGameDisplayName()), String.CASE_INSENSITIVE_ORDER))
        .forEach(r -> {
          for (TableIssue issue : r.issues()) {
            VpxSettingsCheck.TableFinding finding = findings.computeIfAbsent(issue, i -> {
              VpxSettingsCheck.TableFinding f = new VpxSettingsCheck.TableFinding();
              f.setCode(i.code);
              return f;
            });
            finding.getGameIds().add(r.game().getId());
            finding.getGameNames().add(r.game().getGameDisplayName());
          }
        });
    tables.getFindings().addAll(findings.values());
    check.setTables(tables);
  }

  @NonNull
  private TableResult checkTable(@NonNull Game game, @Nullable File gamesFolder, @Nullable File sharedAltSound, @Nullable File sharedAltColor,
                                 boolean serum, boolean vni, @Nullable File pinupVideos, @Nullable File pupFolderVideos) {
    File tableFolder = game.getGameFolder();
    boolean perTable = FolderLookupService.isPerTableFolder(tableFolder, gamesFolder);
    List<TableIssue> issues = new ArrayList<>();
    String rom = !StringUtils.isEmpty(game.getRom()) ? game.getRom() : game.getScannedRom();

    if (!StringUtils.isEmpty(rom)) {
      // the ALT sound and ALT color folders are named after the alias
      String folderName = !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : rom;
      if (sharedAltSound != null
          && !new File(tableFolder, "altsound/" + folderName).isDirectory()
          && !new File(tableFolder, FolderLookupService.PINMAME_FOLDER + "/altsound/" + folderName).isDirectory()
          && containsFiles(new File(sharedAltSound, folderName))) {
        issues.add(TableIssue.ALTSOUND);
      }

      if (sharedAltColor != null) {
        // the plugins look for the alias, the files may still be in the folder of the ROM
        File sharedFolder = new File(sharedAltColor, folderName);
        File[] shared = (containsFiles(sharedFolder) ? sharedFolder : new File(sharedAltColor, rom)).listFiles(File::isFile);
        boolean found = java.util.stream.Stream.of("serum/", "serum/pinmame/", "vni/", "vni/pinmame/", FolderLookupService.PINMAME_FOLDER + "/altcolor/")
            .anyMatch(path -> containsFiles(new File(tableFolder, path + folderName)));
        if (shared != null && !found && Arrays.stream(shared).anyMatch(f -> isSerumFile(f) ? serum : vni)) {
          issues.add(TableIssue.ALTCOLOR);
        }
      }
    }

    if (pinupVideos != null) {
      List<String> names = new ArrayList<>();
      for (String name : new String[]{game.getPupPackName(), game.getScannedPupPackName(), game.getRomAlias(), rom}) {
        if (!StringUtils.isEmpty(name) && !names.contains(name)) {
          names.add(name);
        }
      }
      boolean inPinup = names.stream().anyMatch(n -> new File(pinupVideos, n).isDirectory());
      boolean found = names.stream().anyMatch(n -> new File(tableFolder, "pupvideos/" + n).isDirectory()
          || (pupFolderVideos != null && new File(pupFolderVideos, n).isDirectory()));
      if (inPinup && !found) {
        issues.add(TableIssue.PUP);
      }
    }
    return new TableResult(game, perTable, issues);
  }

  //------------------------------------------- helpers ---------------------------------------------------------------

  @NonNull
  private static FolderCheck row(@NonNull FolderKind kind, boolean enabled) {
    FolderCheck row = new FolderCheck();
    row.setKind(kind);
    row.setPluginEnabled(enabled);
    return row;
  }

  private static void setFolder(@NonNull FolderCheck row, @NonNull File folder, @NonNull SetBy setBy) {
    row.setFolder(folder.getAbsolutePath());
    row.setExists(folder.isDirectory());
    row.setSetBy(setBy);
  }

  private static void warn(@NonNull FolderCheck row, @NonNull Code code, String... args) {
    row.setStatus(Severity.WARN);
    row.setCode(code);
    row.setArgs(Arrays.stream(args).map(Objects::toString).toList());
  }

  private static boolean isSerumFile(@NonNull File file) {
    String suffix = FilenameUtils.getExtension(file.getName());
    return UploaderAnalysis.SERUM_SUFFIX.equalsIgnoreCase(suffix) || UploaderAnalysis.CROMC_SUFFIX.equalsIgnoreCase(suffix);
  }

  @Nullable
  private static File existingDir(@NonNull File folder) {
    return folder.isDirectory() ? folder : null;
  }

  private static boolean containsFiles(@NonNull File folder) {
    String[] names = folder.list();
    return names != null && names.length > 0;
  }

  private static boolean hasSubfolders(@NonNull File folder) {
    File[] dirs = folder.listFiles(File::isDirectory);
    return dirs != null && dirs.length > 0;
  }

  static boolean isSameFolder(@NonNull File a, @NonNull File b) {
    return normalize(a).equalsIgnoreCase(normalize(b));
  }

  /**
   * @return true if the given folder is the parent folder itself or one of its subfolders
   */
  static boolean isSameOrParent(@NonNull File parent, @NonNull File folder) {
    String p = normalize(parent);
    String f = normalize(folder);
    return f.equalsIgnoreCase(p) || f.toLowerCase().startsWith(p.toLowerCase() + "/");
  }

  @NonNull
  private static String normalize(@NonNull File file) {
    String path = FilenameUtils.normalizeNoEndSeparator(file.getAbsolutePath(), true);
    return path != null ? path : file.getAbsolutePath().replace('\\', '/');
  }
}
