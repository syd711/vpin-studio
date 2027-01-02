package de.mephisto.vpin.restclient.directb2s;

/**
 * The result of placing the DMD on the DMD image of a backglass for the B2S plugin of VPX 10.9.
 */
public enum ScoreViewDmdResult {
  PLACED,
  /** placed, but no DMD area was detected: the DMD is centered on the image and the position should be checked */
  PLACED_CENTERED,
  /** nothing to do: no DMD image, a DMD has been placed already, score displays (games without DMD), a .B2SPro file or a table
   * whose ScoreView is drawn by the Nixie plugin */
  SKIPPED,
  FAILED;

  public boolean isPlaced() {
    return this == PLACED || this == PLACED_CENTERED;
  }
}
