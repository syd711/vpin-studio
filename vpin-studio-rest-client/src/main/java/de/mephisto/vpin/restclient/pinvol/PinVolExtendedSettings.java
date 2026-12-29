package de.mephisto.vpin.restclient.pinvol;

/**
 * The additional settings of PinVol (Ltek), stored in its PinVolExtras.ini. The initial values are the defaults of PinVol.
 */
public class PinVolExtendedSettings {
  public static final int MAX_FADE_MS = 3000;

  /** 0 = no fade */
  private int fadeMs = 400;
  private boolean nightSchedule;
  /** HH:mm */
  private String nightFrom = "22:00";
  /** HH:mm, may be on the next day */
  private String nightTo = "08:00";
  /** sets the volume of tables without an own one by measuring them */
  private boolean measureNewTables;

  public int getFadeMs() {
    return fadeMs;
  }

  public void setFadeMs(int fadeMs) {
    this.fadeMs = fadeMs;
  }

  public boolean isNightSchedule() {
    return nightSchedule;
  }

  public void setNightSchedule(boolean nightSchedule) {
    this.nightSchedule = nightSchedule;
  }

  public String getNightFrom() {
    return nightFrom;
  }

  public void setNightFrom(String nightFrom) {
    this.nightFrom = nightFrom;
  }

  public String getNightTo() {
    return nightTo;
  }

  public void setNightTo(String nightTo) {
    this.nightTo = nightTo;
  }

  public boolean isMeasureNewTables() {
    return measureNewTables;
  }

  public void setMeasureNewTables(boolean measureNewTables) {
    this.measureNewTables = measureNewTables;
  }
}
