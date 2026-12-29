package de.mephisto.vpin.server.altcolor;

import de.mephisto.vpin.server.util.ServerMessages;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.zip.GZIPInputStream;

/**
 * The content of a PIN2DMD .pac file: a container with the .pal file and optionally the .vni file, which are
 * compressed and encrypted. VPX 10.9 only reads the unpacked files.
 * <p>
 * Format (big endian): "PAC ", version (1 byte), then the chunks: type (2 bytes), length (4 bytes), data. The data is
 * a gzip stream encrypted with AES-128/CBC, the key is also the initialization vector.
 *
 * @param pal the .pal file
 * @param vni the .vni file, null if the colorization only has palettes
 */
public record PacFile(byte @NonNull [] pal, byte @Nullable [] vni) {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * The "vni.key" of the DmdDevice.ini, all .pac files use the same one.
   */
  public static final String KEY = "f0ad135937ffa111c60b24d88ebb2e59";

  private static final byte[] MAGIC = "PAC ".getBytes(StandardCharsets.US_ASCII);
  private static final byte[] VNI_MAGIC = "VPIN".getBytes(StandardCharsets.US_ASCII);
  private static final int BLOCK_SIZE = 16;
  private static final int MAX_UNPACKED_SIZE = 512 * 1024 * 1024;

  private static final int TYPE_PAL = 1;
  private static final int TYPE_VNI = 2;

  /**
   * @throws IOException with a localized message if the file is damaged or can not be decoded
   */
  @NonNull
  public static PacFile read(@NonNull File file) throws IOException {
    ByteBuffer buffer = ByteBuffer.wrap(Files.readAllBytes(file.toPath()));
    if (buffer.remaining() <= MAGIC.length || !startsWith(buffer.array(), MAGIC)) {
      throw invalid(file);
    }
    buffer.position(MAGIC.length);
    int version = Byte.toUnsignedInt(buffer.get());
    if (version > 2) {
      throw new IOException(ServerMessages.msg("altcolor.error.pac_unsupported", file.getName()));
    }

    byte[] pal = null;
    byte[] vni = null;
    while (buffer.hasRemaining()) {
      if (buffer.remaining() < Short.BYTES + Integer.BYTES) {
        throw invalid(file);
      }
      int type = buffer.getShort();
      int length = buffer.getInt();
      if (length <= 0 || length > buffer.remaining() || length % BLOCK_SIZE != 0) {
        throw invalid(file);
      }
      byte[] data = new byte[length];
      buffer.get(data);
      if (type == TYPE_PAL) {
        pal = unpack(file, data, version);
      }
      else if (type == TYPE_VNI) {
        vni = unpack(file, data, version);
      }
    }
    if (pal == null || pal.length == 0) {
      throw invalid(file);
    }
    if (vni != null && !startsWith(vni, VNI_MAGIC)) {
      // the frame sequences of old PIN2DMD versions, no player on the PC reads them
      LOG.info("The animations of \"{}\" have an old format and are left out, only the palettes are used.", file.getAbsolutePath());
      vni = null;
    }
    return new PacFile(pal, vni);
  }

  private static byte[] unpack(@NonNull File file, byte[] data, int version) throws IOException {
    if (version == 2) {
      // the bits of every 32 bit word are stored in reverse order
      ByteBuffer words = ByteBuffer.wrap(data);
      for (int i = 0; i < data.length; i += Integer.BYTES) {
        words.putInt(i, Integer.reverse(words.getInt(i)));
      }
    }

    byte[] compressed;
    try {
      byte[] key = HexFormat.of().parseHex(KEY);
      Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(key));
      compressed = cipher.doFinal(data);
    }
    catch (GeneralSecurityException e) {
      throw new IOException(e);
    }
    if (compressed[0] != (byte) 0x1f || compressed[1] != (byte) 0x8b) {
      // no gzip stream, so it has been encrypted with another key
      throw new IOException(ServerMessages.msg("altcolor.error.pac_unsupported", file.getName()));
    }

    try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
      byte[] result = in.readNBytes(MAX_UNPACKED_SIZE);
      if (in.read() != -1) {
        throw invalid(file);
      }
      return result;
    }
    catch (IOException e) {
      LOG.error("Failed to unpack \"{}\": {}", file.getAbsolutePath(), e.getMessage());
      throw invalid(file);
    }
  }

  private static boolean startsWith(byte[] data, byte[] magic) {
    return data.length >= magic.length && Arrays.equals(data, 0, magic.length, magic, 0, magic.length);
  }

  private static IOException invalid(@NonNull File file) {
    return new IOException(ServerMessages.msg("altcolor.error.pac_invalid", file.getName()));
  }
}
