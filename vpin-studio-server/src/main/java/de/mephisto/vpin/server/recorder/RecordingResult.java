package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.recorder.RecordingScreenOptions;
import de.mephisto.vpin.server.games.Game;
import org.apache.commons.lang3.time.DurationFormatUtils;

import java.io.File;

public class RecordingResult {
  private long duration = 0;
  private int exitCode = -1;
  private String fileName;
  private String command;
  private String infoLog;
  private String errorLog;

  private Game game;
  private File recordingTempFile;
  private VPinScreen screen;
  private RecordingScreenOptions recordingScreenOptions;

  /** nothing was captured because VPX shows no window for the screen */
  private boolean skipped;
  /** the emulator was gone at the end of the recording, so the video shows the desktop */
  private boolean emulatorExited;

  public boolean isSkipped() {
    return skipped;
  }

  public void setSkipped(boolean skipped) {
    this.skipped = skipped;
  }

  public boolean isEmulatorExited() {
    return emulatorExited;
  }

  public void setEmulatorExited(boolean emulatorExited) {
    this.emulatorExited = emulatorExited;
  }

  public Game getGame() {
    return game;
  }

  public void setGame(Game game) {
    this.game = game;
  }

  public File getRecordingTempFile() {
    return recordingTempFile;
  }

  public void setRecordingTempFile(File recordingTempFile) {
    this.recordingTempFile = recordingTempFile;
  }

  public VPinScreen getScreen() {
    return screen;
  }

  public void setScreen(VPinScreen screen) {
    this.screen = screen;
  }

  public RecordingScreenOptions getRecordingScreenOptions() {
    return recordingScreenOptions;
  }

  public void setRecordingScreenOptions(RecordingScreenOptions recordingScreenOptions) {
    this.recordingScreenOptions = recordingScreenOptions;
  }

  public String getInfoLog() {
    return infoLog;
  }

  public void setInfoLog(String infoLog) {
    this.infoLog = infoLog;
  }

  public String getErrorLog() {
    return errorLog;
  }

  public void setErrorLog(String errorLog) {
    this.errorLog = errorLog;
  }

  public String getCommand() {
    return command;
  }

  public void setCommand(String command) {
    this.command = command;
  }

  public String getFileName() {
    return fileName;
  }

  public void setFileName(String fileName) {
    this.fileName = fileName;
  }

  public long getDuration() {
    return duration;
  }

  public void setDuration(long duration) {
    this.duration = duration;
  }

  /**
   * @return the exit code of the last ffmpeg run, -1 if ffmpeg has not been executed
   */
  public int getExitCode() {
    return exitCode;
  }

  public void setExitCode(int exitCode) {
    this.exitCode = exitCode;
  }

  @Override
  public String toString() {
    return "Recording of \"" + fileName + "\", exit code " + exitCode + ", duration: " + DurationFormatUtils.formatDuration(duration, "HH 'hours', mm 'minutes', ss 'seconds'");
  }
}
