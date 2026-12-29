package de.mephisto.vpin.server.altcolor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class PacFileTest {
  static final byte[] PAL = {2, 0, 1, 0, 0, 0, 1, 0, 9, 8, 7};
  static final byte[] VNI = "VPIN animations".getBytes(StandardCharsets.US_ASCII);

  @TempDir
  Path dir;

  @Test
  void palAndVni() throws Exception {
    for (int version : new int[]{1, 2}) {
      PacFile content = PacFile.read(write(create(version, PacFile.KEY, PAL, VNI)));
      assertThat(content.pal()).isEqualTo(PAL);
      assertThat(content.vni()).isEqualTo(VNI);
    }
  }

  @Test
  void palettesOnly() throws Exception {
    assertThat(PacFile.read(write(create(1, PacFile.KEY, PAL, null))).vni()).isNull();
    // the animations of old files are no .vni file
    PacFile old = PacFile.read(write(create(1, PacFile.KEY, PAL, "FSQ 123".getBytes(StandardCharsets.US_ASCII))));
    assertThat(old.pal()).isEqualTo(PAL);
    assertThat(old.vni()).isNull();
  }

  @Test
  void damagedFiles() throws Exception {
    byte[] data = create(1, PacFile.KEY, PAL, VNI);
    for (int length = 0; length < data.length; length++) {
      // the file without the last chunk is valid
      if (length != 5 + 6 + ByteBuffer.wrap(data).getInt(7)) {
        File file = write(Arrays.copyOf(data, length));
        assertThatThrownBy(() -> PacFile.read(file)).isInstanceOf(IOException.class);
      }
    }
    assertThatThrownBy(() -> PacFile.read(write("no pac file at all".getBytes(StandardCharsets.US_ASCII)))).isInstanceOf(IOException.class)
        .hasMessageContaining("test.pac");
  }

  @Test
  void otherKeyOrVersion() throws Exception {
    assertThatThrownBy(() -> PacFile.read(write(create(1, "00000000000000000000000000000000", PAL, VNI)))).isInstanceOf(IOException.class);
    assertThatThrownBy(() -> PacFile.read(write(create(3, PacFile.KEY, PAL, VNI)))).isInstanceOf(IOException.class);
  }

  private File write(byte[] data) throws IOException {
    return Files.write(dir.resolve("test.pac"), data).toFile();
  }

  static byte[] create(int version, String key, byte[] pal, byte[] vni) throws Exception {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(bytes);
    out.writeBytes("PAC ");
    out.write(version);
    writeChunk(out, 1, version, key, pal);
    if (vni != null) {
      writeChunk(out, 2, version, key, vni);
    }
    return bytes.toByteArray();
  }

  private static void writeChunk(DataOutputStream out, int type, int version, String key, byte[] data) throws Exception {
    ByteArrayOutputStream zipped = new ByteArrayOutputStream();
    try (GZIPOutputStream gzip = new GZIPOutputStream(zipped)) {
      gzip.write(data);
    }
    byte[] padded = Arrays.copyOf(zipped.toByteArray(), (zipped.size() + 15) / 16 * 16);
    byte[] keyBytes = HexFormat.of().parseHex(key);
    Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new IvParameterSpec(keyBytes));
    byte[] encrypted = cipher.doFinal(padded);
    if (version == 2) {
      ByteBuffer words = ByteBuffer.wrap(encrypted);
      for (int i = 0; i < encrypted.length; i += 4) {
        words.putInt(i, Integer.reverse(words.getInt(i)));
      }
    }
    out.writeShort(type);
    out.writeInt(encrypted.length);
    out.write(encrypted);
  }
}
