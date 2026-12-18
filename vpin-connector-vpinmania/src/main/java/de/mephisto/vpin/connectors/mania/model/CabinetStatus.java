package de.mephisto.vpin.connectors.mania.model;

public class CabinetStatus {
  private CabinetOnlineStatus status = CabinetOnlineStatus.online;
  private String activeGame;
  private String activeGameVpsTableId;
  private String activeGameVpsVersionId;
  private boolean shareDiscordActivity;

  public CabinetOnlineStatus getStatus() {
    return status;
  }

  public void setStatus(CabinetOnlineStatus status) {
    this.status = status;
  }

  public String getActiveGame() {
    return activeGame;
  }

  public void setActiveGame(String activeGame) {
    this.activeGame = activeGame;
  }

  public String getActiveGameVpsTableId() {
    return activeGameVpsTableId;
  }

  public void setActiveGameVpsTableId(String activeGameVpsTableId) {
    this.activeGameVpsTableId = activeGameVpsTableId;
  }

  public String getActiveGameVpsVersionId() {
    return activeGameVpsVersionId;
  }

  public void setActiveGameVpsVersionId(String activeGameVpsVersionId) {
    this.activeGameVpsVersionId = activeGameVpsVersionId;
  }

  public boolean isShareDiscordActivity() {
    return shareDiscordActivity;
  }

  public void setShareDiscordActivity(boolean shareDiscordActivity) {
    this.shareDiscordActivity = shareDiscordActivity;
  }
}
