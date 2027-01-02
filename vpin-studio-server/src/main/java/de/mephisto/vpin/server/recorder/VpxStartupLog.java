package de.mephisto.vpin.server.recorder;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Follows the vpinball.log to find out when VPX has loaded a table: it logs "Startup done" once the first frame of the
 * table is shown (vpinball {@code Player::Player}), e.g.
 * {@code 2026-12-25 10:15:30.123 INFO  [1234] [Player::Player@473] Startup done}. The log is only cleared on the start of
 * VPX if this is enabled in its settings, so everything that exists when this object is created is skipped: create it
 * right before the launch. The times of the lines are not used, as the clock of the cabinet may be set back between two launches.
 */
class VpxStartupLog {
  private final static Logger LOG = LoggerFactory.getLogger(VpxStartupLog.class);

  enum State {
    /** nothing has been logged since the launch */
    noLog,
    loading,
    loaded
  }

  private static final String STARTUP_DONE = "] Startup done";
  private static final int MAX_READ_BYTES = 1024 * 1024;
  /** the first line starts with its time, so this is enough to recognize a log that has been written from the beginning again */
  private static final int HEAD_BYTES = 64;

  private final List<File> files;
  private final Map<File, Long> positions = new HashMap<>();
  private final Map<File, byte[]> heads = new HashMap<>();
  private State state = State.noLog;

  VpxStartupLog(@NonNull List<File> files) {
    this.files = files;
    for (File file : files) {
      if (file.isFile()) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
          long length = in.length();
          heads.put(file, readHead(in, (int) Math.min(length, HEAD_BYTES)));
          positions.put(file, length);
        }
        catch (IOException e) {
          LOG.warn("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage());
          // better no result than the one of the previous table
          positions.put(file, file.length());
        }
      }
    }
  }

  /**
   * Reads the lines that have been added since the last call.
   */
  @NonNull
  State read() {
    for (File file : files) {
      if (file.isFile() && !State.loaded.equals(state)) {
        try {
          read(file);
        }
        catch (IOException e) {
          LOG.debug("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage());
        }
      }
    }
    return state;
  }

  private void read(@NonNull File file) throws IOException {
    try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
      long length = in.length();
      long position = positions.getOrDefault(file, 0L);
      if (position > length || isRewritten(file, in, length)) {
        // cleared by VPX
        position = 0;
        heads.remove(file);
      }
      in.seek(position);
      byte[] bytes = new byte[(int) Math.min(length - position, MAX_READ_BYTES)];
      in.readFully(bytes);
      String text = new String(bytes, StandardCharsets.ISO_8859_1);
      int end = text.lastIndexOf('\n') + 1;
      if (end == 0 && bytes.length == MAX_READ_BYTES) {
        end = bytes.length;
      }
      // an incomplete last line is read again with the next call
      positions.put(file, position + end);
      text.substring(0, end).lines().forEach(this::readLine);
    }
  }

  /**
   * The new log can already be longer than the old one, so the size alone is not enough.
   */
  private boolean isRewritten(@NonNull File file, @NonNull RandomAccessFile in, long length) throws IOException {
    byte[] head = heads.get(file);
    return head != null && (length < head.length || !Arrays.equals(head, readHead(in, head.length)));
  }

  private static byte[] readHead(@NonNull RandomAccessFile in, int length) throws IOException {
    byte[] head = new byte[length];
    in.seek(0);
    in.readFully(head);
    return head;
  }

  private void readLine(@NonNull String line) {
    if (line.isEmpty() || !Character.isDigit(line.charAt(0))) {
      return;
    }
    if (line.stripTrailing().endsWith(STARTUP_DONE)) {
      state = State.loaded;
    }
    else if (State.noLog.equals(state)) {
      state = State.loading;
    }
  }
}
