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
import java.nio.file.Files;
import java.util.zip.ZipInputStream;

/**
 * Reads the Serum version of a .cRZ file, only the first bytes of the file are read and decompressed.
 * <p>
 * Format: a zip file with one entry, the .cROM file (little endian): the ROM name (64 bytes) and the size of the header
 * (4 bytes), which tells the Serum version.
 */
public final class CRZFile {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final int NAME_LENGTH = 64;
  /** the header has 10 to 13 numbers for Serum v1 and at least 14 for v2, the upper limit only detects damaged files */
  private static final int MIN_HEADER_SIZE = 10 * Integer.BYTES;
  private static final int MIN_HEADER_SIZE_V2 = 14 * Integer.BYTES;
  private static final int MAX_HEADER_SIZE = 256 * Integer.BYTES;

  private CRZFile() {
  }

  /**
   * @return {@link CROMcFile#SERUM_V1}, {@link CROMcFile#SERUM_V2} or {@link CROMcFile#SERUM_UNKNOWN} for a damaged file
   */
  public static int readSerumVersion(@NonNull File file) {
    try (InputStream fileIn = new BufferedInputStream(Files.newInputStream(file.toPath()), 1024);
         ZipInputStream zip = new ZipInputStream(fileIn)) {
      if (zip.getNextEntry() == null) {
        return CROMcFile.SERUM_UNKNOWN;
      }
      DataInputStream in = new DataInputStream(zip);
      in.readFully(new byte[NAME_LENGTH]);
      int headerSize = Integer.reverseBytes(in.readInt());
      if (headerSize < MIN_HEADER_SIZE || headerSize > MAX_HEADER_SIZE) {
        return CROMcFile.SERUM_UNKNOWN;
      }
      return headerSize >= MIN_HEADER_SIZE_V2 ? CROMcFile.SERUM_V2 : CROMcFile.SERUM_V1;
    }
    catch (IOException | IllegalArgumentException e) {
      LOG.warn("Failed to read the Serum version of \"{}\": {}", file.getAbsolutePath(), e.getMessage());
      return CROMcFile.SERUM_UNKNOWN;
    }
  }
}
