package de.mephisto.vpin.restclient.directb2s;

/**
 * The result of placing the DMD on the DMD image of a backglass for the B2S plugin of VPX 10.9.
 */
public enum ScoreViewDmdResult {
  PLACED,
  /** nothing to do: no DMD image, a DMD has been placed already, score displays (games without DMD), a .B2SPro file or a table
   * whose ScoreView is drawn by the Nixie plugin */
  SKIPPED,
  FAILED
}
