package de.mephisto.vpin.restclient.vpx;

import java.util.ArrayList;
import java.util.List;

/**
 * The names of the VPX emulators whose settings do not work with the pause menu.
 */
public class VpxPauseMenuCheck {
  private List<String> withoutPauseKey = new ArrayList<>();
  private List<String> withoutFocusPause = new ArrayList<>();
  private List<String> exclusiveFullscreen = new ArrayList<>();

  /** the emulators whose pause action has no keyboard key */
  public List<String> getWithoutPauseKey() {
    return withoutPauseKey;
  }

  public void setWithoutPauseKey(List<String> withoutPauseKey) {
    this.withoutPauseKey = withoutPauseKey;
  }

  /** the emulators that keep on running when they lose the focus (VPX 10.9 build 7447 and newer) */
  public List<String> getWithoutFocusPause() {
    return withoutFocusPause;
  }

  public void setWithoutFocusPause(List<String> withoutFocusPause) {
    this.withoutFocusPause = withoutFocusPause;
  }

  /** the emulators whose playfield hides all other windows */
  public List<String> getExclusiveFullscreen() {
    return exclusiveFullscreen;
  }

  public void setExclusiveFullscreen(List<String> exclusiveFullscreen) {
    this.exclusiveFullscreen = exclusiveFullscreen;
  }
}
