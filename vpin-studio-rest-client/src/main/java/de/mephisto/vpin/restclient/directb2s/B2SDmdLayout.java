package de.mephisto.vpin.restclient.directb2s;

import java.util.ArrayList;
import java.util.List;

/**
 * The DMDs the B2S plugin of VPX 10.9 draws on the active backglass of a table.
 */
public class B2SDmdLayout {
  private int gameId;
  private int emulatorId;
  /** null if the table has no backglass */
  private String fileName;
  /** the date of the file the layout was read from, saving fails if the file has been changed since */
  private long lastModified;

  /** a .B2SPro file: can't be edited */
  private boolean b2sPro;

  /** the size of the images in pixels, 0 if there is none */
  private int backglassWidth;
  private int backglassHeight;
  private int dmdWidth;
  private int dmdHeight;

  /** score displays of EM and alphanumeric games, these usually have no DMD */
  private int nbScores;

  /** the ScoreView window is enabled in the VPinballX.ini, or by the ini of the table */
  private boolean scoreViewEnabled;
  /** the ini of the table disables the ScoreView window */
  private boolean scoreViewHidden;
  /** the B2S plugin draws the ScoreView, not the Nixie plugin */
  private boolean b2sBeforeNixie;
  private boolean tablePriorities;

  /** width / height of the score display of the game, 4:1 if it is not known */
  private double displayRatio = 4;

  private List<B2SDmdDisplay> displays = new ArrayList<>();

  public double getDisplayRatio() {
    return displayRatio;
  }

  public void setDisplayRatio(double displayRatio) {
    this.displayRatio = displayRatio;
  }

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public String getFileName() {
    return fileName;
  }

  public void setFileName(String fileName) {
    this.fileName = fileName;
  }

  public long getLastModified() {
    return lastModified;
  }

  public void setLastModified(long lastModified) {
    this.lastModified = lastModified;
  }

  public boolean isB2sPro() {
    return b2sPro;
  }

  public void setB2sPro(boolean b2sPro) {
    this.b2sPro = b2sPro;
  }

  public int getBackglassWidth() {
    return backglassWidth;
  }

  public void setBackglassWidth(int backglassWidth) {
    this.backglassWidth = backglassWidth;
  }

  public int getBackglassHeight() {
    return backglassHeight;
  }

  public void setBackglassHeight(int backglassHeight) {
    this.backglassHeight = backglassHeight;
  }

  public int getDmdWidth() {
    return dmdWidth;
  }

  public void setDmdWidth(int dmdWidth) {
    this.dmdWidth = dmdWidth;
  }

  public int getDmdHeight() {
    return dmdHeight;
  }

  public void setDmdHeight(int dmdHeight) {
    this.dmdHeight = dmdHeight;
  }

  public int getNbScores() {
    return nbScores;
  }

  public void setNbScores(int nbScores) {
    this.nbScores = nbScores;
  }

  public boolean isScoreViewEnabled() {
    return scoreViewEnabled;
  }

  public void setScoreViewEnabled(boolean scoreViewEnabled) {
    this.scoreViewEnabled = scoreViewEnabled;
  }

  public boolean isScoreViewHidden() {
    return scoreViewHidden;
  }

  public void setScoreViewHidden(boolean scoreViewHidden) {
    this.scoreViewHidden = scoreViewHidden;
  }

  /** @return true if the ini of the table sets the priorities of the ScoreView, not only the VPinballX.ini */
  public boolean isTablePriorities() {
    return tablePriorities;
  }

  public void setTablePriorities(boolean tablePriorities) {
    this.tablePriorities = tablePriorities;
  }

  public boolean isB2sBeforeNixie() {
    return b2sBeforeNixie;
  }

  public void setB2sBeforeNixie(boolean b2sBeforeNixie) {
    this.b2sBeforeNixie = b2sBeforeNixie;
  }

  public List<B2SDmdDisplay> getDisplays() {
    return displays;
  }

  public void setDisplays(List<B2SDmdDisplay> displays) {
    this.displays = displays != null ? displays : new ArrayList<>();
  }
}
