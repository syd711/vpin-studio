package de.mephisto.vpin.restclient.validation;

import org.jspecify.annotations.Nullable;

/**
 * Why the Serum and VNI plugins of VPX 10.9 do not load an installed colorization, the first option of
 * {@link GameValidationCode#CODE_ALT_COLOR_VPX109_UNUSED}.
 */
public enum AltColorIssue {
  /** the files are in the altcolor folder of VPinMAME, which the plugins do not read, option: the folder */
  SHARED_FOLDER,
  /** the plugin is disabled, option: the plugin id (Serum, VNI) */
  PLUGIN_DISABLED,
  /** the folder must have the name of the ROM alias, options: the folder, the expected name */
  FOLDER_NAME;

  /**
   * @return null if the option is unknown (newer server)
   */
  @Nullable
  public static AltColorIssue fromOption(@Nullable String option) {
    for (AltColorIssue issue : values()) {
      if (issue.name().equals(option)) {
        return issue;
      }
    }
    return null;
  }
}
