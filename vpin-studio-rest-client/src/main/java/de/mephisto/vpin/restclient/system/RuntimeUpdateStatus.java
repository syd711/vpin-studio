package de.mephisto.vpin.restclient.system;

/**
 * Progress of a Java runtime download + staging.
 */
public class RuntimeUpdateStatus {
  public enum State {IDLE, DOWNLOADING, VERIFYING, EXTRACTING, VALIDATING, STAGED, FAILED}

  private State state = State.IDLE;
  private int progress;
  private String distroVersion;
  private String error;

  public RuntimeUpdateStatus() {
  }

  public RuntimeUpdateStatus(State state, int progress, String distroVersion, String error) {
    this.state = state;
    this.progress = progress;
    this.distroVersion = distroVersion;
    this.error = error;
  }

  public State getState() {
    return state;
  }

  public void setState(State state) {
    this.state = state;
  }

  /**
   * 0-100, 100 once the runtime is staged.
   */
  public int getProgress() {
    return progress;
  }

  public void setProgress(int progress) {
    this.progress = progress;
  }

  public String getDistroVersion() {
    return distroVersion;
  }

  public void setDistroVersion(String distroVersion) {
    this.distroVersion = distroVersion;
  }

  public String getError() {
    return error;
  }

  public void setError(String error) {
    this.error = error;
  }

  public boolean isFinished() {
    return state == State.STAGED || state == State.FAILED;
  }
}
