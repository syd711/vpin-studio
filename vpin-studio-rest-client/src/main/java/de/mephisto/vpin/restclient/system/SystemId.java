package de.mephisto.vpin.restclient.system;

public class SystemId {
  private String systemName;
  private String version;
  private OperatingSystem operatingSystem;
  /**
   * MAC address of the server's network adapter that answered the request, used for Wake-on-LAN.
   * Null for local requests and older servers.
   */
  private String macAddress;

  public String getMacAddress() {
    return macAddress;
  }

  public void setMacAddress(String macAddress) {
    this.macAddress = macAddress;
  }

  public String getSystemName() {
    return systemName;
  }

  public void setSystemName(String systemName) {
    this.systemName = systemName;
  }

  public String getVersion() {
    return version;
  }

  public void setVersion(String version) {
    this.version = version;
  }

  public OperatingSystem getOperatingSystem() {
    return operatingSystem;
  }

  public void setOperatingSystem(OperatingSystem operatingSystem) {
    this.operatingSystem = operatingSystem;
  }

}
