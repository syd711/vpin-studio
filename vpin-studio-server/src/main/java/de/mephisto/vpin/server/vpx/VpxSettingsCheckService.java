package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Code;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayWindow;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.RendererPriority;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderKind;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.SetBy;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Severity;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Check of the settings of a VPX emulator (#1135): which VPinballX.ini VPX reads, where VPX 10.9 looks for each kind
 * of file (see {@link VpxPluginFolders}), which renderer fills its display windows, and where this differs from what
 * the Studio or the frontend expects. The check writes nothing, only
 * {@link #applyRecommendedPriorities(GameEmulator)} and {@link #fix(GameEmulator, Code)} change the ini on request.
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
        checkDisplays(context, check);
      }
      if (games != null) {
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

    List<File> ignored = vpxSettingsService.getIgnoredIniFiles(emulator);
    for (File f : ignored) {
      info.getIgnoredInis().add(new VpxSettingsCheck.IgnoredIni(f.getAbsolutePath(), f.lastModified()));
    }
    if (!ignored.isEmpty()) {
      check.getFindings().add(new VpxSettingsCheck.Finding(Code.INI_IGNORED, List.of(String.valueOf(ignored.size()))));
    }
    return location != null ? location.file() : null;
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
      return row;
    }
    File folder = c.folder("DOF", "DOFPath");
    if (folder != null) {
      setFolder(row, folder, SetBy.INI);
    }
    else if (c.ini != null) {
      setFolder(row, c.ini.getParentFile(), SetBy.PREF_PATH);
    }
    File checked = row.getFolder() != null ? new File(row.getFolder()) : null;
    if (checked == null || !new File(checked, "directoutputconfig").isDirectory()) {
      warn(row, Code.DOF_PATH_MISSING, checked != null ? checked.getAbsolutePath() : "");
    }
    return row;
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
  static final String RENDERER_FRONTEND = "VPX.Frontend";

  /**
   * The renderers VPX 10.9 asks for each display window ({@code Priority.<id>} in the section of the window) with the
   * recommended priority, highest first. VPX shows the first renderer (highest priority) that has content, ties are
   * decided by the order in which the renderers register (Nixie before B2S, see {@link DisplayCheck#hasB2SBeforeNixie()}).
   * ScoreView: the DMD image of the directb2s with the DMD placed on it, the plain DMD (Nixie) for tables without DMD
   * image. Backglass and topper: PUP before the directb2s. The static media of the frontend is always last.
   */
  static final Map<DisplayWindow, Map<String, Integer>> RECOMMENDED_PRIORITIES = new EnumMap<>(DisplayWindow.class);

  /** the highest renderer priority VPX accepts */
  private static final int MAX_PRIORITY = 100;

  /** the plugin of a renderer, enabled by default in VPX 10.9 */
  private static final Map<String, String> RENDERER_PLUGINS = Map.of("B2S", "B2S", "PUP", "PUP", "Nixie", "Nixie");

  static {
    Map<String, Integer> scoreView = new LinkedHashMap<>();
    scoreView.put("B2S", 30);
    scoreView.put("Nixie", 20);
    scoreView.put("PUP", 10);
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
    for (DisplayWindow window : DisplayWindow.values()) {
      check.getDisplays().add(checkDisplay(c.values, c.version, window));
    }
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
      boolean enabled = plugin == null || VpxPluginFolders.isPluginEnabled(values, plugin, version);
      String raw = section.get(("Priority." + id).toLowerCase(Locale.ROOT));
      Integer priority = raw != null ? intValue(raw, 0) : null;
      display.getRenderers().add(new RendererPriority(id, enabled, priority, recommended.getValue()));
    }

    if (!display.isEnabled()) {
      display.setStatus(Severity.INFO);
      return display;
    }

    // renderers with a negative priority are removed by VPX, the frontend only competes in the mini frontend
    Map<Integer, List<String>> byPriority = new TreeMap<>();
    for (RendererPriority renderer : display.getRenderers()) {
      if (renderer.isPluginEnabled() && !RENDERER_FRONTEND.equals(renderer.getId()) && renderer.getEffectivePriority() >= 0) {
        byPriority.computeIfAbsent(renderer.getEffectivePriority(), p -> new ArrayList<>()).add(renderer.getId());
      }
    }
    List<String> tied = byPriority.values().stream().filter(ids -> ids.size() > 1).flatMap(List::stream).toList();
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
    Map<String, Map<String, String>> values = VpxIni.readValues(ini);
    List<DisplayWindow> changed = new ArrayList<>();
    for (DisplayWindow window : DisplayWindow.values()) {
      DisplayCheck display = checkDisplay(values, emulator.getEmulatorVersion(), window);
      if (!display.hasPriorityTie()) {
        continue;
      }
      checkVpxNotRunning();
      Map<String, String> priorities = new LinkedHashMap<>();
      RECOMMENDED_PRIORITIES.get(window).forEach((id, priority) -> priorities.put("Priority." + id, String.valueOf(priority)));
      if (VpxIni.setValues(ini, window.name(), priorities)) {
        changed.add(window);
      }
    }
    LOG.info("Applied the recommended renderer priorities to {} of {}", changed, ini.getAbsolutePath());
    return changed;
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
   * Gives B2S the highest priority on the ScoreView, so the DMD images of the backglasses are shown there. The order of
   * the other renderers is kept if they have one. VPX writes the ini when it exits, so it must not run.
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
    DisplayCheck display = checkDisplay(VpxIni.readValues(ini), emulator.getEmulatorVersion(), DisplayWindow.ScoreView);
    if (display.hasB2SBeforeNixie()) {
      return false;
    }
    checkVpxNotRunning();
    int highest = display.getRenderers().stream().filter(r -> !"B2S".equals(r.getId()))
        .mapToInt(RendererPriority::getEffectivePriority).max().orElse(0);
    Map<String, String> priorities = new LinkedHashMap<>();
    if (display.hasPriorityTie() || highest >= MAX_PRIORITY) {
      RECOMMENDED_PRIORITIES.get(DisplayWindow.ScoreView).forEach((id, priority) -> priorities.put("Priority." + id, String.valueOf(priority)));
    }
    else {
      priorities.put("Priority.B2S", String.valueOf(Math.max(highest, 0) + 1));
    }
    VpxIni.setValues(ini, DisplayWindow.ScoreView.name(), priorities);
    LOG.info("Set the ScoreView priorities {} in {}", priorities, ini.getAbsolutePath());
    return true;
  }

  /**
   * Writes the recommended folder of a finding into the VPinballX.ini of the emulator: the PinUP folder as PUPFolder,
   * the VPinMAME folder as PinMAMEPath. VPX writes the ini when it exits, so it must not run.
   *
   * @return false if the emulator does not have the finding (anymore)
   * @throws IllegalStateException if there is no automatic fix or no ini yet
   */
  public boolean fix(@NonNull GameEmulator emulator, @NonNull Code code) throws Exception {
    FolderCheck folder = check(emulator).getFolders().stream().filter(f -> f.getCode() == code).findFirst().orElse(null);
    if (folder == null) {
      return false;
    }
    List<String> args = folder.getArgs();
    Map<String, String> values = switch (code) {
      case PUP_FOLDER_UNSET, PUP_FOLDER_MISMATCH -> Map.of("PUPFolder", args.getLast());
      case PINMAME_PATH_MISSING -> args.size() > 1 ? Map.of("PinMAMEPath", args.getLast()) : Map.of();
      default -> Map.of();
    };
    if (values.isEmpty()) {
      throw new IllegalStateException("There is no automatic fix for this issue.");
    }
    File ini = vpxSettingsService.findIniFile(emulator);
    if (ini == null || !ini.isFile()) {
      throw new IllegalStateException("No VPinballX.ini found for \"" + emulator.getName() + "\". Start VPX once to create it.");
    }
    String section = folder.getKind() == FolderKind.PUP ? "Plugin.PUP" : "Plugin.PinMAME";
    VpxIni.setValues(ini, section, values);
    LOG.info("Fixed {}: set [{}] {} in {}", code, section, values, ini.getAbsolutePath());
    return true;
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
