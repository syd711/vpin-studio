package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.Nullable;

/**
 * The settings of the VPX 10.9 plugins for all tables of an emulator that replace the ones of the B2S server, VPinMAME
 * and the DmdDevice.ini. They are stored in the {@code [Plugin.…]} sections of its VPinballX.ini.
 */
public class VpxPluginSettings {

  public enum Setting {
    /** [Plugin.B2S] or [Plugin.B2SPro] ShowGrill (inverted), [Plugin.B2SLegacy] B2SHideGrill, 0 or 1 */
    HideGrill,
    /** [Plugin.B2S] or [Plugin.B2SPro] DualMode, [Plugin.B2SLegacy] B2SDualMode, 1 = authentic, 2 = fantasy */
    DualMode,
    /** [Plugin.B2S] or [Plugin.B2SPro] UsedLEDType, 0 = as set in the backglass, 1 = simple, 2 = Dream7 */
    UsedLedType,
    /** [Plugin.PinMAME] Cheat, 0 or 1 */
    Cheat,
    /** [Plugin.DMDUtil] DMDExtStream, 0 or 1. 1 also enables the plugin and sets the URL of the Studio server. */
    DmdStream
  }

  private String iniFile;
  private boolean b2sEnabled;
  private boolean hideGrill;
  private int dualMode;
  private int usedLedType;
  /** false for the B2SLegacy plugin */
  private boolean ledTypeSupported = true;
  private boolean pinMameEnabled;
  private boolean cheat;
  private boolean dmdUtilInstalled;
  private boolean dmdStream;
  private String dmdStreamUrl;
  private boolean dmdStreamUrlInvalid;

  /**
   * @return null if VPX has not created its VPinballX.ini yet, nothing can be changed then
   */
  @Nullable
  public String getIniFile() {
    return iniFile;
  }

  public void setIniFile(@Nullable String iniFile) {
    this.iniFile = iniFile;
  }

  public boolean isB2sEnabled() {
    return b2sEnabled;
  }

  public void setB2sEnabled(boolean b2sEnabled) {
    this.b2sEnabled = b2sEnabled;
  }

  public boolean isHideGrill() {
    return hideGrill;
  }

  public void setHideGrill(boolean hideGrill) {
    this.hideGrill = hideGrill;
  }

  public int getDualMode() {
    return dualMode;
  }

  public void setDualMode(int dualMode) {
    this.dualMode = dualMode;
  }

  public int getUsedLedType() {
    return usedLedType;
  }

  public void setUsedLedType(int usedLedType) {
    this.usedLedType = usedLedType;
  }

  public boolean isLedTypeSupported() {
    return ledTypeSupported;
  }

  public void setLedTypeSupported(boolean ledTypeSupported) {
    this.ledTypeSupported = ledTypeSupported;
  }

  public boolean isPinMameEnabled() {
    return pinMameEnabled;
  }

  public void setPinMameEnabled(boolean pinMameEnabled) {
    this.pinMameEnabled = pinMameEnabled;
  }

  public boolean isCheat() {
    return cheat;
  }

  public void setCheat(boolean cheat) {
    this.cheat = cheat;
  }

  public boolean isDmdUtilInstalled() {
    return dmdUtilInstalled;
  }

  public void setDmdUtilInstalled(boolean dmdUtilInstalled) {
    this.dmdUtilInstalled = dmdUtilInstalled;
  }

  /**
   * @return true if the DMD is streamed, i.e. the plugin is enabled too
   */
  public boolean isDmdStream() {
    return dmdStream;
  }

  public void setDmdStream(boolean dmdStream) {
    this.dmdStream = dmdStream;
  }

  @Nullable
  public String getDmdStreamUrl() {
    return dmdStreamUrl;
  }

  public void setDmdStreamUrl(@Nullable String dmdStreamUrl) {
    this.dmdStreamUrl = dmdStreamUrl;
  }

  /**
   * @return true if the DMD is not streamed to the Studio server
   */
  public boolean isDmdStreamUrlInvalid() {
    return dmdStreamUrlInvalid;
  }

  public void setDmdStreamUrlInvalid(boolean dmdStreamUrlInvalid) {
    this.dmdStreamUrlInvalid = dmdStreamUrlInvalid;
  }
}
