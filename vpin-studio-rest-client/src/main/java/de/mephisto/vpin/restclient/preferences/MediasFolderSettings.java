package de.mephisto.vpin.restclient.preferences;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;

import java.util.ArrayList;
import java.util.List;

/**
 * Not part of the {@link ServerSettings}: these are always saved as a whole, so a client with an outdated copy would
 * reset the emulators.
 */
public class MediasFolderSettings extends JsonSettings {
  /** The emulators whose frontend media is also copied into the medias folder next to the tables (VPX 10.8.1 layout) */
  private List<Integer> emulatorIds = new ArrayList<>();

  public List<Integer> getEmulatorIds() {
    return emulatorIds;
  }

  public void setEmulatorIds(List<Integer> emulatorIds) {
    this.emulatorIds = emulatorIds != null ? emulatorIds : new ArrayList<>();
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.MEDIAS_FOLDER_SETTINGS;
  }
}
