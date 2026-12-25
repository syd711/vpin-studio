package de.mephisto.vpin.restclient.iscored;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;

import java.util.ArrayList;
import java.util.List;

/**
 * Server internal state: the iScored game room games whose highscore reset has already been applied.
 * iScored subscriptions are deleted and re-created by the synchronization (e.g. when a game is hidden temporarily),
 * so the reset can't be bound to the subscription itself, it must only happen once per game room game.
 */
public class IScoredResetState extends JsonSettings {
  private List<String> resetKeys = new ArrayList<>();

  /**
   * Resets that are due, but have been postponed because a table was played.
   */
  private List<String> pendingKeys = new ArrayList<>();

  public List<String> getPendingKeys() {
    return pendingKeys;
  }

  public void setPendingKeys(List<String> pendingKeys) {
    this.pendingKeys = pendingKeys != null ? pendingKeys : new ArrayList<>();
  }

  public List<String> getResetKeys() {
    return resetKeys;
  }

  public void setResetKeys(List<String> resetKeys) {
    this.resetKeys = resetKeys;
  }

  public static String toKey(String gameRoomUrl, String vpsTableId, String vpsTableVersionId) {
    return gameRoomUrl + "|" + vpsTableId + "|" + (vpsTableVersionId != null ? vpsTableVersionId : "*");
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.ISCORED_RESET_STATE;
  }
}
