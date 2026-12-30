package de.mephisto.vpin.restclient.vpinmame;

/**
 * Whether a table runs with the PinMAME plugin of VPX 10.9, which ignores the VPinMAME options of the registry, and the
 * ROM file of the table.
 */
public class PinMamePluginInfo {
  private boolean pluginUsed;
  private String aliasFile;
  private String romFile;
  private boolean romFileExists;
  private boolean romRequired;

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

  /**
   * @return the ROM file the table uses, or the expected one if it does not exist; null if the table has no ROM name
   */
  public String getRomFile() {
    return romFile;
  }

  public void setRomFile(String romFile) {
    this.romFile = romFile;
  }

  public boolean isRomFileExists() {
    return romFileExists;
  }

  public void setRomFileExists(boolean romFileExists) {
    this.romFileExists = romFileExists;
  }

  /**
   * @return false for tables without PinMAME, e.g. EM tables, their ROM name is only used for the highscores or the DOF
   */
  public boolean isRomRequired() {
    return romRequired;
  }

  public void setRomRequired(boolean romRequired) {
    this.romRequired = romRequired;
  }
}
