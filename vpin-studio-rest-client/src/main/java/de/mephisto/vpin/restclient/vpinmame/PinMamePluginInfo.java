package de.mephisto.vpin.restclient.vpinmame;

/**
 * Whether a table runs with the PinMAME plugin of VPX 10.9, which ignores the VPinMAME options of the registry.
 */
public class PinMamePluginInfo {
  private boolean pluginUsed;
  private String aliasFile;

  /**
   * @return false for older VPX versions and for VPX 10.9 tables that still use the legacy VPinMAME
   */
  public boolean isPluginUsed() {
    return pluginUsed;
  }

  public void setPluginUsed(boolean pluginUsed) {
    this.pluginUsed = pluginUsed;
  }

  /**
   * @return the alias.txt the plugin reads for the table, it may not exist yet; null if the plugin is not used or has no
   * PinMAME folder
   */
  public String getAliasFile() {
    return aliasFile;
  }

  public void setAliasFile(String aliasFile) {
    this.aliasFile = aliasFile;
  }
}
