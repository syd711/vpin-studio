package de.mephisto.vpin.restclient.vps;

/**
 * Progress of the running VPS database download.
 */
public class VpsDownloadProgress {

  private boolean active;
  /**
   * Bytes downloaded so far
   */
  private long done;
  /**
   * Size of the database file, -1 when unknown
   */
  private long total = -1;

  public boolean isActive() {
    return active;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  public long getDone() {
    return done;
  }

  public void setDone(long done) {
    this.done = done;
  }

  public long getTotal() {
    return total;
  }

  public void setTotal(long total) {
    this.total = total;
  }
}
