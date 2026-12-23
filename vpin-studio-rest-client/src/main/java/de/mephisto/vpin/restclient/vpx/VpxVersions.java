package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares VPX versions of different sources: release tags ("v10.9.0-7468-24fe1d6c7") and file versions ("10.8.1.3788").
 */
public class VpxVersions {
  private static final Pattern MINOR_VERSION = Pattern.compile("^v?(\\d+)\\.(\\d+)(?:\\D.*)?$");

  private VpxVersions() {
  }

  /**
   * @return the major and minor version, e.g. "10.9", null if the version is unknown
   */
  @Nullable
  public static String getMinorVersion(@Nullable String version) {
    if (version == null) {
      return null;
    }
    Matcher matcher = MINOR_VERSION.matcher(version.trim());
    return matcher.matches() ? matcher.group(1) + "." + matcher.group(2) : null;
  }

  /**
   * @return true for VPX 10.9 and newer, the versions that are configured through plugins; false if unknown
   */
  public static boolean isVpx109(@Nullable String version) {
    String minorVersion = getMinorVersion(version);
    if (minorVersion == null) {
      return false;
    }
    String[] segments = minorVersion.split("\\.");
    int major = Integer.parseInt(segments[0]);
    return major > 10 || (major == 10 && Integer.parseInt(segments[1]) >= 9);
  }

  /**
   * @return true if both versions are known and belong to different minor versions, e.g. 10.8.1 and 10.9.0
   */
  public static boolean isMinorVersionChange(@Nullable String installed, @Nullable String release) {
    String a = getMinorVersion(installed);
    String b = getMinorVersion(release);
    return a != null && b != null && !a.equals(b);
  }
}
