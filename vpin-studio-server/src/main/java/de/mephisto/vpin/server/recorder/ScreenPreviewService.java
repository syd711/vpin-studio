package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.commons.fx.ImageUtil;
import de.mephisto.vpin.server.system.SystemService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.OutputStream;
import java.util.List;

@Service
public class ScreenPreviewService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(ScreenPreviewService.class);

  private static Robot robot;

  @Autowired
  private SystemService systemService;

  static {
    try {
      if (!GraphicsEnvironment.isHeadless()) {
        robot = new Robot();
      }
    }
    catch (Throwable e) {
      // an unreachable display throws an AWTError rather than an AWTException
      LOG.error("Failed to create robot: {}", e.getMessage());
    }
  }

  public void capture(@NonNull OutputStream out, @NonNull FrontendPlayerDisplay display) {
    write(out, capture(display), display);
  }

  public void capture(@NonNull OutputStream out, @NonNull MonitorInfo display) {
    write(out, capture(display), display);
  }

  /**
   * @return null if the screen could not be captured
   */
  @Nullable
  public BufferedImage capture(@NonNull FrontendPlayerDisplay display) {
    return capture(new Rectangle(display.getX(), display.getY(), display.getWidth(), display.getHeight()), display);
  }

  /**
   * @return null if the monitor could not be captured
   */
  @Nullable
  public BufferedImage capture(@NonNull MonitorInfo display) {
    return capture(new Rectangle((int) display.getX(), (int) display.getY(), display.getWidth(), display.getHeight()), display);
  }

  private void write(@NonNull OutputStream out, @Nullable BufferedImage image, @NonNull Object display) {
    if (image != null) {
      try {
        ImageUtil.writeJPG(image, out);
      }
      catch (Exception e) {
        LOG.error("Failed to write screen capture for {}: {}", display, e.getMessage(), e);
      }
    }
  }

  /**
   * @param area the area in physical pixels
   */
  @Nullable
  private BufferedImage capture(@NonNull Rectangle area, @NonNull Object display) {
    if (robot == null) {
      LOG.debug("No screen capture for {}, there is no display.", display);
      return null;
    }
    try {
      Rectangle rectangle = toRobotRectangle(area, systemService.getMonitorInfos());
      // the last variant has the physical resolution, createScreenCapture would return the one reduced by the scaling
      List<Image> variants = robot.createMultiResolutionScreenCapture(rectangle).getResolutionVariants();
      return (BufferedImage) variants.getLast();
    }
    catch (Exception e) {
      LOG.error("Failed to generate screen capture for {}: {}", display, e.getMessage(), e);
    }
    return null;
  }

  /**
   * The robot applies the scaling of the monitor with the center of the area: the distance to the top left corner of the
   * monitor and the size have to be divided by it, but not the position of the monitor itself.
   *
   * @param area the area in physical pixels
   */
  @NonNull
  static Rectangle toRobotRectangle(@NonNull Rectangle area, @NonNull List<MonitorInfo> monitors) {
    for (MonitorInfo monitor : monitors) {
      Rectangle bounds = new Rectangle((int) monitor.getX(), (int) monitor.getY(), monitor.getWidth(), monitor.getHeight());
      if (bounds.contains(area.getCenterX(), area.getCenterY())) {
        double scaling = monitor.getScaling() > 0 ? monitor.getScaling() : 1;
        return new Rectangle(bounds.x + (int) Math.round((area.x - bounds.x) / scaling), bounds.y + (int) Math.round((area.y - bounds.y) / scaling),
            (int) Math.round(area.width / scaling), (int) Math.round(area.height / scaling));
      }
    }
    return area;
  }

  @Override
  public void afterPropertiesSet() throws Exception {

  }
}
