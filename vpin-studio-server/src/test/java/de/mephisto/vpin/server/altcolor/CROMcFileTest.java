package de.mephisto.vpin.server.altcolor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class CROMcFileTest {

  @TempDir
  Path dir;

  /**
   * The start of a .cROMc file as libserum writes it.
   */
  static byte[] cROMc(int formatVersion, int serumVersion) throws IOException {
    byte[] content = new byte[4096];
    content[0] = 1;
    byte[] rom = "afm_113b".getBytes(StandardCharsets.US_ASCII);
    System.arraycopy(rom, 0, content, 1, rom.length);
    content[65] = (byte) serumVersion;

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN)
        .put("CROM".getBytes(StandardCharsets.US_ASCII)).putShort((short) formatVersion).putInt(content.length).array());
    try (DeflaterOutputStream deflater = new DeflaterOutputStream(out)) {
      deflater.write(content);
    }
    return out.toByteArray();
  }

  private int read(byte[] data) throws IOException {
    File file = Files.write(dir.resolve("rom.cROMc"), data).toFile();
    return CROMcFile.readSerumVersion(file);
  }

  @Test
  void serumVersionIsIndependentOfTheFormatVersion() throws Exception {
    for (int formatVersion : new int[]{5, 7, 8, 9}) {
      assertEquals(CROMcFile.SERUM_V1, read(cROMc(formatVersion, 1)));
      assertEquals(CROMcFile.SERUM_V2, read(cROMc(formatVersion, 2)));
    }
  }

  @Test
  void otherFormatsAreUnknown() throws Exception {
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(cROMc(4, 1)));
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(cROMc(23, 1)));
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(cROMc(5, 3)));
  }

  @Test
  void damagedFilesAreUnknown() throws Exception {
    byte[] data = cROMc(5, 1);
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(new byte[0]));
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(Arrays.copyOf(data, 5)));
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(Arrays.copyOf(data, 14)));

    byte[] wrongMagic = data.clone();
    wrongMagic[0] = 'X';
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(wrongMagic));

    byte[] noZlib = data.clone();
    Arrays.fill(noZlib, 10, noZlib.length, (byte) 0xFF);
    assertEquals(CROMcFile.SERUM_UNKNOWN, read(noZlib));

    assertEquals(CROMcFile.SERUM_UNKNOWN, CROMcFile.readSerumVersion(dir.resolve("missing.cROMc").toFile()));
  }
}
