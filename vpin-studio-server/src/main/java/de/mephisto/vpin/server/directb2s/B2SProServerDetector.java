package de.mephisto.vpin.server.directb2s;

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
 * The B2S Pro server (github.com/KWildman69/B2S-Pro) uses the same file names as the standard B2S server, both are only
 * distinguished by their file description. Only the B2S Pro server loads .B2SPro files.
 */
public class B2SProServerDetector {
  private final static Logger LOG = LoggerFactory.getLogger(B2SProServerDetector.class);

  private final static String SERVER_DLL = "B2SBackglassServer.dll";

  /**
   * Part of the file description
   */
  private final static byte[] B2S_PRO_MARKER = "Display B2S Pro".getBytes(StandardCharsets.UTF_16LE);

  private final static Map<String, CachedResult> cache = new ConcurrentHashMap<>();

  private record CachedResult(long length, long lastModified, boolean b2sPro) {
  }

  /**
   * @return true if the folder contains a B2S server that is not the B2S Pro server
   */
  public static boolean isStandardServer(@Nullable File serverFolder) {
    return serverFolder != null && new File(serverFolder, SERVER_DLL).isFile() && !isB2SProServer(serverFolder);
  }

  public static boolean isB2SProServer(@Nullable File serverFolder) {
    File dll = serverFolder != null ? new File(serverFolder, SERVER_DLL) : null;
    if (dll == null || !dll.isFile()) {
      return false;
    }
    CachedResult cached = cache.get(dll.getAbsolutePath());
    if (cached != null && cached.length() == dll.length() && cached.lastModified() == dll.lastModified()) {
      return cached.b2sPro();
    }
    try {
      CachedResult result = new CachedResult(dll.length(), dll.lastModified(), contains(Files.readAllBytes(dll.toPath()), B2S_PRO_MARKER));
      cache.put(dll.getAbsolutePath(), result);
      LOG.info("Detected {} in {}", result.b2sPro() ? "B2S Pro server" : "standard B2S server", serverFolder.getAbsolutePath());
      return result.b2sPro();
    }
    catch (IOException e) {
      LOG.warn("Failed to check the type of the B2S server {}: {}", dll.getAbsolutePath(), e.getMessage());
      return cached != null && cached.b2sPro();
    }
  }

  private static boolean contains(byte @NonNull [] data, byte @NonNull [] pattern) {
    for (int i = 0; i <= data.length - pattern.length; i++) {
      if (Arrays.equals(data, i, i + pattern.length, pattern, 0, pattern.length)) {
        return true;
      }
    }
    return false;
  }
}
