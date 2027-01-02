package de.mephisto.vpin.restclient.directb2s;

import java.util.List;

import de.mephisto.vpin.restclient.validation.ValidationState;

public class DirectB2SDetail {

  private int emulatorId;
  private String filename;
  private int gameId = -1;

  // from Directb2STableSettings
  private int hideGrill;
  private boolean hideB2SDMD;
  private boolean hideBackglass;
  private int hideDMD;

  // from screenres
  private String resPath;
  private String framePath;

  // From DirectB2SData 
  private boolean dmdImageAvailable;

  private boolean isFullDmd;
  
  private int dmdWidth;
  private int dmdHeight;
  private int grillHeight;
  private int nbScores;

  /** a .B2SPro file, but the installed B2S server can't load it */
  private boolean b2sProUnsupported;

  /** .B2SPro files are loaded, otherwise the .directb2s file is the active one if both exist */
  private boolean b2sProLoaded = true;

  /** the number of DMDs placed with the B2S plugin of VPX 10.9 (<Displays><DMD> elements) */
  private int dmdDisplays;

  /** the B2S plugin of VPX 10.9 draws the score view: a DMD image only shows a DMD if one is placed on it */
  private boolean b2sScoreView;

  /** the score view is enabled, but the Nixie plugin draws it instead of the B2S plugin because of the priorities */
  private boolean b2sScoreViewHidden;

  /** VPX 10.9 shows no score view on purpose: it is hidden for the table, or the DMD is placed on the backglass image */
  private boolean dmdImageUnused;

  /** an LCD table: its score display is not a 4:1 DMD and usually drawn by the Nixie plugin */
  private boolean lcdTable;

  /** the table has a layout file (.nix) made for its display, the Nixie plugin should draw the ScoreView */
  private boolean nixieLayout;

  /** the plugins of VPX 10.9 draw the DMD, but the table hides the score view and has no DMD on the backglass image */
  private boolean noVisibleDmd;

  /** the DMD is shown on the DMD image, but its position was not clearly detected and has not been checked by the user yet */
  private boolean dmdPositionEstimated;

  /** the estimated position is a dark area without clear edges, otherwise the DMD is only centered */
  private boolean dmdPositionUncertain;

  private List<ValidationState> validations;

  //--------------------------------------------------

  public int getDmdDisplays() {
    return dmdDisplays;
  }

  public void setDmdDisplays(int dmdDisplays) {
    this.dmdDisplays = dmdDisplays;
  }

  public boolean isB2sScoreView() {
    return b2sScoreView;
  }

  public void setB2sScoreView(boolean b2sScoreView) {
    this.b2sScoreView = b2sScoreView;
  }

  public boolean isB2sScoreViewHidden() {
    return b2sScoreViewHidden;
  }

  public void setB2sScoreViewHidden(boolean b2sScoreViewHidden) {
    this.b2sScoreViewHidden = b2sScoreViewHidden;
  }

  public boolean isNoVisibleDmd() {
    return noVisibleDmd;
  }

  public void setNoVisibleDmd(boolean noVisibleDmd) {
    this.noVisibleDmd = noVisibleDmd;
  }

  public boolean isDmdPositionEstimated() {
    return dmdPositionEstimated;
  }

  public void setDmdPositionEstimated(boolean dmdPositionEstimated) {
    this.dmdPositionEstimated = dmdPositionEstimated;
  }

  public boolean isDmdPositionUncertain() {
    return dmdPositionUncertain;
  }

  public void setDmdPositionUncertain(boolean dmdPositionUncertain) {
    this.dmdPositionUncertain = dmdPositionUncertain;
  }

  public boolean isLcdTable() {
    return lcdTable;
  }

  public void setLcdTable(boolean lcdTable) {
    this.lcdTable = lcdTable;
  }

  public boolean isNixieLayout() {
    return nixieLayout;
  }

  public void setNixieLayout(boolean nixieLayout) {
    this.nixieLayout = nixieLayout;
  }

  public boolean isDmdImageUnused() {
    return dmdImageUnused;
  }

  public void setDmdImageUnused(boolean dmdImageUnused) {
    this.dmdImageUnused = dmdImageUnused;
  }

  public boolean isB2sProLoaded() {
    return b2sProLoaded;
  }

  public void setB2sProLoaded(boolean b2sProLoaded) {
    this.b2sProLoaded = b2sProLoaded;
  }

  public boolean isB2sProUnsupported() {
    return b2sProUnsupported;
  }

  public void setB2sProUnsupported(boolean b2sProUnsupported) {
    this.b2sProUnsupported = b2sProUnsupported;
  }

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public String getFilename() {
    return filename;
  }

  public void setFilename(String filename) {
    this.filename = filename;
  }

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public int getHideGrill() {
    return hideGrill;
  }

  public void setHideGrill(int hideGrill) {
    this.hideGrill = hideGrill;
  }

  public boolean isHideB2SDMD() {
    return hideB2SDMD;
  }

  public void setHideB2SDMD(boolean hideB2SDMD) {
    this.hideB2SDMD = hideB2SDMD;
  }

  public boolean isHideBackglass() {
    return hideBackglass;
  }

  public void setHideBackglass(boolean hideBackglass) {
    this.hideBackglass = hideBackglass;
  }

  public int getHideDMD() {
    return hideDMD;
  }

  public void setHideDMD(int hideDMD) {
    this.hideDMD = hideDMD;
  }

  public String getResPath() {
    return resPath;
  }

  public void setResPath(String resPath) {
    this.resPath = resPath;
  }

  public String getFramePath() {
    return framePath;
  }

  public void setFramePath(String framePath) {
    this.framePath = framePath;
  }

  public boolean isDmdImageAvailable() {
    return dmdImageAvailable;
  }

  public void setDmdImageAvailable(boolean dmdImageAvailable) {
    this.dmdImageAvailable = dmdImageAvailable;
  }

  public boolean isFullDmd() {
    return isFullDmd;
  }

  public void setFullDmd(boolean isFullDmd) {
    this.isFullDmd = isFullDmd;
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

  public int getGrillHeight() {
    return grillHeight;
  }

  public void setGrillHeight(int grillHeight) {
    this.grillHeight = grillHeight;
  }

  public int getNbScores() {
    return nbScores;
  }

  public void setNbScores(int nbScores) {
    this.nbScores = nbScores;
  }

  public List<ValidationState> getValidations() {
    return validations;
  }

  public void setValidations(List<ValidationState> validations) {
    this.validations = validations;
  }
}
