package de.mephisto.vpin.server.components.facades;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The strings of the version resource of a DLL. They are read from the file, so that this works on all platforms. The
 * product version is more precise than the numeric file version, e.g. "2.2.0-BETA2" or "3.6.0.1227.ecd032e".
 */
record DllVersionInfo(@Nullable String productName, @Nullable String productVersion) {
  private final static Logger LOG = LoggerFactory.getLogger(DllVersionInfo.class);

  private final static int MAX_VALUE_LENGTH = 512;

  private final static Map<String, CachedResult> cache = new ConcurrentHashMap<>();

  private record CachedResult(long length, long lastModified, DllVersionInfo info) {
  }

  /**
   * @return null if the file does not exist or can't be read
   */
  @Nullable
  static DllVersionInfo read(@NonNull File dll) {
    if (!dll.isFile()) {
      return null;
    }
    long length = dll.length();
    long lastModified = dll.lastModified();
    CachedResult cached = cache.get(dll.getAbsolutePath());
    if (cached != null && cached.length() == length && cached.lastModified() == lastModified) {
      return cached.info();
    }
    try {
      byte[] data = Files.readAllBytes(dll.toPath());
      DllVersionInfo info = new DllVersionInfo(readString(data, "ProductName"), readString(data, "ProductVersion"));
      cache.put(dll.getAbsolutePath(), new CachedResult(length, lastModified, info));
      LOG.info("Detected version {} of {}", info.productVersion(), dll.getAbsolutePath());
      return info;
    }
    catch (IOException e) {
      LOG.warn("Failed to read the version of {}: {}", dll.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  /**
   * Reads a "String" structure: length, value length and type (16 bit each), the key and, 32 bit aligned, the value.
   * The last one is used: the version resource is located behind the code, which may contain other embedded DLLs.
   */
  @Nullable
  private static String readString(byte @NonNull [] data, @NonNull String key) {
    byte[] pattern = ("\u0001" + key + "\0").getBytes(StandardCharsets.UTF_16LE);
    for (int i = data.length - pattern.length; i >= 4; i--) {
      if (data[i] != 1 || !Arrays.equals(data, i, i + pattern.length, pattern, 0, pattern.length)) {
        continue;
      }
      int start = i + pattern.length;
      // the structure starts 32 bit aligned, 4 bytes before the type
      start += (4 - (start - (i - 4)) % 4) % 4;
      int end = start;
      while (end + 1 < data.length && end - start < MAX_VALUE_LENGTH && (data[end] != 0 || data[end + 1] != 0)) {
        end += 2;
      }
      String value = start < end ? new String(data, start, end - start, StandardCharsets.UTF_16LE).trim() : "";
      return value.isEmpty() ? null : value;
    }
    return null;
  }
}
