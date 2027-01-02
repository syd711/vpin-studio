package de.mephisto.vpin.ui.components.screens;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenRatioTest {
  private static final ScreenRatio RATIO = new ScreenRatio(1920, 1080);

  @Test
  void calculatesOtherSide() {
    assertEquals(720, RATIO.heightFor(1280));
    assertEquals(1280, RATIO.widthFor(720));
  }

  @Test
  void matchesRoundedSizes() {
    assertTrue(RATIO.matches(1920, 1080));
    assertTrue(RATIO.matches(1000, 563));
    assertTrue(RATIO.matches(17, 10));
    assertFalse(RATIO.matches(1000, 600));
    assertFalse(new ScreenRatio(0, 0).matches(0, 0));
  }

  @Test
  void fitsIntoMaximumSize() {
    assertArrayEquals(new int[]{1000, 250}, new ScreenRatio(4, 1).fit(1000, 1920, 1080));
    assertArrayEquals(new int[]{1440, 1080}, new ScreenRatio(4, 3).fit(1920, 1920, 1080));
    assertArrayEquals(new int[]{1920, 1080}, new ScreenRatio(16, 9).fit(2500, 1920, 1080));
    // monitor in portrait mode
    assertArrayEquals(new int[]{1080, 608}, new ScreenRatio(16, 9).fit(1920, 1080, 1920));
    assertArrayEquals(new int[]{1, 1}, new ScreenRatio(4, 1).fit(1, 1920, 1080));
  }

  @Test
  void resizeKeepsRatio() {
    assertArrayEquals(new int[]{960, 540}, RATIO.resize(960, 540, 5000, 5000, 10, 16, 32767, 32767));
    // the mouse is not on the diagonal
    int[] size = RATIO.resize(1200, 300, 5000, 5000, 10, 16, 32767, 32767);
    assertTrue(RATIO.matches(size[0], size[1]));
  }

  @Test
  void resizeSnapsToBorders() {
    assertArrayEquals(new int[]{1280, 720}, RATIO.resize(1275, 718, 1280, 5000, 10, 16, 32767, 32767));
    assertArrayEquals(new int[]{1280, 720}, RATIO.resize(1275, 718, 5000, 720, 10, 16, 32767, 32767));
  }

  @Test
  void resizeRespectsLimits() {
    assertArrayEquals(new int[]{28, 16}, RATIO.resize(-500, -500, 5000, 5000, 10, 16, 32767, 32767));
    assertArrayEquals(new int[]{1280, 720}, RATIO.resize(3000, 3000, 1920, 720, 10, 16, 1920, 720));
    assertArrayEquals(new int[]{1, 1}, RATIO.resize(100, 100, 0, 0, 10, 16, 0, 0));
  }
}
