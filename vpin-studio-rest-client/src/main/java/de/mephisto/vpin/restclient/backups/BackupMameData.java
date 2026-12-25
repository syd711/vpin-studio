package de.mephisto.vpin.restclient.backups;

import java.util.HashMap;
import java.util.Map;

public class BackupMameData {
  private String rom;
  private String alias;
  private Map<String,Object> registryData = new HashMap<>();

  /**
   * True if the table was backed up from VPX 10.9: its PinMAME plugin does not read the registry data, the settings are in
   * the table ini.
   */
  private boolean pinMamePlugin;

  public boolean isPinMamePlugin() {
    return pinMamePlugin;
  }

  public void setPinMamePlugin(boolean pinMamePlugin) {
    this.pinMamePlugin = pinMamePlugin;
  }

  public String getAlias() {
    return alias;
  }

  public void setAlias(String alias) {
    this.alias = alias;
  }

  public String getRom() {
    return rom;
  }

  public void setRom(String rom) {
    this.rom = rom;
  }

  public Map<String, Object> getRegistryData() {
    return registryData;
  }

  public void setRegistryData(Map<String, Object> registryData) {
    this.registryData = registryData;
  }
}
