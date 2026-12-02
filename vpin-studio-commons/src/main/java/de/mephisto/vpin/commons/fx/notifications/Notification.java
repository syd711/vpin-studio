package de.mephisto.vpin.commons.fx.notifications;

import de.mephisto.vpin.restclient.system.MonitorInfo;
import javafx.scene.Node;
import javafx.scene.image.Image;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

public class Notification {
  private final static Logger LOG = LoggerFactory.getLogger(Notification.class);

  private String windowTitle;
  private Image image;
  private String title1;
  private String title2;
  private String title3;
  /** 0 = use the duration of the notification settings */
  private long durationSec;
  private int margin;
  private int textBoxMargin;
  private boolean desktopMode;
  private String rotation = "auto";
  /** the monitor the notification is shown on, resolved by the server when the notification is queued */
  private MonitorInfo screen;
  /** optional graphic, rendered on the FX thread and shown instead of {@link #image} */
  private Supplier<Node> graphic;

  private Runnable onShown;
  private Runnable onHidden;
  private final AtomicBoolean hiddenFired = new AtomicBoolean(false);

  public Supplier<Node> getGraphic() {
    return graphic;
  }

  public void setGraphic(Supplier<Node> graphic) {
    this.graphic = graphic;
  }

  public String getRotation() {
    return rotation;
  }

  public void setRotation(String rotation) {
    this.rotation = rotation;
  }

  public int getTextBoxMargin() {
    return textBoxMargin;
  }

  public void setTextBoxMargin(int textBoxMargin) {
    this.textBoxMargin = textBoxMargin;
  }

  public int getMargin() {
    return margin;
  }

  public void setMargin(int margin) {
    this.margin = margin;
  }

  public String getWindowTitle() {
    return windowTitle;
  }

  public void setWindowTitle(String windowTitle) {
    this.windowTitle = windowTitle;
  }

  public boolean isDesktopMode() {
    return desktopMode;
  }

  public void setDesktopMode(boolean desktopMode) {
    this.desktopMode = desktopMode;
  }

  public long getDurationSec() {
    return durationSec;
  }

  public void setDurationSec(long durationSec) {
    this.durationSec = durationSec;
  }

  public Image getImage() {
    return image;
  }

  public void setImage(Image image) {
    this.image = image;
  }

  public String getTitle1() {
    return title1;
  }

  public void setTitle1(String title1) {
    this.title1 = title1;
  }

  public String getTitle2() {
    return title2;
  }

  public void setTitle2(String title2) {
    this.title2 = title2;
  }

  public String getTitle3() {
    return title3;
  }

  public void setTitle3(String title3) {
    this.title3 = title3;
  }

  public MonitorInfo getScreen() {
    return screen;
  }

  public void setScreen(MonitorInfo screen) {
    this.screen = screen;
  }

  /**
   * Invoked once the notification has slid in.
   */
  public void setOnShown(Runnable onShown) {
    this.onShown = onShown;
  }

  /**
   * Invoked exactly once when the notification is gone: after it has been closed, or when it was dropped
   * because it could not be shown.
   */
  public void setOnHidden(Runnable onHidden) {
    this.onHidden = onHidden;
  }

  void fireShown() {
    run(onShown);
  }

  void fireHidden() {
    if (hiddenFired.compareAndSet(false, true)) {
      run(onHidden);
    }
  }

  private void run(Runnable callback) {
    if (callback != null) {
      try {
        callback.run();
      }
      catch (Exception e) {
        LOG.error("Notification callback of {} failed: {}", this, e.getMessage(), e);
      }
    }
  }

  @Override
  public String toString() {
    return "Notification \"" + title1 + "\" (" + title2 + ")";
  }
}
