package de.mephisto.vpin.connectors.wovp.patcher;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Finds the log files written by the telemetry script (wovp_script.vbs) of patched tables.
 */
public class WovpTelemetryLog {
  /** Same folder as "WoVP_LogDir" in wovp_script.vbs. */
  public static final File LOG_FOLDER = new File("C:\\vpin_logs");

  private WovpTelemetryLog() {
  }

  /**
   * The script creates one "WoVP_&lt;rom&gt;_&lt;timestamp&gt;.log" per table launch and appends to it while the table
   * is played, so the log of the active game is the latest one written since the game has been started.
   *
   * @return null if the active game has not written a log, e.g. because the table is not patched.
   */
  @Nullable
  public static File find(@NonNull File logFolder, @NonNull Instant gameStarted) {
    File[] files = logFolder.listFiles((dir, name) -> name.startsWith("WoVP_") && name.endsWith(".log"));
    if (files == null) {
      return null;
    }
    return Arrays.stream(files)
        .filter(f -> f.lastModified() >= gameStarted.toEpochMilli())
        .max(Comparator.comparingLong(File::lastModified))
        .orElse(null);
  }
}
