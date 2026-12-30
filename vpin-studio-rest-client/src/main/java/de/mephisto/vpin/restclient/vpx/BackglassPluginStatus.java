package de.mephisto.vpin.restclient.vpx;

/**
 * The installation of a plugin that is not part of VPX ({@link VpxPlugins#isExternalPlugin(String)}: the backglass plugins
 * PinVolLink and VPMU) in a VPX emulator and its latest release.
 */
public class BackglassPluginStatus {
  private String pluginId;
  /** false if the releases do not support the emulator: they need the 64 bit version of VPX 10.9 on Windows */
  private boolean supported;
  private boolean installed;
  /** the folder of the plugin, or the one it will be installed into */
  private String folder;
  /** null if it is not installed or its plugin.cfg has no version */
  private String installedVersion;
  /** null if it could not be loaded, see {@link #getLatestVersionError()} */
  private String latestVersion;
  private String latestVersionError;
  private boolean updateAvailable;

  public String getPluginId() {
    return pluginId;
  }

  public void setPluginId(String pluginId) {
    this.pluginId = pluginId;
  }

  public boolean isSupported() {
    return supported;
  }

  public void setSupported(boolean supported) {
    this.supported = supported;
  }

  public boolean isInstalled() {
    return installed;
  }

  public void setInstalled(boolean installed) {
    this.installed = installed;
  }

  public String getFolder() {
    return folder;
  }

  public void setFolder(String folder) {
    this.folder = folder;
  }

  public String getInstalledVersion() {
    return installedVersion;
  }

  public void setInstalledVersion(String installedVersion) {
    this.installedVersion = installedVersion;
  }

  public String getLatestVersion() {
    return latestVersion;
  }

  public void setLatestVersion(String latestVersion) {
    this.latestVersion = latestVersion;
  }

  public String getLatestVersionError() {
    return latestVersionError;
  }

  public void setLatestVersionError(String latestVersionError) {
    this.latestVersionError = latestVersionError;
  }

  public boolean isUpdateAvailable() {
    return updateAvailable;
  }

  public void setUpdateAvailable(boolean updateAvailable) {
    this.updateAvailable = updateAvailable;
  }
}
