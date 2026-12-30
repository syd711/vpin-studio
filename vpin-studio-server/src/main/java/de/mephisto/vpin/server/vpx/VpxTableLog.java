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
  /** the markers of the player, see player.cpp */
  private static final String PLAYER_START_MARKER = "] Setting up main window";
  /** up to VPX 10.9 build 7482 at least, build 7546 reuses its windows and logs the text above */
  private static final String PLAYER_START_MARKER_OLD = "] Creating main window";
  private static final String PLAYER_SWITCH_MARKER = "] Table switch converted to in-place transition";
  private static final String PLAYER_CLOSED_MARKER = "] Player closed.";
  /** see vpinball {@code Player::SetPlayState}, only logged by VPX 10.8.1 and newer */
  private static final String PAUSED_MARKER = "] Pausing Game";
  private static final String RESUMED_MARKER = "] Unpausing Game";
  /** VPX starts a new file after 5 MB */
  private static final long MAX_BYTES = 6 * 1024 * 1024;

  private final File file;
  private long position;
  private long knownLength;
  private long knownLastModified;
  private boolean changed;
  private boolean started;
  /** the table that is played */
  private String table;
  private String loadedTable;
  /** a table has been loaded, but no player has been started for it yet */
  private boolean loadPending;
  private boolean playerOpen;
  /** VPX has been started with its frontend, that is without a table */
  private boolean frontend;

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
    clearSession();
  }

  /**
   * @return the table file that has been loaded last by the current VPX session, null if there is none, if it has been closed
   * or if VPX has not written the log since the last reset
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
      clearSession();
    }
    if (started) {
      text.substring(Math.max(startIndex, 0)).lines().forEach(this::readLine);
    }
  }

  /**
   * @return true if VPX shows its own frontend: its player is open, but no table is played
   */
  public boolean isFrontendShown() {
    return playerOpen && frontend && table == null;
  }

  /**
   * Like {@link #isFrontendShown()}, but independent of the time the log has been written.
   */
  static boolean isFrontendShown(@NonNull File file) {
    VpxTableLog log = new VpxTableLog(file);
    log.changed = true;
    log.readTable();
    return log.isFrontendShown();
  }

  /**
   * @return if the table VPX is playing is paused, null if this is not logged or if no table is played
   */
  @Nullable
  static Boolean readPaused(@NonNull File file) {
    Boolean paused = null;
    try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
      long length = in.length();
      byte[] bytes = new byte[(int) Math.min(length, MAX_BYTES)];
      in.seek(length - bytes.length);
      in.readFully(bytes);
      for (String line : new String(bytes, StandardCharsets.ISO_8859_1).lines().toList()) {
        if (line.endsWith(PAUSED_MARKER)) {
          paused = true;
        }
        else if (line.endsWith(RESUMED_MARKER)) {
          paused = false;
        }
        else if (line.endsWith(PLAYER_CLOSED_MARKER) || line.contains(START_MARKER)) {
          paused = null;
        }
      }
    }
    catch (IOException e) {
      LOG.debug("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage());
      return null;
    }
    return paused;
  }

  private void clearSession() {
    table = null;
    loadedTable = null;
    loadPending = false;
    playerOpen = false;
    frontend = false;
  }

  private void readLine(@NonNull String line) {
    int index = line.indexOf(LOAD_MARKER);
    if (index >= 0) {
      loadedTable = decode(line.substring(index + LOAD_MARKER.length()).strip().getBytes(StandardCharsets.ISO_8859_1));
      loadPending = true;
      if (!playerOpen) {
        table = loadedTable;
      }
      // else the frontend of VPX loads the table while its own player is still open
    }
    else if (line.endsWith(PLAYER_START_MARKER) || line.endsWith(PLAYER_START_MARKER_OLD)) {
      if (loadedTable == null) {
        frontend = true;
      }
      // the player of the frontend has no table, the editor plays the loaded table again
      table = loadPending || !frontend ? loadedTable : null;
      loadPending = false;
      playerOpen = true;
    }
    else if (line.endsWith(PLAYER_SWITCH_MARKER)) {
      // the player stays open: it either starts the loaded table or returns to the frontend
      if (loadPending) {
        table = loadedTable;
        loadPending = false;
      }
      else if (frontend) {
        table = null;
      }
    }
    else if (line.endsWith(PLAYER_CLOSED_MARKER)) {
      table = null;
      playerOpen = false;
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
