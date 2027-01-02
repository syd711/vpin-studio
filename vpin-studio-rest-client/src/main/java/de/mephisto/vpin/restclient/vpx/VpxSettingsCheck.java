package de.mephisto.vpin.restclient.vpx;

import de.mephisto.vpin.restclient.system.MonitorInfo;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Read-only check of the settings of one VPX emulator (#1135): which VPinballX.ini VPX reads, where it looks for each
 * kind of file and where this differs from what the Studio or the frontend expects.
 * See {@code VpxSettingsCheckService} on the server.
 */
public class VpxSettingsCheck {

  /** where the VPinballX.ini VPX reads comes from (VPX's own lookup) */
  public enum IniSource {
    /** {@code -Ini <file>} in the launch line */
    INI_OPTION,
    /** {@code -PrefPath <folder>} in the launch line */
    PREF_PATH,
    /** {@code %APPDATA%/VPinballX/<major>.<minor>} */
    APPDATA_VERSION,
    /** next to the VPX executable */
    EXE_FOLDER,
    /** {@code %APPDATA%/VPinballX} (VPX 10.8.0) */
    APPDATA_LEGACY
  }

  public enum Severity {
    OK, INFO, WARN
  }

  public enum FolderKind {
    PINMAME, ALTSOUND, SERUM, VNI, PUP, DOF, TABLES
  }

  public enum SetBy {
    /** a key in VPinballX.ini */
    INI,
    /** the VPinMAME folders (registry / installation) */
    VPINMAME,
    /** the preference folder (the folder of VPinballX.ini) */
    PREF_PATH,
    NONE
  }

  /**
   * The findings of the check. The [E] ones are cheap and also reported as emulator validations.
   */
  public enum Code {
    INI_NOT_CREATED(Severity.INFO, false),
    LAUNCH_OPTION_UNRESOLVED(Severity.WARN, true),
    INI_IGNORED(Severity.INFO, false),
    /**
     * The plunger, nudge and buttons have been set up in a VPX started without the launch options of the frontend, so they
     * are in the VPinballX.ini of the AppData folder. Arguments: the number of settings and the path of this file
     */
    INPUT_SETTINGS_IGNORED(Severity.WARN, false),
    /**
     * VPX 10.9 ignores the keys and the tilt setting of VPX 10.8. Arguments: the number of settings to convert, the path of the
     * file with the old ones and the preview of the new values
     */
    INPUT_SETTINGS_LEGACY(Severity.WARN, false),
    /** VPX 10.8 had an analog plunger or nudge, VPX 10.9 has none. They can only be set up in VPX */
    INPUT_SENSORS_UNSET(Severity.INFO, false),
    /** VPX 10.8 stored the number of the sound device, VPX 10.9 needs its name. Arguments: the keys with their values */
    SOUND_DEVICE_INVALID(Severity.WARN, false),
    PINMAME_PATH_MISSING(Severity.WARN, true),
    PINMAME_PLUGIN_OFF(Severity.INFO, false),
    PLUGIN_FOLDER_MISSING(Severity.WARN, false),
    /** the AltSound plugin only finds packs in a folder named "altsound" */
    ALTSOUND_FOLDER_NAME(Severity.WARN, false),
    PUP_FOLDER_MISMATCH(Severity.WARN, true),
    PUP_FOLDER_UNSET(Severity.WARN, true),
    SHARED_ALTSOUND_UNUSED(Severity.WARN, false),
    SHARED_ALTCOLOR_UNUSED(Severity.WARN, false),
    SHARED_PUP_UNUSED(Severity.WARN, false),
    TABLE_FOLDERS_MISMATCH(Severity.INFO, false),
    /**
     * The config folder of the DOF plugin is missing. Arguments: the folder it should be in, and if the DOF installation has a
     * config to copy, its folder and the new folder
     */
    DOF_PATH_MISSING(Severity.WARN, false),
    /**
     * There is a DOF installation with a config, but the DOF plugin is off. Arguments: the config folder of the DOF
     * installation and the one of the plugin, which is left out if it can not be created
     */
    DOF_PLUGIN_OFF(Severity.WARN, false),
    /** two renderers of a display window have the same priority, the plugin load order decides then */
    RENDERER_PRIORITY_TIE(Severity.WARN, false),
    /** the ScoreView window is borderless fullscreen */
    SCOREVIEW_FULLSCREEN(Severity.INFO, false);

    private final Severity severity;
    private final boolean emulatorValidation;

    Code(Severity severity, boolean emulatorValidation) {
      this.severity = severity;
      this.emulatorValidation = emulatorValidation;
    }

    public Severity getSeverity() {
      return severity;
    }

    /**
     * @return true for the cheap findings that are also emulator validations (no table list needed)
     */
    public boolean isEmulatorValidation() {
      return emulatorValidation;
    }
  }

  /**
   * The change the automatic fix of a finding makes in the VPinballX.ini, for the confirmation of the user.
   *
   * @param args the arguments of the finding, the recommended folder is the last one
   * @return e.g. {@code [Plugin.PUP] PUPFolder = C:\\vPinball\\PinUPSystem}, null if there is no automatic fix
   */
  @Nullable
  public static String getFixDescription(@Nullable Code code, @Nullable List<String> args) {
    if (code == null || args == null) {
      return null;
    }
    return switch (code) {
      case PUP_FOLDER_UNSET -> args.isEmpty() ? null : "[Plugin.PUP] PUPFolder = " + args.getLast();
      case PUP_FOLDER_MISMATCH -> args.size() < 2 ? null : "[Plugin.PUP] PUPFolder = " + args.getLast();
      // without a VPinMAME folder with ROMs, the only argument is the invalid path
      case PINMAME_PATH_MISSING -> args.size() < 2 ? null : "[Plugin.PinMAME] PinMAMEPath = " + args.getLast();
      case INPUT_SETTINGS_IGNORED -> args.size() < 2 ? null : "[Input], [Player]: " + args.getLast();
      case INPUT_SETTINGS_LEGACY -> args.size() < 3 ? null : args.getLast();
      case SOUND_DEVICE_INVALID -> args.isEmpty() ? null : "[Player] SoundDevice, SoundDeviceBG =";
      case DOF_PATH_MISSING -> args.size() < 3 ? null : args.get(1) + " \u2192 " + args.getLast();
      case DOF_PLUGIN_OFF -> args.size() < 2 ? null : "[Plugin.DOF] Enable = 1\n" + args.getFirst() + " \u2192 " + args.getLast();
      default -> null;
    };
  }

  public static class IniInfo {
    private String path;
    private boolean exists;
    private boolean created;
    private String expectedPath;
    private IniSource source;
    private String launchOption;
    private List<IgnoredIni> ignoredInis = new ArrayList<>();

    /** the ini VPX reads, or the one it creates on its first start */
    public String getPath() {
      return path;
    }

    public void setPath(String path) {
      this.path = path;
    }

    public boolean isExists() {
      return exists;
    }

    public void setExists(boolean exists) {
      this.exists = exists;
    }

    /**
     * false until the first start of VPX created its own ini, {@link #getPath()} may be the one of an older version then
     */
    public boolean isCreated() {
      return created;
    }

    public void setCreated(boolean created) {
      this.created = created;
    }

    /** the ini VPX creates on its first start, null if unknown */
    @Nullable
    public String getExpectedPath() {
      return expectedPath;
    }

    public void setExpectedPath(String expectedPath) {
      this.expectedPath = expectedPath;
    }

    public IniSource getSource() {
      return source;
    }

    public void setSource(IniSource source) {
      this.source = source;
    }

    /** the settings options as found in the launch line, null if there are none */
    @Nullable
    public String getLaunchOption() {
      return launchOption;
    }

    public void setLaunchOption(String launchOption) {
      this.launchOption = launchOption;
    }

    public List<IgnoredIni> getIgnoredInis() {
      return ignoredInis;
    }

    public void setIgnoredInis(List<IgnoredIni> ignoredInis) {
      this.ignoredInis = ignoredInis;
    }
  }

  /** a VPinballX.ini VPX does not read */
  public static class IgnoredIni {
    private String path;
    private long lastModified;

    public IgnoredIni() {
    }

    public IgnoredIni(String path, long lastModified) {
      this.path = path;
      this.lastModified = lastModified;
    }

    public String getPath() {
      return path;
    }

    public void setPath(String path) {
      this.path = path;
    }

    public long getLastModified() {
      return lastModified;
    }

    public void setLastModified(long lastModified) {
      this.lastModified = lastModified;
    }
  }

  /** where VPX looks for one kind of file */
  public static class FolderCheck {
    private FolderKind kind;
    private boolean pluginEnabled;
    private String folder;
    private boolean exists;
    private SetBy setBy = SetBy.NONE;
    private Severity status = Severity.OK;
    private Code code;
    private List<String> args = new ArrayList<>();
    private String vpinMameFolder;
    private String vpinMameVersion;

    /**
     * The folder of the VPinMAME installation of an older VPX that can be used as fallback, null if there is none, it
     * has no files the plugin can use or it is used already.
     */
    @Nullable
    public String getVpinMameFolder() {
      return vpinMameFolder;
    }

    public void setVpinMameFolder(String vpinMameFolder) {
      this.vpinMameFolder = vpinMameFolder;
    }

    /** the version of the VPX installation of the {@link #getVpinMameFolder()}, e.g. "10.8", null if unknown */
    @Nullable
    public String getVpinMameVersion() {
      return vpinMameVersion;
    }

    public void setVpinMameVersion(String vpinMameVersion) {
      this.vpinMameVersion = vpinMameVersion;
    }

    public FolderKind getKind() {
      return kind;
    }

    public void setKind(FolderKind kind) {
      this.kind = kind;
    }

    public boolean isPluginEnabled() {
      return pluginEnabled;
    }

    public void setPluginEnabled(boolean pluginEnabled) {
      this.pluginEnabled = pluginEnabled;
    }

    /** the fallback folder, null if there is none (only the folders next to the table) */
    @Nullable
    public String getFolder() {
      return folder;
    }

    public void setFolder(String folder) {
      this.folder = folder;
    }

    public boolean isExists() {
      return exists;
    }

    public void setExists(boolean exists) {
      this.exists = exists;
    }

    public SetBy getSetBy() {
      return setBy;
    }

    public void setSetBy(SetBy setBy) {
      this.setBy = setBy;
    }

    public Severity getStatus() {
      return status;
    }

    public void setStatus(Severity status) {
      this.status = status;
    }

    /** the finding of this row, null if there is none */
    @Nullable
    public Code getCode() {
      return code;
    }

    public void setCode(Code code) {
      this.code = code;
    }

    public List<String> getArgs() {
      return args;
    }

    public void setArgs(List<String> args) {
      this.args = args;
    }
  }

  /**
   * The display windows of VPX 10.9 that are filled by renderer plugins, the name is the section of VPinballX.ini.
   */
  public enum DisplayWindow {
    ScoreView("ScoreViewOutput", "ScoreViewFullScreen"),
    Backglass("BackglassOutput", "BackglassFullScreen"),
    Topper("TopperOutput", "TopperFullScreen");

    private final String outputKey;
    private final String fullScreenKey;

    DisplayWindow(String outputKey, String fullScreenKey) {
      this.outputKey = outputKey;
      this.fullScreenKey = fullScreenKey;
    }

    /** 0 = disabled, 1 = floating window, 2 = embedded in the playfield */
    public String getOutputKey() {
      return outputKey;
    }

    /** 0 = windowed, 1 = borderless fullscreen, 2 = exclusive fullscreen */
    public String getFullScreenKey() {
      return fullScreenKey;
    }
  }

  /** the priority of one renderer in a display window, {@code Priority.<id>} in the section of the window */
  public static class RendererPriority {
    /** the renderer of the frontend of VPX, only active in its mini frontend */
    public static final String FRONTEND = "VPX.Frontend";
    /** the range VPX accepts */
    public static final int MIN = 0;
    public static final int MAX = 100;

    private String id;
    private boolean pluginEnabled;
    /** null if not set (VPX uses 0) */
    private Integer priority;
    private int recommended;

    public RendererPriority() {
    }

    public RendererPriority(String id, boolean pluginEnabled, Integer priority, int recommended) {
      this.id = id;
      this.pluginEnabled = pluginEnabled;
      this.priority = priority;
      this.recommended = recommended;
    }

    public String getId() {
      return id;
    }

    public void setId(String id) {
      this.id = id;
    }

    public boolean isPluginEnabled() {
      return pluginEnabled;
    }

    public void setPluginEnabled(boolean pluginEnabled) {
      this.pluginEnabled = pluginEnabled;
    }

    @Nullable
    public Integer getPriority() {
      return priority;
    }

    public void setPriority(Integer priority) {
      this.priority = priority;
    }

    public int getRecommended() {
      return recommended;
    }

    public void setRecommended(int recommended) {
      this.recommended = recommended;
    }

    /** the priority VPX uses */
    @JsonIgnore
    public int getEffectivePriority() {
      return priority != null ? priority : 0;
    }
  }

  /** one display window of VPX 10.9 and which renderer fills it */
  public static class DisplayCheck {
    private DisplayWindow window;
    private int outputMode;
    private int fullScreenMode;
    private int monitorId = -1;
    private List<RendererPriority> renderers = new ArrayList<>();
    private Severity status = Severity.OK;
    private List<Finding> findings = new ArrayList<>();
    private boolean tablePriorities;

    /** true if the check was made for a table and its ini sets the priorities of B2S, Nixie or PUP */
    public boolean isTablePriorities() {
      return tablePriorities;
    }

    public void setTablePriorities(boolean tablePriorities) {
      this.tablePriorities = tablePriorities;
    }

    public DisplayWindow getWindow() {
      return window;
    }

    public void setWindow(DisplayWindow window) {
      this.window = window;
    }

    /** 0 = disabled, 1 = floating window, 2 = embedded in the playfield */
    public int getOutputMode() {
      return outputMode;
    }

    public void setOutputMode(int outputMode) {
      this.outputMode = outputMode;
    }

    @JsonIgnore
    public boolean isEnabled() {
      return outputMode != 0;
    }

    /** 0 = windowed, 1 = borderless fullscreen, 2 = exclusive fullscreen */
    public int getFullScreenMode() {
      return fullScreenMode;
    }

    public void setFullScreenMode(int fullScreenMode) {
      this.fullScreenMode = fullScreenMode;
    }

    /** the monitor of the floating window, -1 if unknown or if the check was made for the ScoreView only */
    public int getMonitorId() {
      return monitorId;
    }

    public void setMonitorId(int monitorId) {
      this.monitorId = monitorId;
    }

    /** sorted by the recommended priority, the first one is shown when it has content */
    public List<RendererPriority> getRenderers() {
      return renderers;
    }

    public void setRenderers(List<RendererPriority> renderers) {
      this.renderers = renderers;
    }

    public Severity getStatus() {
      return status;
    }

    public void setStatus(Severity status) {
      this.status = status;
    }

    public List<Finding> getFindings() {
      return findings;
    }

    public void setFindings(List<Finding> findings) {
      this.findings = findings;
    }

    /**
     * @return true if the priorities of this window can be set to the recommended ones
     */
    @JsonIgnore
    public boolean hasPriorityTie() {
      return findings.stream().anyMatch(f -> f.getCode() == Code.RENDERER_PRIORITY_TIE);
    }

    /**
     * The renderers that share their priority with another one, so the load order of the plugins decides between them.
     * VPX removes renderers with a negative priority, the frontend only competes in the mini frontend.
     */
    public List<String> findTiedRenderers() {
      TreeMap<Integer, List<String>> byPriority = new TreeMap<>();
      for (RendererPriority renderer : renderers) {
        if (renderer.isPluginEnabled() && !RendererPriority.FRONTEND.equals(renderer.getId()) && renderer.getEffectivePriority() >= 0) {
          byPriority.computeIfAbsent(renderer.getEffectivePriority(), p -> new ArrayList<>()).add(renderer.getId());
        }
      }
      return byPriority.values().stream().filter(ids -> ids.size() > 1).flatMap(List::stream).toList();
    }

    /**
     * On equal priorities Nixie is asked first: it registers its renderer when the plugin is loaded, B2S when the
     * script of the table creates the B2S server. Nixie always has content for games with a DMD. PUP is not checked, it
     * only has content for tables with a PUP pack.
     *
     * @return true if B2S fills this window before Nixie does
     */
    @JsonIgnore
    public boolean hasB2SBeforeNixie() {
      RendererPriority b2s = findActiveRenderer("B2S");
      RendererPriority nixie = findActiveRenderer("Nixie");
      return b2s != null && (nixie == null || b2s.getEffectivePriority() > nixie.getEffectivePriority());
    }

    /**
     * @return true if VPX asks PUP before B2S and Nixie. It only has content for tables with a PUP pack that uses this window.
     */
    @JsonIgnore
    public boolean isPupFirst() {
      RendererPriority pup = findActiveRenderer("PUP");
      RendererPriority b2s = findActiveRenderer("B2S");
      RendererPriority nixie = findActiveRenderer("Nixie");
      return pup != null && (b2s == null || pup.getEffectivePriority() > b2s.getEffectivePriority())
          && (nixie == null || pup.getEffectivePriority() > nixie.getEffectivePriority());
    }

    /** VPX removes renderers with a negative priority */
    @Nullable
    private RendererPriority findActiveRenderer(String id) {
      return renderers.stream().filter(r -> id.equals(r.getId()) && r.isPluginEnabled() && r.getEffectivePriority() >= 0).findFirst().orElse(null);
    }
  }

  /** tables whose files VPX will not find */
  public static class TableFinding {
    private Code code;
    private List<Integer> gameIds = new ArrayList<>();
    private List<String> gameNames = new ArrayList<>();

    public Code getCode() {
      return code;
    }

    public void setCode(Code code) {
      this.code = code;
    }

    public List<Integer> getGameIds() {
      return gameIds;
    }

    public void setGameIds(List<Integer> gameIds) {
      this.gameIds = gameIds;
    }

    public List<String> getGameNames() {
      return gameNames;
    }

    public void setGameNames(List<String> gameNames) {
      this.gameNames = gameNames;
    }
  }

  public static class Tables {
    private int perTable;
    private int shared;
    private List<TableFinding> findings = new ArrayList<>();

    /** tables with a pinmame folder next to them */
    public int getPerTable() {
      return perTable;
    }

    public void setPerTable(int perTable) {
      this.perTable = perTable;
    }

    public int getShared() {
      return shared;
    }

    public void setShared(int shared) {
      this.shared = shared;
    }

    public List<TableFinding> getFindings() {
      return findings;
    }

    public void setFindings(List<TableFinding> findings) {
      this.findings = findings;
    }
  }

  public static class Finding {
    private Code code;
    private Severity severity;
    private List<String> args = new ArrayList<>();

    public Finding() {
    }

    public Finding(Code code, List<String> args) {
      this.code = code;
      this.severity = code.getSeverity();
      this.args = new ArrayList<>(args);
    }

    public Code getCode() {
      return code;
    }

    public void setCode(Code code) {
      this.code = code;
    }

    public Severity getSeverity() {
      return severity;
    }

    public void setSeverity(Severity severity) {
      this.severity = severity;
    }

    public List<String> getArgs() {
      return args;
    }

    public void setArgs(List<String> args) {
      this.args = args;
    }
  }

  private int emulatorId;
  private String vpxVersion;
  private boolean pluginsSupported;
  private boolean defaultsEnabled;
  private IniInfo ini = new IniInfo();
  private List<FolderCheck> folders = new ArrayList<>();
  private List<DisplayCheck> displays = new ArrayList<>();
  private List<MonitorInfo> monitors = new ArrayList<>();
  private int playfieldMonitorId = -1;
  private Tables tables;
  private List<Finding> findings = new ArrayList<>();

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  @Nullable
  public String getVpxVersion() {
    return vpxVersion;
  }

  public void setVpxVersion(String vpxVersion) {
    this.vpxVersion = vpxVersion;
  }

  /** VPX 10.8.1 or newer */
  public boolean isPluginsSupported() {
    return pluginsSupported;
  }

  public void setPluginsSupported(boolean pluginsSupported) {
    this.pluginsSupported = pluginsSupported;
  }

  /** VPX 10.9 or newer: the core plugins are enabled unless {@code Enable = 0} */
  public boolean isDefaultsEnabled() {
    return defaultsEnabled;
  }

  public void setDefaultsEnabled(boolean defaultsEnabled) {
    this.defaultsEnabled = defaultsEnabled;
  }

  public IniInfo getIni() {
    return ini;
  }

  public void setIni(IniInfo ini) {
    this.ini = ini;
  }

  public List<FolderCheck> getFolders() {
    return folders;
  }

  public void setFolders(List<FolderCheck> folders) {
    this.folders = folders;
  }

  /** the monitors the display windows of VPX 10.9 can be placed on */
  public List<MonitorInfo> getMonitors() {
    return monitors;
  }

  public void setMonitors(List<MonitorInfo> monitors) {
    this.monitors = monitors;
  }

  /** -1 if unknown */
  public int getPlayfieldMonitorId() {
    return playfieldMonitorId;
  }

  public void setPlayfieldMonitorId(int playfieldMonitorId) {
    this.playfieldMonitorId = playfieldMonitorId;
  }

  /** the display windows of VPX 10.9, empty for older versions */
  public List<DisplayCheck> getDisplays() {
    return displays;
  }

  public void setDisplays(List<DisplayCheck> displays) {
    this.displays = displays;
  }

  /** null if the tables have not been checked */
  @Nullable
  public Tables getTables() {
    return tables;
  }

  public void setTables(Tables tables) {
    this.tables = tables;
  }

  public List<Finding> getFindings() {
    return findings;
  }

  public void setFindings(List<Finding> findings) {
    this.findings = findings;
  }

  @JsonIgnore
  public long getWarningCount() {
    return findings.stream().filter(f -> f.getSeverity() == Severity.WARN).count();
  }
}
