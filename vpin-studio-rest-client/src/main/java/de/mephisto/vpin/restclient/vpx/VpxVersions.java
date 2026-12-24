package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares VPX versions of different sources: release tags ("v10.9.0-7468-24fe1d6c7") and file versions ("10.8.1.3788").
 */
public class VpxVersions {
  private static final Pattern MINOR_VERSION = Pattern.compile("^v?(\\d+)\\.(\\d+)(?:\\D.*)?$");

  /** release tags "v10.9.0-7468-24fe1d6c7" and file versions "10.8.0.2051.28dd6c3" */
  private static final Pattern VERSION = Pattern.compile("^v?(\\d+(?:\\.\\d+){1,3})(?:-(\\d+)(?=-|$))?.*$");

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
   * Compares release tags and file versions numerically, including the build number: "10.9.0.7468" equals
   * "v10.9.0-7468-24fe1d6c7".
   *
   * @return null if one of the versions is unknown
   */
  @Nullable
  public static Integer compare(@Nullable String a, @Nullable String b) {
    return compare(a, b, 4);
  }

  @Nullable
  private static Integer compare(@Nullable String a, @Nullable String b, int count) {
    int[] x = parse(a);
    int[] y = parse(b);
    if (x == null || y == null) {
      return null;
    }
    for (int i = 0; i < count; i++) {
      if (x[i] != y[i]) {
        return Integer.compare(x[i], y[i]);
      }
    }
    return 0;
  }

  private static int @Nullable [] parse(@Nullable String version) {
    Matcher matcher = version != null ? VERSION.matcher(version.trim()) : null;
    if (matcher == null || !matcher.matches()) {
      return null;
    }
    int[] result = new int[4];
    try {
      String[] segments = matcher.group(1).split("\\.");
      for (int i = 0; i < segments.length; i++) {
        result[i] = Integer.parseInt(segments[i]);
      }
      if (matcher.group(2) != null && segments.length < 4) {
        result[3] = Integer.parseInt(matcher.group(2));
      }
    }
    catch (NumberFormatException e) {
      return null;
    }
    return result;
  }

  /**
   * The release offered as update: the newest stable one. Pre-releases are only offered to installations that are newer
   * than it, e.g. a release candidate of 10.9 while 10.8 is the stable version.
   *
   * @param installed the installed version, null if unknown
   * @param releases  the releases, the newest first
   */
  @Nullable
  public static <T> T getLatestRelease(@Nullable String installed, @NonNull List<T> releases, @NonNull Function<T, String> tag, @NonNull Predicate<T> preRelease) {
    if (releases.isEmpty()) {
      return null;
    }
    T stable = releases.stream().filter(preRelease.negate()).findFirst().orElse(null);
    if (stable == null) {
      return releases.getFirst();
    }
    // the build number is ignored: a newer build of the stable version is no pre-release of the next one
    Integer c = compare(installed, tag.apply(stable), 3);
    return c != null && c > 0 ? releases.getFirst() : stable;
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
