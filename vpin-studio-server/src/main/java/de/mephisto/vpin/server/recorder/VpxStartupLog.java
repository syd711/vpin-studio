package de.mephisto.vpin.server.recorder;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Follows the vpinball.log to find out when VPX has loaded a table: it logs "Startup done" once the first frame of the
 * table is shown (vpinball {@code Player::Player}). Lines start with the local time, e.g.
 * {@code 2026-12-25 10:15:30.123 INFO  [1234] [Player::Player@473] Startup done}. The log is only cleared on the start of
 * VPX if this is enabled in its settings, so older lines are skipped.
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
  private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
  /** an existing log can be large, the lines since the launch are at its end */
  private static final long MAX_INITIAL_BYTES = 1024 * 1024;

  private final List<File> files;
  private final String launchTime;
  private final Map<File, Long> positions = new HashMap<>();
  private State state = State.noLog;

  VpxStartupLog(@NonNull List<File> files, long launchedAt) {
    this.files = files;
    this.launchTime = TIME_FORMAT.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(launchedAt), ZoneId.systemDefault()));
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
      long position = positions.getOrDefault(file, Math.max(0, length - MAX_INITIAL_BYTES));
      if (position > length) {
        // cleared by VPX
        position = 0;
      }
      in.seek(position);
      byte[] bytes = new byte[(int) Math.min(length - position, MAX_INITIAL_BYTES)];
      in.readFully(bytes);
      String text = new String(bytes, StandardCharsets.ISO_8859_1);
      int end = text.lastIndexOf('\n') + 1;
      if (end == 0 && bytes.length == MAX_INITIAL_BYTES) {
        end = bytes.length;
      }
      // an incomplete last line is read again with the next call
      positions.put(file, position + end);
      text.substring(0, end).lines().forEach(this::readLine);
    }
  }

  private void readLine(@NonNull String line) {
    if (line.length() < launchTime.length() || !Character.isDigit(line.charAt(0)) || line.compareTo(launchTime) < 0) {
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
