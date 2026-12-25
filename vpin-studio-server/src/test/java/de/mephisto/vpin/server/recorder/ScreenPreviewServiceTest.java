package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.restclient.system.MonitorInfo;
import org.junit.jupiter.api.Test;

import java.awt.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class ScreenPreviewServiceTest {

  /**
   * The position is in physical pixels, only the size is reduced by the scaling, see GraphicsConfiguration#getBounds
   */
  private static final List<MonitorInfo> MONITORS = List.of(
      monitor(1, -3840, 3840, 2160, 1.5),
      monitor(2, 0, 3840, 2160, 1.25),
      monitor(3, 3840, 1080, 1920, 1));

  @Test
  void fullMonitors() {
    assertEquals(new Rectangle(-3840, 0, 2560, 1440), toRobot(-3840, 0, 3840, 2160));
    assertEquals(new Rectangle(0, 0, 3072, 1728), toRobot(0, 0, 3840, 2160));
    assertEquals(new Rectangle(3840, 0, 1080, 1920), toRobot(3840, 0, 1080, 1920));
  }

  @Test
  void partOfScaledMonitor() {
    assertEquals(new Rectangle(-3840 + 200, 100, 800, 400), toRobot(-3840 + 300, 150, 1200, 600));
  }

  @Test
  void unknownMonitorIsNotScaled() {
    assertEquals(new Rectangle(9000, 0, 100, 100), toRobot(9000, 0, 100, 100));
  }

  private static Rectangle toRobot(int x, int y, int width, int height) {
    return ScreenPreviewService.toRobotRectangle(new Rectangle(x, y, width, height), MONITORS);
  }

  private static MonitorInfo monitor(int id, int x, int width, int height, double scaling) {
    MonitorInfo monitor = new MonitorInfo();
    monitor.setId(id);
    monitor.setX(x);
    monitor.setWidth(width);
    monitor.setHeight(height);
    monitor.setScaling(scaling);
    return monitor;
  }
}
