package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * The displays PinMAME creates for the ROM of a table.
 */
public class NixieRomDisplays {
  /** the number of digits of the segment displays, the index is the id in the layout files */
  private List<Integer> segments = new ArrayList<>();
  /** the size of the DMD or video screen, 0 if there is none */
  private int width;
  private int height;
  /** can be drawn by DMD / video screen layouts, both are true for DMDs PinMAME does not know the hardware of */
  private boolean dmd;
  private boolean screen;

  /**
   * The rules of the Nixie plugin (vpinball {@code Nixie::Select}): a layout is only used if every display matches.
   */
  public boolean matches(@NonNull NixieTableLayout layout) {
    if (layout.isCustomSource()) {
      // not the display of PinMAME
      return true;
    }
    if (layout.hasSegments()) {
      return layout.getSegmentDisplays().stream().allMatch(s -> s.getId() < segments.size() && segments.get(s.getId()) == s.getElements());
    }
    return width > 0 && (long) width * layout.getSourceHeight() == (long) height * layout.getSourceWidth()
        && (NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle()) ? screen : dmd);
  }

  public List<Integer> getSegments() {
    return segments;
  }

  public void setSegments(List<Integer> segments) {
    this.segments = segments;
  }

  public int getWidth() {
    return width;
  }

  public void setWidth(int width) {
    this.width = width;
  }

  public int getHeight() {
    return height;
  }

  public void setHeight(int height) {
    this.height = height;
  }

  public boolean isDmd() {
    return dmd;
  }

  public void setDmd(boolean dmd) {
    this.dmd = dmd;
  }

  public boolean isScreen() {
    return screen;
  }

  public void setScreen(boolean screen) {
    this.screen = screen;
  }
}
