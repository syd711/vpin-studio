package de.mephisto.vpin.restclient.fp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;

/**
 * Only used if a table is started by VPin Studio, the launch script of PinUP Popper has its own handling.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class FuturePinballSettings extends JsonSettings {

  public enum DmdExtMode {
    /**
     * dmdext is never started
     */
    OFF,
    /**
     * dmdext is started for all tables that are not excluded
     */
    ALL,
    /**
     * dmdext is only started for the tables it is enabled for
     */
    SELECTED
  }

  private DmdExtMode dmdExtMode = DmdExtMode.OFF;

  public DmdExtMode getDmdExtMode() {
    return dmdExtMode;
  }

  public void setDmdExtMode(DmdExtMode dmdExtMode) {
    this.dmdExtMode = dmdExtMode != null ? dmdExtMode : DmdExtMode.OFF;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.FUTURE_PINBALL_SETTINGS;
  }
}
