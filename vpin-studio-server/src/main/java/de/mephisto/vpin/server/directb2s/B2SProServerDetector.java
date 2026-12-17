package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.components.B2SServerVariant;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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

  private final static byte[] FILE_INFO_SIGNATURE = {(byte) 0xBD, 0x04, (byte) 0xEF, (byte) 0xFE};

  private final static Map<String, CachedResult> cache = new ConcurrentHashMap<>();

  private record CachedResult(long length, long lastModified, ServerInfo info) {
  }

  /**
   * @param fileVersion the file version, e.g. "3.0.18.0", null if unknown
   */
  public record ServerInfo(@NonNull B2SServerVariant variant, @Nullable String fileVersion) {
  }

  /**
   * @return true if the folder contains a B2S server that is not the B2S Pro server
   */
  public static boolean isStandardServer(@Nullable File serverFolder) {
    ServerInfo info = detect(serverFolder);
    return info != null && info.variant() == B2SServerVariant.STANDARD;
  }

  /**
   * @return the B2S server in the given folder, null if there is none
   */
  @Nullable
  public static ServerInfo detect(@Nullable File serverFolder) {
    File dll = serverFolder != null ? new File(serverFolder, SERVER_DLL) : null;
    if (dll == null || !dll.isFile()) {
      return null;
    }
    CachedResult cached = cache.get(dll.getAbsolutePath());
    if (cached != null && cached.length() == dll.length() && cached.lastModified() == dll.lastModified()) {
      return cached.info();
    }
    try {
      byte[] data = Files.readAllBytes(dll.toPath());
      B2SServerVariant variant = indexOf(data, B2S_PRO_MARKER) >= 0 ? B2SServerVariant.PRO : B2SServerVariant.STANDARD;
      ServerInfo info = new ServerInfo(variant, readFileVersion(data));
      cache.put(dll.getAbsolutePath(), new CachedResult(dll.length(), dll.lastModified(), info));
      LOG.info("Detected {} B2S server {} in {}", info.variant(), info.fileVersion(), serverFolder.getAbsolutePath());
      return info;
    }
    catch (IOException e) {
      LOG.warn("Failed to check the type of the B2S server {}: {}", dll.getAbsolutePath(), e.getMessage());
      return cached != null ? cached.info() : null;
    }
  }

  /**
   * Reads the file version of the VS_FIXEDFILEINFO structure: signature, structure version, file version (2x 32 bit)
   */
  @Nullable
  private static String readFileVersion(byte @NonNull [] data) {
    int index = indexOf(data, FILE_INFO_SIGNATURE);
    if (index < 0 || index + 16 > data.length) {
      return null;
    }
    ByteBuffer buffer = ByteBuffer.wrap(data, index + 8, 8).order(ByteOrder.LITTLE_ENDIAN);
    int high = buffer.getInt();
    int low = buffer.getInt();
    return (high >>> 16) + "." + (high & 0xffff) + "." + (low >>> 16) + "." + (low & 0xffff);
  }

  private static int indexOf(byte @NonNull [] data, byte @NonNull [] pattern) {
    for (int i = 0; i <= data.length - pattern.length; i++) {
      if (Arrays.equals(data, i, i + pattern.length, pattern, 0, pattern.length)) {
        return i;
      }
    }
    return -1;
  }
}
