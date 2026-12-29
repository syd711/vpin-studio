package de.mephisto.vpin.server.altcolor;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.InflaterInputStream;

/**
 * Reads the Serum version of a .cROMc file, only the first bytes of the file are read and decompressed.
 * <p>
 * Format (little endian, libserum SerumData::LoadFromFile): "CROM", format version (2 bytes), size of the content
 * (4 bytes), zlib stream. The content starts with a flag for the byte order (1 byte), the ROM name (64 bytes) and the
 * Serum version (1 byte). The format version does not tell the Serum version.
 */
public final class CROMcFile {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final int SERUM_UNKNOWN = 0;
  /** 64 colors per frame, not played by libserum 3 (VPX 10.9) */
  public static final int SERUM_V1 = 1;
  public static final int SERUM_V2 = 2;

  private static final byte[] MAGIC = "CROM".getBytes(StandardCharsets.US_ASCII);
  /** Older files have another content, newer ones another header and never Serum v1. */
  private static final int MIN_FORMAT_VERSION = 5;
  private static final int MAX_FORMAT_VERSION = 9;
  private static final int SERUM_VERSION_OFFSET = 1 + 64;

  private CROMcFile() {
  }

  /**
   * @return {@link #SERUM_V1}, {@link #SERUM_V2} or {@link #SERUM_UNKNOWN} for a damaged file or an unknown format
   */
  public static int readSerumVersion(@NonNull File file) {
    try (InputStream fileIn = new BufferedInputStream(Files.newInputStream(file.toPath()), 1024)) {
      DataInputStream in = new DataInputStream(fileIn);
      byte[] magic = new byte[MAGIC.length];
      in.readFully(magic);
      int formatVersion = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
      if (!Arrays.equals(MAGIC, magic) || formatVersion < MIN_FORMAT_VERSION || formatVersion > MAX_FORMAT_VERSION) {
        return SERUM_UNKNOWN;
      }
      in.readInt(); // size of the content

      DataInputStream content = new DataInputStream(new InflaterInputStream(in));
      content.readFully(new byte[SERUM_VERSION_OFFSET]);
      int serumVersion = content.readUnsignedByte();
      return serumVersion == SERUM_V1 || serumVersion == SERUM_V2 ? serumVersion : SERUM_UNKNOWN;
    }
    catch (IOException e) {
      LOG.warn("Failed to read the Serum version of \"{}\": {}", file.getAbsolutePath(), e.getMessage());
      return SERUM_UNKNOWN;
    }
  }
}
