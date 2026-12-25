package de.mephisto.vpin.connectors.iscored.models;

import de.mephisto.vpin.connectors.iscored.Score;

import java.util.ArrayList;
import java.util.List;

public class GameScoreModel {
  private int gameID;
  private String locked;
  private List<Score> scores = new ArrayList<>();

  public String getLocked() {
    return locked;
  }

  public void setLocked(String locked) {
    this.locked = locked;
  }

  public int getGameID() {
    return gameID;
  }

  public void setGameID(int gameID) {
    this.gameID = gameID;
  }

  public List<Score> getScores() {
    return scores;
  }

  public void setScores(List<Score> scores) {
    this.scores = scores;
  }
}
