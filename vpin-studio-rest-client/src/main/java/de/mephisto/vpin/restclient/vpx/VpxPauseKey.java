package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The key that pauses and resumes a running table. It is a toggle, so the current state is needed too.
 */
public class VpxPauseKey {
  /** the DirectInput scan code of "P", the default pause key of all VPX versions and of Future Pinball */
  public static final int DEFAULT_SCAN_CODE = 0x19;

  private List<Integer> scanCodes = new ArrayList<>(List.of(DEFAULT_SCAN_CODE));
  private Boolean paused;

  /**
   * @return the DirectInput scan codes of the keys to press together, empty if no keyboard key is assigned
   */
  public List<Integer> getScanCodes() {
    return scanCodes;
  }

  public void setScanCodes(List<Integer> scanCodes) {
    this.scanCodes = scanCodes;
  }

  /**
   * @return if the table is paused, null if this is unknown (only VPX with an enabled log tells it)
   */
  @Nullable
  public Boolean getPaused() {
    return paused;
  }

  public void setPaused(@Nullable Boolean paused) {
    this.paused = paused;
  }
}
