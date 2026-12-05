package de.mephisto.vpin.restclient.players;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;

/**
 * Settings of the built-in players. The active player itself is not part of it (preference
 * {@link PreferenceNames#ACTIVE_PLAYER_ID}), so saving these settings never overwrites a switch made on the cabinet.
 */
public class PlayerSettings extends JsonSettings {
  /**
   * If false, the active player is reset to the default player when the server or the frontend starts.
   */
  private boolean rememberActivePlayer = false;

  public boolean isRememberActivePlayer() {
    return rememberActivePlayer;
  }

  public void setRememberActivePlayer(boolean rememberActivePlayer) {
    this.rememberActivePlayer = rememberActivePlayer;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.PLAYER_SETTINGS;
  }
}
