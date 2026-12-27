package de.mephisto.vpin.restclient.directb2s;

import de.mephisto.vpin.restclient.vpx.VpxPlugins;

import java.util.ArrayList;
import java.util.List;

/**
 * Which of the {@link VpxPlugins#BACKGLASS_PLUGINS} of VPX 10.9 shows the backglass of a table. The ini of the table can
 * enable another plugin than the VPinballX.ini.
 */
public class TableBackglassPlugin {
  /** no plugin is enabled, the B2S server shows the backglass */
  public static final String NONE = "none";

  private int gameId;
  /** false for emulators other than VPX 10.9 */
  private boolean supported;
  /** the ids of the installed backglass plugins */
  private List<String> installedPlugins = new ArrayList<>();
  /** the id of the plugin of the VPinballX.ini, or {@link #NONE} */
  private String defaultPlugin = NONE;
  /** the id of the plugin set in the ini of the table, or {@link #NONE}; null if the table uses the default */
  private String selectedPlugin;
  /** true if VPX loads several backglass plugins for the table */
  private boolean conflict;
  /** the id of a plugin the ini of the table enables although it is not installed, null if there is none */
  private String missingPlugin;

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public boolean isSupported() {
    return supported;
  }

  public void setSupported(boolean supported) {
    this.supported = supported;
  }

  public List<String> getInstalledPlugins() {
    return installedPlugins;
  }

  public void setInstalledPlugins(List<String> installedPlugins) {
    this.installedPlugins = installedPlugins;
  }

  public String getDefaultPlugin() {
    return defaultPlugin;
  }

  public void setDefaultPlugin(String defaultPlugin) {
    this.defaultPlugin = defaultPlugin;
  }

  public String getSelectedPlugin() {
    return selectedPlugin;
  }

  public void setSelectedPlugin(String selectedPlugin) {
    this.selectedPlugin = selectedPlugin;
  }

  public boolean isConflict() {
    return conflict;
  }

  public void setConflict(boolean conflict) {
    this.conflict = conflict;
  }

  public String getMissingPlugin() {
    return missingPlugin;
  }

  public void setMissingPlugin(String missingPlugin) {
    this.missingPlugin = missingPlugin;
  }

  /**
   * @return true if there is something to select: several plugins are installed, or the table has an own setting
   */
  public boolean hasChoice() {
    return supported && (installedPlugins.size() > 1 || selectedPlugin != null || conflict || missingPlugin != null);
  }
}
