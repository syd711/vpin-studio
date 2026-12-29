package de.mephisto.vpin.restclient.validation;

import org.jspecify.annotations.Nullable;

/**
 * What the ALT sound processor of VPX and VPinMAME does because of an invalid CSV line, first option of
 * {@link GameValidationCode#CODE_ALT_SOUND_INVALID_ROWS}. The other options are the name of the CSV file, the number of
 * the first invalid line, its content and the number of invalid lines.
 */
public enum AltSoundRowIssue {
  /** G-Sound: the unknown sample type can crash VPX */
  UNKNOWN_TYPE,
  /** G-Sound: the samples after the line are not loaded */
  ROWS_IGNORED,
  /** AltSound: no sample of the package is played */
  PACK_IGNORED;

  @Nullable
  public static AltSoundRowIssue fromOption(@Nullable String option) {
    for (AltSoundRowIssue issue : values()) {
      if (issue.name().equals(option)) {
        return issue;
      }
    }
    return null;
  }
}
