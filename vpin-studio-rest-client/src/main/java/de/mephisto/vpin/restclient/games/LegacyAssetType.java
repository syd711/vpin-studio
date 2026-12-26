package de.mephisto.vpin.restclient.games;

import org.jspecify.annotations.Nullable;

/**
 * The files of a VPX 10.8 installation that VPX 10.9 only finds in the folder of the table, see {@link LegacyAsset}.
 */
public enum LegacyAssetType {
  ROM,
  NVRAM,
  CFG,
  SAMPLES,
  ALT_SOUND,
  ALT_COLOR,
  PUP_PACK,
  MUSIC,
  /** frontend media, one asset per screen */
  MEDIA;

  /**
   * @return null if the option is unknown (newer server)
   */
  @Nullable
  public static LegacyAssetType fromOption(@Nullable String option) {
    for (LegacyAssetType type : values()) {
      if (type.name().equals(option)) {
        return type;
      }
    }
    return null;
  }
}
