package de.mephisto.vpin.server.vpx;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Reads from the vpinball.log which table VPX has loaded last (vpinball {@code PinTable::LoadGameFromFilename}), e.g.
 * {@code 2026-12-25 10:15:30.123 INFO  [Main] [PinTable::LoadGameFromFilename@1498] LoadGameFromFilename C:/Tables/X.vpx}.
 */
public class VpxTableLog {
  private final static Logger LOG = LoggerFactory.getLogger(VpxTableLog.class);

  private static final String START_MARKER = "] Starting VPX - ";
  private static final String LOAD_MARKER = "] LoadGameFromFilename ";
  /** VPX starts a new file after 5 MB */
  private static final long MAX_BYTES = 6 * 1024 * 1024;

  private final File file;
  private long position;
  private long knownLength;
  private long knownLastModified;
  private boolean changed;
  private boolean started;
  private String table;

  public VpxTableLog(@NonNull File file) {
    this.file = file;
    reset();
  }

  /**
   * Must be called while VPX is not running: a log that has not been written since then belongs to an older session.
   */
  public void reset() {
    knownLength = file.length();
    knownLastModified = file.lastModified();
    position = 0;
    changed = false;
    started = false;
    table = null;
  }

  /**
   * @return the table file that has been loaded last by the current VPX session, null if there is none or VPX has not
   * written the log since the last reset
   */
  @Nullable
  public String readTable() {
    long length = file.length();
    if (!changed && length == knownLength && file.lastModified() == knownLastModified) {
      return null;
    }
    changed = true;
    if (length < position) {
      //cleared by VPX
      position = 0;
    }
    if (length > position) {
      try {
        read(length);
      }
      catch (IOException e) {
        LOG.debug("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage());
      }
    }
    return table;
  }

  private void read(long length) throws IOException {
    long start = Math.max(position, length - MAX_BYTES);
    byte[] bytes = new byte[(int) (length - start)];
    try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
      in.seek(start);
      in.readFully(bytes);
    }
    int end = bytes.length;
    while (end > 0 && bytes[end - 1] != '\n') {
      end--;
    }
    // an incomplete last line is read again with the next call
    position = start + end;

    // single byte charset: finds the lines without decoding errors, the path is decoded below
    String text = new String(bytes, 0, end, StandardCharsets.ISO_8859_1);
    // the log contains older sessions too, unless it is cleared on every start
    int startIndex = text.lastIndexOf(START_MARKER);
    if (startIndex >= 0) {
      started = true;
      table = null;
    }
    int index = text.lastIndexOf(LOAD_MARKER);
    if (started && index > startIndex) {
      int from = index + LOAD_MARKER.length();
      int to = text.indexOf('\n', from);
      table = decode(text.substring(from, to < 0 ? text.length() : to).strip().getBytes(StandardCharsets.ISO_8859_1));
    }
  }

  /**
   * VPX 10.9 writes UTF-8, older versions the encoding of the system.
   */
  @NonNull
  private static String decode(byte @NonNull [] bytes) {
    String utf8 = new String(bytes, StandardCharsets.UTF_8);
    return utf8.indexOf('\uFFFD') < 0 ? utf8 : new String(bytes, Charset.forName(System.getProperty("native.encoding", "windows-1252")));
  }
}
