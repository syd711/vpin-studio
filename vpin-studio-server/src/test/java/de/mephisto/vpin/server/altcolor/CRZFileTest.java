package de.mephisto.vpin.server.altcolor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class CRZFileTest {

  @TempDir
  Path dir;

  /**
   * The start of a .cRZ file with the given number of values in the header.
   */
  static byte[] cRZ(int headerValues) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry("rom.cROM"));
      zip.write(ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN).putInt(64, headerValues * Integer.BYTES).array());
    }
    return out.toByteArray();
  }

  private int read(byte[] data) throws IOException {
    return CRZFile.readSerumVersion(Files.write(dir.resolve("rom.cRZ"), data).toFile());
  }

  @Test
  void headerSizeTellsTheSerumVersion() throws Exception {
    assertEquals(CROMcFile.SERUM_V1, read(cRZ(11)));
    assertEquals(CROMcFile.SERUM_V1, read(cRZ(13)));
    assertEquals(CROMcFile.SERUM_V2, read(cRZ(14)));
    assertEquals(CROMcFile.SERUM_V2, read(cRZ(16)));
    assertEquals(CROMcFile.SERUM_V2, read(cRZ(21)));
  }

  @Test
  void damagedFilesAreUnknown() throws Exception {
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(new byte[0]));
    assertEquals(CROMcFile.SERUM_UNKNOWN, read("no zip".getBytes()));
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(cRZ(0)));
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(cRZ(-5)));
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(cRZ(100000)));
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(Arrays.copyOf(cRZ(16), 50)));
    assertEquals(CROMcFile.SERUM_UNKNOWN, CRZFile.readSerumVersion(dir.resolve("missing.cRZ").toFile()));
  }
}
