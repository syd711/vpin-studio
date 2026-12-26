package de.mephisto.vpin.restclient.vpx;

import java.util.ArrayList;
import java.util.List;

/**
 * The plugins of a VPX 10.9 emulator and their settings, as found in the {@code [Plugin.<id>]} sections of its
 * VPinballX.ini.
 */
public class VpxPlugins {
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
