package de.mephisto.vpin.restclient.wovp;

public class ScoreSubmit {
  private long latestScore;
  private String playerName;
  private String playerId;
  /**
   * The VPin Studio player whose API key is used, null for a key that is not assigned to a player.
   */
  private Long studioPlayerId;
  private String message;
  private String errorMessage;
  private boolean simulate;
  /**
   * The game a simulated submit is checked for, the active game is used if not set.
   */
  private int gameId = -1;

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public boolean isSimulate() {
    return simulate;
  }

  public void setSimulate(boolean simulate) {
    this.simulate = simulate;
  }

  public Long getStudioPlayerId() {
    return studioPlayerId;
  }

  public void setStudioPlayerId(Long studioPlayerId) {
    this.studioPlayerId = studioPlayerId;
  }

  public String getPlayerId() {
    return playerId;
  }

  public void setPlayerId(String playerId) {
    this.playerId = playerId;
  }

  public String getMessage() {
    return message;
  }

  public void setMessage(String message) {
    this.message = message;
  }

  public String getPlayerName() {
    return playerName;
  }

  public void setPlayerName(String playerName) {
    this.playerName = playerName;
  }

  public long getLatestScore() {
    return latestScore;
  }

  public void setLatestScore(long latestScore) {
    this.latestScore = latestScore;
  }

  public String getErrorMessage() {
    return errorMessage;
  }

  public void setErrorMessage(String errorMessage) {
    this.errorMessage = errorMessage;
  }
}
