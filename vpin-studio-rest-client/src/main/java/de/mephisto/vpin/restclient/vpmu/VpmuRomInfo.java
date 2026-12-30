package de.mephisto.vpin.restclient.vpmu;

/**
 * What is needed to create the ROM of a table with VPMU.
 */
public class VpmuRomInfo {
  private boolean installed;
  /** null if VPMU is not installed */
  private String installedVersion;
  private String rom;
  /** the folder the ROM is created in */
  private String romFolder;
  private boolean romExists;
  private String emulatorName;
  /** true if the VPMU plugin of VPX is installed and enabled, only needed for ROMs that PinMAME does not play */
  private boolean pluginEnabled;
  /** the free space for uploads in bytes */
  private long uploadSpace;

  public long getUploadSpace() {
    return uploadSpace;
  }

  public void setUploadSpace(long uploadSpace) {
    this.uploadSpace = uploadSpace;
  }

  public boolean isInstalled() {
    return installed;
  }

  public void setInstalled(boolean installed) {
    this.installed = installed;
  }

  public String getInstalledVersion() {
    return installedVersion;
  }

  public void setInstalledVersion(String installedVersion) {
    this.installedVersion = installedVersion;
  }

  public String getRom() {
    return rom;
  }

  public void setRom(String rom) {
    this.rom = rom;
  }

  public String getRomFolder() {
    return romFolder;
  }

  public void setRomFolder(String romFolder) {
    this.romFolder = romFolder;
  }

  public boolean isRomExists() {
    return romExists;
  }

  public void setRomExists(boolean romExists) {
    this.romExists = romExists;
  }

  public String getEmulatorName() {
    return emulatorName;
  }

  public void setEmulatorName(String emulatorName) {
    this.emulatorName = emulatorName;
  }

  public boolean isPluginEnabled() {
    return pluginEnabled;
  }

  public void setPluginEnabled(boolean pluginEnabled) {
    this.pluginEnabled = pluginEnabled;
  }
}
