package de.mephisto.vpin.restclient.vpxz;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * State of the installation of a .vpxz file on the mobile device.
 * Only one installation runs at a time, the server keeps the status of the last one.
 */
public class VPXZInstallStatus {

  public enum State {
    IDLE,
    UPLOADING,
    EXTRACTING,
    FINISHED,
    FAILED,
    CANCELLED
  }

  private State state = State.IDLE;
  private String filename;
  /**
   * 0..1, the upload progress
   */
  private double progress;
  /**
   * The error message for {@link State#FAILED}
   */
  private String message;

  public VPXZInstallStatus() {
    //used for JSON serialization
  }

  public VPXZInstallStatus(State state, String filename, double progress, String message) {
    this.state = state;
    this.filename = filename;
    this.progress = progress;
    this.message = message;
  }

  public State getState() {
    return state;
  }

  public void setState(State state) {
    this.state = state;
  }

  public String getFilename() {
    return filename;
  }

  public void setFilename(String filename) {
    this.filename = filename;
  }

  public double getProgress() {
    return progress;
  }

  public void setProgress(double progress) {
    this.progress = progress;
  }

  public String getMessage() {
    return message;
  }

  public void setMessage(String message) {
    this.message = message;
  }

  @JsonIgnore
  public boolean isRunning() {
    return state == State.UPLOADING || state == State.EXTRACTING;
  }

  @Override
  public String toString() {
    return "VPXZInstallStatus[" + state + ", " + filename + ", " + progress + (message != null ? ", " + message : "") + "]";
  }
}
