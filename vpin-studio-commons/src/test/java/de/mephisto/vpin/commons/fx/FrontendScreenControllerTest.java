package de.mephisto.vpin.commons.fx;

import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class FrontendScreenControllerTest {
  private static final MonitorInfo LEFT = monitor(1, -1920, 1920, 1080);
  private static final MonitorInfo PLAYFIELD = monitor(2, 0, 3840, 2160);
  private static final MonitorInfo BACKGLASS = monitor(3, 3840, 1920, 1080);
  private static final List<MonitorInfo> MONITORS = List.of(LEFT, PLAYFIELD, BACKGLASS);

  @Test
  void findMonitor_usesTheOneWithTheDisplay() {
    assertEquals(BACKGLASS, FrontendScreenController.findMonitor(display(4200, 100, 800, 600), MONITORS));
    assertEquals(PLAYFIELD, FrontendScreenController.findMonitor(display(0, 0, 3840, 2160), MONITORS));
    assertEquals(LEFT, FrontendScreenController.findMonitor(display(-1920, 0, 1920, 1080), MONITORS));
  }

  @Test
  void findMonitor_usesTheClosestOneForDisplaysOutsideOfAllMonitors() {
    assertEquals(BACKGLASS, FrontendScreenController.findMonitor(display(9000, 0, 800, 600), MONITORS));
    assertNull(FrontendScreenController.findMonitor(display(0, 0, 800, 600), List.of()));
  }

  @Test
  void stageBounds_areScaledWithTheMonitor() {
    //playfield with 125%, the backglass follows directly in JavaFX
    Rectangle2D playfieldScreen = new Rectangle2D(0, 0, 3072, 1728);
    Rectangle2D backglassScreen = new Rectangle2D(3072, 0, 1920, 1080);

    assertEquals(new Rectangle2D(800, 400, 1600, 800),
        FrontendScreenController.toStageBounds(display(1000, 500, 2000, 1000), 0, 0, PLAYFIELD, playfieldScreen));
    assertEquals(new Rectangle2D(3182, 120, 800, 600),
        FrontendScreenController.toStageBounds(display(3940, 100, 800, 600), 10, 20, BACKGLASS, backglassScreen));
    assertEquals(new Rectangle2D(3950, 120, 800, 600),
        FrontendScreenController.toStageBounds(display(3940, 100, 800, 600), 10, 20, null, playfieldScreen));
  }

  private static MonitorInfo monitor(int id, double x, int width, int height) {
    MonitorInfo monitor = new MonitorInfo();
    monitor.setId(id);
    monitor.setX(x);
    monitor.setWidth(width);
    monitor.setHeight(height);
    return monitor;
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
