package de.mephisto.vpin.commons.fx.pausemenu.model;

import de.mephisto.vpin.restclient.games.GameRepresentation;

public class PauseMenuState {
  private GameRepresentation game;
  private boolean apronMode;
  private boolean scoreSubmitterEnabled;
  private int visibleItemCount;
  private boolean tutorialScreenMissing;

  /**
   * @return true if the tutorials should be shown on a screen the table does not use, they are menu items then
   */
  public boolean isTutorialScreenMissing() {
    return tutorialScreenMissing;
  }

  public void setTutorialScreenMissing(boolean tutorialScreenMissing) {
    this.tutorialScreenMissing = tutorialScreenMissing;
  }

  public int getVisibleItemCount() {
    return visibleItemCount;
  }

  public void setVisibleItemCount(int visibleItemCount) {
    this.visibleItemCount = visibleItemCount;
  }

  public boolean isApronMode() {
    return apronMode;
  }

  public void setApronMode(boolean apronMode) {
    this.apronMode = apronMode;
  }

  public GameRepresentation getGame() {
    return game;
  }

  public void setGame(GameRepresentation game) {
    this.game = game;
  }

  public boolean isScoreSubmitterEnabled() {
    return scoreSubmitterEnabled;
  }

  public void setScoreSubmitterEnabled(boolean scoreSubmitterEnabled) {
    this.scoreSubmitterEnabled = scoreSubmitterEnabled;
  }
}
