package de.mephisto.vpin.restclient.preferences;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.restclient.vr.VRProfile;

import java.util.ArrayList;
import java.util.List;

public class VRSettings extends JsonSettings {
  private boolean enabled = false;
  private boolean vrEnabled;
  private String activeProfileId = VRProfile.DEFAULT_ID;
  private List<VRProfile> profiles = new ArrayList<>();

  /**
   * @return the profile whose files are used in VR mode, only changed by the server like {@link #getProfiles()}
   */
  public String getActiveProfileId() {
    return activeProfileId;
  }

  public void setActiveProfileId(String activeProfileId) {
    this.activeProfileId = activeProfileId != null ? activeProfileId : VRProfile.DEFAULT_ID;
  }

  /**
   * @return the profiles the user created, without the default profile
   */
  public List<VRProfile> getProfiles() {
    return profiles;
  }

  public void setProfiles(List<VRProfile> profiles) {
    this.profiles = profiles != null ? profiles : new ArrayList<>();
  }

  /**
   * @return the name of the active profile, null if it is the default profile
   */
  @JsonIgnore
  public String getActiveProfileName() {
    return profiles.stream().filter(p -> p.getId().equals(activeProfileId)).map(VRProfile::getName).findFirst().orElse(null);
  }

  public boolean isVrEnabled() {
    return vrEnabled;
  }

  public void setVrEnabled(boolean vrEnabled) {
    this.vrEnabled = vrEnabled;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.VR_SETTINGS;
  }
}
