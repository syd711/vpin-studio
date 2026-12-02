package de.mephisto.vpin.restclient.games;

/**
 * Progress of the server while it builds the game lists (details + validation) of emulators that are not cached yet.
 * A total of 0 means that no list is being built right now.
 */
public class GamesLoadingProgress {
  private int processed;
  private int total;

  public GamesLoadingProgress() {
  }

  public GamesLoadingProgress(int processed, int total) {
    this.processed = processed;
    this.total = total;
  }

  public int getProcessed() {
    return processed;
  }

  public void setProcessed(int processed) {
    this.processed = processed;
  }

  public int getTotal() {
    return total;
  }

  public void setTotal(int total) {
    this.total = total;
  }
}
