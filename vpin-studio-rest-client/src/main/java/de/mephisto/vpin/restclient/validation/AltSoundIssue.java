package de.mephisto.vpin.restclient.validation;

import org.jspecify.annotations.Nullable;

/**
 * Why the AltSound plugin of VPX 10.9 does not play an installed pack, the first option of
 * {@link GameValidationCode#CODE_ALT_SOUND_VPX109_UNUSED}. The second option is the folder it is about.
 */
public enum AltSoundIssue {
  /** the pack is in the altsound folder of VPinMAME, which the plugin does not read */
  SHARED_FOLDER,
  /** the plugin is disabled */
  PLUGIN_DISABLED,
  /** the folder set for the plugin must be named "altsound" */
  FOLDER_NAME;

  /**
   * @return null if the option is unknown (newer server)
   */
  @Nullable
  public static AltSoundIssue fromOption(@Nullable String option) {
    for (AltSoundIssue issue : values()) {
      if (issue.name().equals(option)) {
        return issue;
      }
    }
    return null;
  }
}
