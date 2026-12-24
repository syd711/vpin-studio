package de.mephisto.vpin.server.textedit;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;

/**
 * Text of a file together with the encoding it was stored in, so that files which are not UTF-8
 * (e.g. a VPinballX.ini written in the Windows ANSI codepage) can be read and written back unchanged.
 */
public record TextFileContent(String text, Charset charset, boolean bom) {
  private final static Logger LOG = LoggerFactory.getLogger(TextFileContent.class);

  private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
  private static final byte[] UTF16LE_BOM = {(byte) 0xFF, (byte) 0xFE};
  private static final byte[] UTF16BE_BOM = {(byte) 0xFE, (byte) 0xFF};
  public static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
  public static final String CRLF = "\r\n";
  public static final String LF = "\n";

  /**
   * Reads the file as UTF-8, falling back to windows-1252 and finally ISO-8859-1 (which never fails).
   * A UTF-8 BOM is stripped from the text and remembered. UTF-16 (e.g. PinballX.ini) is detected by its BOM.
   */
  public static TextFileContent read(File file) throws IOException {
    return decode(Files.readAllBytes(file.toPath()));
  }

  public static TextFileContent decode(byte[] raw) {
    for (Charset utf16 : List.of(StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE)) {
      byte[] utf16Bom = bomOf(utf16);
      if (startsWith(raw, utf16Bom)) {
        return new TextFileContent(new String(raw, utf16Bom.length, raw.length - utf16Bom.length, utf16), utf16, true);
      }
    }
    boolean bom = startsWith(raw, UTF8_BOM);
    byte[] body = bom ? Arrays.copyOfRange(raw, 3, raw.length) : raw;
    for (Charset cs : List.of(StandardCharsets.UTF_8, WINDOWS_1252)) {
      try {
        CharsetDecoder decoder = cs.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT);
        return new TextFileContent(decoder.decode(ByteBuffer.wrap(body)).toString(), cs, bom);
      }
      catch (CharacterCodingException e) {
        // try next charset
      }
    }
    return new TextFileContent(new String(body, StandardCharsets.ISO_8859_1), StandardCharsets.ISO_8859_1, bom);
  }

  private static boolean startsWith(byte[] raw, byte[] prefix) {
    return raw.length >= prefix.length && Arrays.equals(raw, 0, prefix.length, prefix, 0, prefix.length);
  }

  private static byte[] bomOf(Charset charset) {
    if (StandardCharsets.UTF_8.equals(charset)) {
      return UTF8_BOM;
    }
    if (StandardCharsets.UTF_16LE.equals(charset)) {
      return UTF16LE_BOM;
    }
    return StandardCharsets.UTF_16BE.equals(charset) ? UTF16BE_BOM : new byte[0];
  }

  /**
   * @return "\r\n" when the text uses Windows line separators, "\n" otherwise
   */
  public String lineSeparator() {
    return detectLineSeparator(text, LF);
  }

  /**
   * @return the text with "\n" line separators, as the editor works with it
   */
  public String normalizedText() {
    return normalize(text);
  }

  /**
   * @return the bytes of the text in the charset of this content
   */
  public byte[] bytes() {
    return encode(text, charset, bom);
  }

  public static String detectLineSeparator(@Nullable String text, String defaultSeparator) {
    if (text == null) {
      return defaultSeparator;
    }
    int lf = text.indexOf('\n');
    if (lf < 0) {
      return defaultSeparator;
    }
    return lf > 0 && text.charAt(lf - 1) == '\r' ? CRLF : LF;
  }

  public static String normalize(@Nullable String text) {
    return text == null ? "" : text.replace(CRLF, LF);
  }

  /**
   * @return the text with all line separators replaced by the given one
   */
  public static String withLineSeparator(@Nullable String text, @Nullable String lineSeparator) {
    String normalized = normalize(text);
    return CRLF.equals(lineSeparator) ? normalized.replace(LF, CRLF) : normalized;
  }

  public static byte[] encode(String text, Charset charset, boolean bom) {
    byte[] bytes = text.getBytes(charset);
    byte[] prefix = bom ? bomOf(charset) : new byte[0];
    if (prefix.length == 0) {
      return bytes;
    }
    byte[] withBom = Arrays.copyOf(prefix, prefix.length + bytes.length);
    System.arraycopy(bytes, 0, withBom, prefix.length, bytes.length);
    return withBom;
  }

  /**
   * @return the given charset if it can encode the text, UTF-8 otherwise
   */
  public static Charset charsetFor(String text, @Nullable Charset preferred) {
    if (preferred != null && preferred.newEncoder().canEncode(text)) {
      return preferred;
    }
    return StandardCharsets.UTF_8;
  }

  /**
   * Writes the text using the encoding the existing file has. If the file does not exist yet or the
   * new text contains characters that encoding cannot represent, UTF-8 is used.
   */
  public static void write(File file, String text) throws IOException {
    write(file, text, false);
  }

  /**
   * Writes the text using the encoding, BOM and line separator the existing file has, see {@link #write(File, String)}.
   * New files get the line separator of the platform.
   *
   * @param backup keep the previous version as "&lt;name&gt;.bak"
   */
  public static void write(File file, String text, boolean backup) throws IOException {
    Charset charset = StandardCharsets.UTF_8;
    boolean bom = false;
    String lineSeparator = System.lineSeparator();
    if (file.exists()) {
      TextFileContent existing = read(file);
      bom = existing.bom();
      lineSeparator = existing.lineSeparator();
      if (!existing.text().contains(LF)) {
        // single line file: keep what the new text has, or use the platform separator
        lineSeparator = detectLineSeparator(text, System.lineSeparator());
      }
      charset = charsetFor(text, existing.charset());
    }
    writeBytes(file, encode(withLineSeparator(text, lineSeparator), charset, bom), backup);
  }

  /**
   * Writes the bytes to a temporary file next to the target and moves it over the target, so that the target is never
   * left half written.
   *
   * @param backup keep the previous version as "&lt;name&gt;.bak" (replaces an older backup)
   */
  public static void writeBytes(File file, byte[] bytes, boolean backup) throws IOException {
    Path target = file.toPath().toAbsolutePath();
    Path folder = target.getParent();
    if (backup && Files.exists(target)) {
      Path bak = folder.resolve(target.getFileName() + ".bak");
      Files.copy(target, bak, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
    }

    Path tmp = Files.createTempFile(folder, "." + target.getFileName(), ".tmp");
    try {
      Files.write(tmp, bytes);
      try {
        Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      }
      catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
      catch (IOException e) {
        // e.g. the target is opened by another program that does not allow it to be replaced: write it in place
        LOG.info("Replacing {} failed ({}), writing it directly", target, e.toString());
        Files.write(target, bytes);
      }
    }
    finally {
      Files.deleteIfExists(tmp);
    }
  }

  /**
   * @return a token that changes whenever the file is written, used to detect concurrent changes
   */
  public static String version(File file) {
    return file.lastModified() + ":" + file.length();
  }
}
