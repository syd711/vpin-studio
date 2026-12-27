package de.mephisto.vpin.commons;

import de.mephisto.vpin.commons.fx.pausemenu.model.FrontendScreenAsset;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class StudioMediaPlayerTest {

  @Test
  void fullscreen_opensTheWindowInsideTheSelectedDisplay() {
    List<String> options = StudioMediaPlayer.getFullscreenOptions(display(3840, 0, 1920, 1080));

    assertTrue(options.containsAll(List.of("--video-x=4320", "--video-y=270", "--zoom=0.1", "--fullscreen")));
    assertFalse(options.stream().anyMatch(o -> o.startsWith("--directx-device")));
  }

  @Test
  void fullscreen_supportsMonitorsLeftOfThePrimaryOne() {
    assertTrue(StudioMediaPlayer.getFullscreenOptions(display(-1920, 0, 1920, 1080)).containsAll(List.of("--video-x=-1440")));
  }

  @Test
  void fullscreen_neverUsesThePositionZero() {
    assertTrue(StudioMediaPlayer.getFullscreenOptions(display(-480, -270, 1920, 1080)).containsAll(List.of("--video-x=1", "--video-y=1")));
  }

  @Test
  void window_isNotMovedByTheRotation() {
    for (int rotation : new int[]{90, 180, 270}) {
      List<String> options = StudioMediaPlayer.getWindowOptions(display(1920, 100, 1280, 720), asset(rotation));
      //VLC uses 90 degrees for all values it does not know, e.g. "180.0"
      assertTrue(options.containsAll(List.of("--video-x=1930", "--video-y=120", "--video-filter=transform", "--transform-type=" + rotation)));
    }
  }

  @Test
  void window_hasNoFilterWithoutRotation() {
    assertFalse(StudioMediaPlayer.getWindowOptions(display(1920, 100, 1280, 720), asset(0)).contains("--video-filter=transform"));
  }

  private static FrontendScreenAsset asset(int rotation) {
    FrontendScreenAsset asset = new FrontendScreenAsset();
    asset.setRotation(rotation);
    asset.setOffsetX(10);
    asset.setOffsetY(20);
    return asset;
  }

  private static FrontendPlayerDisplay display(int x, int y, int width, int height) {
    FrontendPlayerDisplay display = new FrontendPlayerDisplay(VPinScreen.GameHelp);
    display.setX(x);
    display.setY(y);
    display.setWidth(width);
    display.setHeight(height);
    return display;
  }
}
