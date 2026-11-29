package de.mephisto.vpin.commons.fx.notifications;

import de.mephisto.vpin.commons.utils.TransitionUtil;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.util.OSUtil;
import javafx.animation.PauseTransition;
import javafx.animation.Transition;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.util.Comparator;

/**
 * One notification window. Must be created and used on the FX thread. The constructor throws if the window
 * can not be built, so that a broken notification never blocks the queue.
 */
public class NotificationStage {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static int WIDTH = 2400;
  public static final int OFFSET = 30;

  private final Notification notification;
  private final MonitorInfo screenBounds;
  private final BorderPane root;
  private final Transition inTransition;
  private final Transition outTransition;
  private final Stage stage;
  private final boolean sidewaysLayout;
  private double scaling = 0.5;

  public NotificationStage(Notification notification) throws Exception {
    this.notification = notification;
    this.screenBounds = notification.getScreen();
    if (screenBounds == null) {
      throw new IllegalStateException("No screen resolved for " + notification);
    }

    stage = new Stage();
    stage.setTitle(notification.getWindowTitle());
    stage.initStyle(StageStyle.TRANSPARENT);
    stage.setAlwaysOnTop(true);
    if (!OSUtil.isMac()) {//Let MacOS handle this to use dynamic icons
      InputStream icon = NotificationController.class.getResourceAsStream("logo-64.png");
      if (icon != null) {
        stage.getIcons().add(new Image(icon));
      }
    }

    // Use JavaFX Screen bounds for positioning to avoid AWT/JNA vs JavaFX coordinate system mismatches
    // (AWT getBounds() and JNA EnumDisplayMonitors use different DPI reference scales than JavaFX Stage.setX())
    Screen targetScreen = Screen.getScreens().stream()
        .min(Comparator.comparingDouble(s ->
            Math.pow(s.getBounds().getMinX() - screenBounds.getScaledX(), 2) +
                Math.pow(s.getBounds().getMinY() - screenBounds.getMinY(), 2)))
        .orElse(Screen.getPrimary());

    FXMLLoader loader = new FXMLLoader(NotificationController.class.getResource("notification.fxml"));
    loader.setResources(Messages.getBundle());
    root = loader.load();
    NotificationController notificationController = loader.getController();
    notificationController.setNotification(notification, screenBounds);
    scaleStage();

    // "auto" keeps the legacy heuristic (rotate whenever the target screen is wider than it is tall),
    // which is correct for un-rotated playfield monitors but wrong for e.g. a landscape backglass/DMD screen.
    // An explicit rotation value lets the user override this per notification screen.
    String rotationSetting = notification.getRotation();
    boolean autoRotation = rotationSetting == null || "auto".equalsIgnoreCase(rotationSetting);
    int explicitDegrees = 0;
    if (!autoRotation) {
      try {
        explicitDegrees = Integer.parseInt(rotationSetting);
      }
      catch (NumberFormatException e) {
        LOG.info("Failed to parse notification rotation \"{}\", falling back to auto.", rotationSetting);
        autoRotation = true;
      }
    }

    double rotate;
    if (autoRotation) {
      sidewaysLayout = screenBounds.getWidth() > screenBounds.getHeight() && !notification.isDesktopMode();
      rotate = sidewaysLayout ? -90 : 0;
    }
    else {
      sidewaysLayout = (explicitDegrees == 90 || explicitDegrees == 270) && !notification.isDesktopMode();
      rotate = explicitDegrees == 90 ? -90 : (explicitDegrees == 270 ? 90 : explicitDegrees);
    }
    root.setRotate(rotate);

    Scene scene;
    if (sidewaysLayout) {
      LOG.info("Window Mode: Portrait");
      //WQHD
      double y = (screenBounds.getHeight() / 2);
      //HD
      if (screenBounds.getHeight() < 1100) {
        y = 600;
      }
      else if (screenBounds.getHeight() > 2000) {
        y = 1080;
      }

      root.setTranslateY(y);
      root.setTranslateX(-(screenBounds.getWidth() / 2));
      inTransition = TransitionUtil.createTranslateByYTransition(root, 300, (int) -(screenBounds.getHeight() / 2));
      outTransition = TransitionUtil.createTranslateByYTransition(root, 300, (int) (screenBounds.getHeight() / 2));

      stage.setY(targetScreen.getBounds().getMinY() + screenBounds.getHeight() / 2 - notification.getMargin());
      stage.setX(targetScreen.getBounds().getMinX());
      scene = new Scene(root, screenBounds.getWidth(), screenBounds.getHeight() / 2);
    }
    else {
      LOG.info("Window Mode: Landscape");
      double y = 0;
      double width = root.getPrefWidth() * scaling * scaling;
      double x = screenBounds.getWidth() - width;

      if (screenBounds.getWidth() < 2000) {
        y = -380;
        x -= 90;
      }
      else if (screenBounds.getWidth() < 2700) {
        y = -460;
        x += -140;
      }
      else if (screenBounds.getWidth() < 4000) {
        y = -560;
        x += -50;
      }
      root.setTranslateY(y);
      root.setTranslateX(-x);
      inTransition = TransitionUtil.createTranslateByXTransition(root, 300, (int) (screenBounds.getWidth() / 2));
      outTransition = TransitionUtil.createTranslateByXTransition(root, 300, (int) -(screenBounds.getWidth() / 2));

      stage.setY(targetScreen.getBounds().getMinY());
      stage.setX(targetScreen.getBounds().getMinX() + notification.getMargin());
      scene = new Scene(root, screenBounds.getWidth(), screenBounds.getHeight() / 2);
    }

    scene.setFill(Color.TRANSPARENT);
    stage.setScene(scene);
  }

  public void move() {
    Transition transition;
    if (sidewaysLayout) {
      transition = TransitionUtil.createTranslateByXTransition(root, 300, (int) (WIDTH * scaling / 3) + OFFSET);
    }
    else {
      transition = TransitionUtil.createTranslateByYTransition(root, 300, (int) (WIDTH * scaling / 3) + OFFSET);
    }
    transition.play();
  }

  /**
   * Shows the window and plays the slide-in, the display duration and the slide-out.
   *
   * @param onSlideInFinished invoked when the slide-in has finished, the next notification may follow then
   */
  public void show(Runnable onSlideInFinished) {
    PauseTransition pause = new PauseTransition(Duration.seconds(Math.max(0, notification.getDurationSec())));
    pause.setOnFinished(e -> outTransition.play());
    outTransition.setOnFinished(e -> stage.close());
    inTransition.setOnFinished(e -> {
      onSlideInFinished.run();
      notification.fireShown();
      pause.play();
    });
    stage.show();
    inTransition.play();
  }

  public void close() {
    try {
      stage.close();
    }
    catch (Exception e) {
      LOG.warn("Failed to close {}: {}", this, e.getMessage());
    }
  }

  private void scaleStage() {
    double targetSize = screenBounds.getWidth() > screenBounds.getHeight() ? screenBounds.getHeight() / 2 : screenBounds.getWidth() / 2;
    scaling = targetSize / WIDTH;
    root.setScaleX(scaling);
    root.setScaleY(scaling);
  }

  public Notification getNotification() {
    return notification;
  }

  public Stage getStage() {
    return stage;
  }

  public MonitorInfo getScreenBounds() {
    return screenBounds;
  }

  @Override
  public String toString() {
    return "Notification Stage [" + notification + "]";
  }
}
