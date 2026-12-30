package de.mephisto.vpin.restclient.vpx;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The plugins of a VPX 10.9 emulator and their settings, as found in the {@code [Plugin.<id>]} sections of its
 * VPinballX.ini.
 */
public class VpxPlugins {
  /** the backglass plugin of VPX, only loads .directb2s files */
  public static final String B2S = "B2S";
  /**
   * github.com/KWildman69/B2S-Pro-Plugin, loads .B2SPro and .directb2s files. It is installed separately and replaces
   * the B2S plugin, which has to be disabled: both provide the B2S server for the scripts.
   */
  public static final String B2S_PRO = "B2SPro";
  /**
   * github.com/vpinball/vpx-b2slegacy-plugin, the port of the B2S server older VPX 10.9 builds shipped. It is installed
   * separately, only loads .directb2s files and stays inactive as long as the B2S plugin is enabled.
   */
  public static final String B2S_LEGACY = "B2SLegacy";

  /** the backglass plugins that are not part of VPX, the folder of a plugin is its id in lowercase */
  public static final List<String> EXTERNAL_BACKGLASS_PLUGINS = List.of(B2S_PRO, B2S_LEGACY);
  /**
   * github.com/Ltek/PinVol, tells PinVol (Ltek) which table is running. Experimental and not part of VPX, the folder of the
   * plugin is its id in lowercase.
   */
  public static final String PINVOL_LINK = "PinVolLink";
  /**
   * github.com/VPMUnleashed/vpmu, plays the ROMs of newer machines PinMAME does not support. It is installed from the VPMU
   * component of the server, the folder of the plugin is its id in lowercase.
   */
  public static final String VPMU = "VPMU";
  /** only one of them can show the backglass */
  public static final List<String> BACKGLASS_PLUGINS = List.of(B2S, B2S_PRO, B2S_LEGACY);

  /** old id in lowercase → new id of the plugins VPX has renamed, the old section stays in the VPinballX.ini */
  private static final Map<String, String> RENAMED_PLUGINS = Map.of("scoreview", "Nixie");
  /** id in lowercase → id of the replacement of the plugins VPX has removed, the old section stays in the VPinballX.ini */
  private static final Map<String, String> REMOVED_PLUGINS = Map.of("pinupevents", "PUP");

  private int emulatorId;
  /** the ini VPX reads, or the one it creates on its first start, null if unknown */
  private String iniPath;
  private boolean iniExists;
  /** false until the first start of VPX created its own ini, the plugins can't be changed until then */
  private boolean iniCreated;
  private List<Plugin> plugins = new ArrayList<>();

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public String getIniPath() {
    return iniPath;
  }

  public void setIniPath(String iniPath) {
    this.iniPath = iniPath;
  }

  public boolean isIniExists() {
    return iniExists;
  }

  public void setIniExists(boolean iniExists) {
    this.iniExists = iniExists;
  }

  public boolean isIniCreated() {
    return iniCreated;
  }

  public void setIniCreated(boolean iniCreated) {
    this.iniCreated = iniCreated;
  }

  public List<Plugin> getPlugins() {
    return plugins;
  }

  public void setPlugins(List<Plugin> plugins) {
    this.plugins = plugins;
  }

  /**
   * @return true for one of the {@link #BACKGLASS_PLUGINS}, ids are case-insensitive
   */
  public static boolean isBackglassPlugin(String id) {
    return BACKGLASS_PLUGINS.stream().anyMatch(p -> p.equalsIgnoreCase(id));
  }

  /**
   * @return true for one of the {@link #EXTERNAL_BACKGLASS_PLUGINS}, ids are case-insensitive
   */
  public static boolean isExternalBackglassPlugin(String id) {
    return EXTERNAL_BACKGLASS_PLUGINS.stream().anyMatch(p -> p.equalsIgnoreCase(id));
  }

  /**
   * @return true for a plugin that is not part of VPX and can be installed by the Studio, ids are case-insensitive
   */
  public static boolean isExternalPlugin(String id) {
    return isExternalBackglassPlugin(id) || PINVOL_LINK.equalsIgnoreCase(id) || VPMU.equalsIgnoreCase(id);
  }

  /**
   * @param requiredPlugins the ids of the plugins a table needs
   * @return the ones that are installed but disabled. Only one of the backglass plugins is needed.
   */
  public List<String> findDisabledPlugins(List<String> requiredPlugins) {
    boolean proRequired = requiredPlugins.stream().anyMatch(B2S_PRO::equalsIgnoreCase);
    boolean b2sReplaced = plugins.stream().anyMatch(p -> p.isInstalled() && isExternalBackglassPlugin(p.getId())
        && (p.isEnabled() || (proRequired && B2S_PRO.equalsIgnoreCase(p.getId()))));
    return requiredPlugins.stream()
        .filter(id -> !b2sReplaced || !B2S.equalsIgnoreCase(id))
        .filter(id -> plugins.stream().anyMatch(p -> p.isInstalled() && !p.isEnabled() && id.equalsIgnoreCase(p.getId())))
        .toList();
  }

  /**
   * @return the installed plugin that replaced the given one because VPX has renamed it, null if there is none or if the
   * given plugin is still installed by an older VPX version
   */
  public Plugin findRenamedPlugin(Plugin plugin) {
    String newId = RENAMED_PLUGINS.get(plugin.getId().toLowerCase(Locale.ROOT));
    if (newId == null || plugin.isInstalled()) {
      return null;
    }
    return plugins.stream().filter(p -> p.isInstalled() && newId.equalsIgnoreCase(p.getId())).findFirst().orElse(null);
  }

  /**
   * @return the id of the plugin that replaces the given one because VPX has removed it, null if it has not been removed
   * or if it is still installed by an older VPX version
   */
  public static String getReplacementOfRemovedPlugin(Plugin plugin) {
    return plugin.isInstalled() ? null : REMOVED_PLUGINS.get(plugin.getId().toLowerCase(Locale.ROOT));
  }

  /**
   * @return true if several backglass plugins are enabled, although only one of them can show the backglass
   */
  public boolean hasBackglassPluginConflict() {
    return plugins.stream()
        .filter(p -> p.isInstalled() && p.isEnabled() && isBackglassPlugin(p.getId()))
        .count() > 1;
  }

  public static class Plugin {
    private String id;
    /** the name of the plugin.cfg, the id if the plugin is not installed */
    private String name;
    private String description;
    private String version;
    /** false if the plugins folders of VPX have no plugin with this id */
    private boolean installed;
    /** whether VPX loads the plugin, the default of VPX if Enable has no value */
    private boolean enabled;
    /** all keys of the section, including Enable */
    private List<Setting> settings = new ArrayList<>();

    public String getId() {
      return id;
    }

    public void setId(String id) {
      this.id = id;
    }

    public String getName() {
      return name;
    }

    public void setName(String name) {
      this.name = name;
    }

    public String getDescription() {
      return description;
    }

    public void setDescription(String description) {
      this.description = description;
    }

    public String getVersion() {
      return version;
    }

    public void setVersion(String version) {
      this.version = version;
    }

    public boolean isInstalled() {
      return installed;
    }

    public void setInstalled(boolean installed) {
      this.installed = installed;
    }

    public boolean isEnabled() {
      return enabled;
    }

    public void setEnabled(boolean enabled) {
      this.enabled = enabled;
    }

    public List<Setting> getSettings() {
      return settings;
    }

    public void setSettings(List<Setting> settings) {
      this.settings = settings;
    }
  }

  public static class Setting {
    private String key;
    /** empty if not set, VPX uses its default then */
    private String value;

    public Setting() {
    }

    public Setting(String key, String value) {
      this.key = key;
      this.value = value;
    }

    public String getKey() {
      return key;
    }

    public void setKey(String key) {
      this.key = key;
    }

    public String getValue() {
      return value;
    }

    public void setValue(String value) {
      this.value = value;
    }
  }
}
