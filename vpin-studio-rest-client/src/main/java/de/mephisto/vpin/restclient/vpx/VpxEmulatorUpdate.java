package de.mephisto.vpin.restclient.vpx;

/**
 * An available VPX update of an emulator that is not installed in the folder of the VPX component.
 */
public class VpxEmulatorUpdate {
  private String emulatorName;
  private String installedVersion;
  private String latestVersion;

  public String getEmulatorName() {
    return emulatorName;
  }

  public void setEmulatorName(String emulatorName) {
    this.emulatorName = emulatorName;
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
}
