package de.mephisto.vpin.server.pinvol;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The releases of PinVol (Ltek): no GitHub releases, but "PinVol-Ltek-&lt;version&gt;.zip" files of a branch. They contain
 * PinVol and the PinVolLink plugin of VPX. The only checksum is the one of git.
 */
public class PinVolReleases {
  public static final String URL = "https://api.github.com/repos/Ltek/PinVol/contents/?ref=release-files";

  private static final Pattern ARCHIVE = Pattern.compile("PinVol-Ltek-(\\d+(?:\\.\\d+){1,3})\\.zip");

  /**
   * @param gitSha the hash of the git blob, see {@link #gitSha(byte[])}
   */
  public record Release(@NonNull String version, @NonNull String zipUrl, @NonNull String gitSha) {
  }

  private PinVolReleases() {
  }

  /**
   * @param files the files of the branch, as listed by the GitHub API
   * @return the newest release, null if there is none
   */
  @Nullable
  public static Release findLatest(@NonNull JsonNode files) {
    Release latest = null;
    for (JsonNode file : files) {
      Matcher matcher = ARCHIVE.matcher(file.path("name").asString(""));
      String url = file.path("download_url").asString("");
      String sha = file.path("sha").asString("");
      if (matcher.matches() && !url.isEmpty() && !sha.isEmpty()
          && (latest == null || compareVersions(matcher.group(1), latest.version()) > 0)) {
        latest = new Release(matcher.group(1), url, sha);
      }
    }
    return latest;
  }

  /**
   * Compares all four parts: there are several releases per day.
   */
  public static int compareVersions(@NonNull String a, @NonNull String b) {
    String[] left = a.split("\\.");
    String[] right = b.split("\\.");
    for (int i = 0; i < Math.max(left.length, right.length); i++) {
      int result = Integer.compare(i < left.length ? Integer.parseInt(left[i]) : 0, i < right.length ? Integer.parseInt(right[i]) : 0);
      if (result != 0) {
        return result;
      }
    }
    return 0;
  }

  @NonNull
  public static String gitSha(byte @NonNull [] data) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-1");
      digest.update(("blob " + data.length + "\0").getBytes(StandardCharsets.US_ASCII));
      return HexFormat.of().formatHex(digest.digest(data));
    }
    catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
