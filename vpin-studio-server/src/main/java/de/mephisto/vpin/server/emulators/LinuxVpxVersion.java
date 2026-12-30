package de.mephisto.vpin.server.emulators;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The version of a VPX executable for Linux. It has no version resource, but the text VPX writes into its log (vpinball
 * {@code VP_VERSION_STRING_FULL_LITERAL}), e.g. "v10.9.0 Beta (Rev. 7546 (3c0fa80d6), linux BGFX 64bits)".
 */
class LinuxVpxVersion {
  private static final Pattern VERSION = Pattern.compile("v(\\d+\\.\\d+\\.\\d+) [ -~]{0,20}\\(Rev\\. (\\d+) \\(");
  private static final String MARKER = "(Rev. ";
  /** builds without a revision, e.g. the ones of 10.8.0 */
  private static final String UNKNOWN_REVISION = "9999";
  private static final byte[] ELF = {0x7F, 'E', 'L', 'F'};

  private static final int BLOCK = 1024 * 1024;
  /** longer than the text, which may be split by the end of a block */
  private static final int OVERLAP = 256;

  private record CachedVersion(long lastModified, long length, @Nullable String version) {
  }

  private static final Map<String, CachedVersion> CACHE = new ConcurrentHashMap<>();

  private LinuxVpxVersion() {
  }

  /**
   * @return e.g. "10.9.0.7546", null if the file is no VPX executable, e.g. a launcher script
   */
  @Nullable
  static String read(@NonNull File exe) throws IOException {
    // the file has more than 20 MB and the version is read for each emulator
    CachedVersion cached = CACHE.get(exe.getAbsolutePath());
    if (cached == null || cached.lastModified() != exe.lastModified() || cached.length() != exe.length()) {
      cached = new CachedVersion(exe.lastModified(), exe.length(), scan(exe));
      CACHE.put(exe.getAbsolutePath(), cached);
    }
    return cached.version();
  }

  @Nullable
  private static String scan(@NonNull File exe) throws IOException {
    try (InputStream in = Files.newInputStream(exe.toPath())) {
      if (!java.util.Arrays.equals(in.readNBytes(ELF.length), ELF)) {
        return null;
      }
      byte[] buffer = new byte[OVERLAP + BLOCK];
      int kept = 0;
      int read;
      while ((read = in.readNBytes(buffer, kept, BLOCK)) > 0) {
        int length = kept + read;
        String text = new String(buffer, 0, length, StandardCharsets.ISO_8859_1);
        if (text.contains(MARKER)) {
          Matcher matcher = VERSION.matcher(text);
          if (matcher.find()) {
            return matcher.group(2).equals(UNKNOWN_REVISION) ? matcher.group(1) : matcher.group(1) + "." + matcher.group(2);
          }
        }
        kept = Math.min(OVERLAP, length);
        System.arraycopy(buffer, length - kept, buffer, 0, kept);
      }
    }
    return null;
  }
}
