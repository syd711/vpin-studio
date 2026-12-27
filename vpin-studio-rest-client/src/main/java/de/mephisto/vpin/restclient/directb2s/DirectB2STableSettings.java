package de.mephisto.vpin.restclient.directb2s;

public class DirectB2STableSettings implements DirectB2sConstants {
  public final static String ARCHIVE_FILENAME = "B2STableSettings.json";
  public final static String FILENAME = "B2STableSettings.xml";
  private String rom;

  //private Boolean disableBuiltInEMReelSound = null;
  private int hideGrill = 2;
  private boolean hideB2SDMD = false;
  private boolean hideB2SBackglass = false;
  private int hideDMD = 2;
  private int lampsSkipFrames = 1;
  private int solenoidsSkipFrames = 3;
  private int giStringsSkipFrames = 3;
  private int ledsSkipFrames = 0;
  private int usedLEDType = 0;
  /** false if the B2SLegacy plugin of VPX 10.9 shows the backglass */
  private boolean ledTypeSupported = true;
  private boolean isGlowBulbOn = false;
  private int glowIndex = -1;
  private int startAsEXE = 2; // standard
  private int startBackground = 2; // standard
  private boolean disableFuzzyMatching = true;
  private int dualMode = 0; //0 NotSet, 1 Authentic, 2 Fantasy

  /**
   * Default position is FORM_TO_FRONT when nothing is set
   * 0 => FormToBack = 1
   * 1 => FormToFront = 1
   * 2 (Standard) FormToBack = 0 & FormToFront = 0 
   */
  private int formToPosition = FORM_TO_FRONT;

  private boolean formNoFocus;

  /**
   * True if the B2S plugin of VPX 10.9 shows the backglass: only the grill, dual mode and LED type are used then, they are
   * stored in the table ini. Set by the server, ignored when saving.
   */
  private boolean pluginUsed;

  public DirectB2STableSettings() {
  }

  public DirectB2STableSettings(DirectB2STableSettings that) {
    this.hideGrill = that.hideGrill;
    this.hideB2SDMD = that.hideB2SDMD;
    this.hideB2SBackglass = that.hideB2SBackglass;
    this.hideDMD = that.hideDMD;
    this.lampsSkipFrames = that.lampsSkipFrames;
    this.solenoidsSkipFrames = that.solenoidsSkipFrames;
    this.giStringsSkipFrames = that.giStringsSkipFrames;
    this.ledsSkipFrames = that.ledsSkipFrames;
    this.usedLEDType = that.usedLEDType;
    this.isGlowBulbOn = that.isGlowBulbOn;
    this.glowIndex = that.glowIndex;
    this.startAsEXE = that.startAsEXE;
    this.startBackground = that.startBackground;
    this.disableFuzzyMatching = that.disableFuzzyMatching;
    this.dualMode = that.dualMode;
    this.formToPosition = that.formToPosition;
    this.formNoFocus = that.formNoFocus;
    this.pluginUsed = that.pluginUsed;
    this.ledTypeSupported = that.ledTypeSupported;
  }

  public boolean isLedTypeSupported() {
    return ledTypeSupported;
  }

  public void setLedTypeSupported(boolean ledTypeSupported) {
    this.ledTypeSupported = ledTypeSupported;
  }

  public boolean isPluginUsed() {
    return pluginUsed;
  }

  public void setPluginUsed(boolean pluginUsed) {
    this.pluginUsed = pluginUsed;
  }

  public boolean isHideB2SBackglass() {
    return hideB2SBackglass;
  }

  public void setHideB2SBackglass(boolean hideB2SBackglass) {
    this.hideB2SBackglass = hideB2SBackglass;
  }

  public int getStartAsEXE() {
    return startAsEXE;
  }

  public void setStartAsEXE(int startAsEXE) {
    this.startAsEXE = startAsEXE;
  }

  public String getRom() {
    return rom;
  }

  public void setRom(String rom) {
    this.rom = rom;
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

  public int getHideDMD() {
    return hideDMD;
  }

  public void setHideDMD(int hideDMD) {
    this.hideDMD = hideDMD;
  }

  public int getLampsSkipFrames() {
    return lampsSkipFrames;
  }

  public void setLampsSkipFrames(int lampsSkipFrames) {
    this.lampsSkipFrames = lampsSkipFrames;
  }

  public int getSolenoidsSkipFrames() {
    return solenoidsSkipFrames;
  }

  public void setSolenoidsSkipFrames(int solenoidsSkipFrames) {
    this.solenoidsSkipFrames = solenoidsSkipFrames;
  }

  public int getGiStringsSkipFrames() {
    return giStringsSkipFrames;
  }

  public void setGiStringsSkipFrames(int giStringsSkipFrames) {
    this.giStringsSkipFrames = giStringsSkipFrames;
  }

  public int getLedsSkipFrames() {
    return ledsSkipFrames;
  }

  public void setLedsSkipFrames(int ledsSkipFrames) {
    this.ledsSkipFrames = ledsSkipFrames;
  }

  public int getUsedLEDType() {
    return usedLEDType;
  }

  public void setUsedLEDType(int usedLEDType) {
    this.usedLEDType = usedLEDType;
  }

  public boolean isGlowBulbOn() {
    return isGlowBulbOn;
  }

  public void setGlowBulbOn(boolean glowBulbOn) {
    isGlowBulbOn = glowBulbOn;
  }

  public int getGlowIndex() {
    return glowIndex;
  }

  public void setGlowIndex(int glowIndex) {
    this.glowIndex = glowIndex;
  }

  public int getStartBackground() {
    return startBackground;
  }

  public void setStartBackground(int startBackground) {
    this.startBackground = startBackground;
  }

  public boolean isDisableFuzzyMatching() {
    return disableFuzzyMatching;
  }

  public void setDisableFuzzyMatching(boolean disableFuzzyMatching) {
    this.disableFuzzyMatching = disableFuzzyMatching;
  }

  public boolean isFormToFront() {
    return getFormToPosition() == FORM_TO_FRONT;
  }
  public boolean isFormToBack() {
    return getFormToPosition() == FORM_TO_BACK;
  }

  public int getFormToPosition() {
    return formToPosition;
  }
  public void setFormToPosition(int formToPosition) {
    this.formToPosition = formToPosition;
  }
  
  public boolean isFormNoFocus() {
    return formNoFocus;
  }

  public void setFormNoFocus(boolean formNoFocus) {
    this.formNoFocus = formNoFocus;
  }

  public boolean isHideGrill() {
    return hideGrill == 1;
  }
  public void setHideGrillBoolean(boolean hideGrill) {
    this.hideGrill = hideGrill ? 1 : 0;
  }

  public boolean isHideDMD() {
    return hideDMD == 1;
  }
  public void setHideDMDBoolean(boolean hideDMD) {
    this.hideDMD = hideDMD ? 1 : 0;
  }

  public int getDualMode() {
    return dualMode;
  }
  public void setDualMode(int dualMode) {
    this.dualMode = dualMode;
  }
}
