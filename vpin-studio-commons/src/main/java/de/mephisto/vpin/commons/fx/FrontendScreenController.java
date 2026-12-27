package de.mephisto.vpin.commons.fx;

import de.mephisto.vpin.commons.MonitorInfoUtil;
import de.mephisto.vpin.commons.StudioMediaPlayer;
import de.mephisto.vpin.commons.fx.pausemenu.model.FrontendScreenAsset;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.media.MediaView;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.Comparator;
import java.util.List;
import java.util.ResourceBundle;

public class FrontendScreenController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private ImageView imageView;

  @FXML
  private StackPane root;

  private StudioMediaPlayer mediaPlayer;

  // Add a public no-args constructor
  public FrontendScreenController() {
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    imageView.setPreserveRatio(false);
  }

  public void setMediaAsset(FrontendScreenAsset screenAsset) {
    screenAsset.setFrontendScreenController(this);
    try {
      root.setPadding(new Insets(0, 0, 0, 0)); //reset of the other options

      if (screenAsset.getDisplay() != null) {
        showOnDisplay(screenAsset);
      }
      else if (screenAsset.getMimeType() != null && screenAsset.getMimeType().startsWith("video")) {
        LOG.warn("Skipped video {}, there is no display for it.", screenAsset.getUrl());
      }
      else {
        MonitorInfo screen = ServerFX.client.getSystemService().getScreenInfo(-1);
        showCentered(screenAsset, screen);
      }
    }
    catch (IOException e) {
      LOG.error("Failed to media screen: " + e.getMessage(), e);
    }
  }

  private void showCentered(FrontendScreenAsset asset, MonitorInfo screen) throws IOException {
    URL url = asset.getUrl();
    Image image = new Image(url.openStream());
    LOG.info("Showing asset centered on playfield (" + image.getWidth() + "/" + image.getHeight() + ")");

    // the monitor info is in physical pixels, the stage uses JavaFX logical units, so apply the Windows display scaling
    double scaling = screen.getScaling() > 0 ? screen.getScaling() : 1;
    double imageWidth = image.getWidth() / scaling;
    double imageHeight = image.getHeight() / scaling;

    imageView.setImage(image);
    imageView.setPreserveRatio(true);
    imageView.setFitWidth(imageWidth);
    imageView.setFitHeight(imageHeight);

    Stage screenStage = asset.getScreenStage();
    screenStage.setX(0);
    screenStage.setY(0);
    screenStage.setHeight(screen.getScaledHeight());
    screenStage.setWidth(screen.getScaledWidth());

    int targetRotation = asset.getRotation() + (-90);
    root.setRotate(targetRotation);
    root.setPadding(new Insets(0, 0, 0, 0));
    if (targetRotation == -90 || targetRotation == 90) {
      //move the image a bit up for more distance to the wheel selector
      root.setPadding(new Insets(0, 0, imageHeight / 2 + imageHeight / 2 / 2, 0));
      if (targetRotation == 90) {
        root.setPadding(new Insets(imageHeight / 2 + imageHeight / 2 / 2, 0, 0, 0));
      }
    }

    LOG.info("Centered asset layout: screen=" + screen.getWidth() + "x" + screen.getHeight() + " (scaling " + scaling + ")"
        + ", image=" + image.getWidth() + "x" + image.getHeight()
        + ", assetRotation=" + asset.getRotation() + ", rootRotation=" + targetRotation
        + ", padding=" + root.getPadding());

    Platform.runLater(() -> {
      try {
        Bounds b = imageView.localToScreen(imageView.getBoundsInLocal());
        if (b == null) {
          LOG.info("Centered asset bounds: not available (image view not on screen)");
          return;
        }
        double imgCenterX = b.getMinX() + b.getWidth() / 2;
        double imgCenterY = b.getMinY() + b.getHeight() / 2;
        double screenCenterX = screenStage.getX() + screenStage.getWidth() / 2;
        double screenCenterY = screenStage.getY() + screenStage.getHeight() / 2;
        LOG.info("Centered asset bounds: stage=(" + screenStage.getX() + "/" + screenStage.getY() + " "
            + screenStage.getWidth() + "x" + screenStage.getHeight() + ")"
            + ", image on screen=(" + b.getMinX() + "/" + b.getMinY() + " " + b.getWidth() + "x" + b.getHeight() + ")"
            + ", center offset=(" + (imgCenterX - screenCenterX) + "/" + (imgCenterY - screenCenterY) + ")");
      }
      catch (Exception e) {
        LOG.warn("Failed to log centered asset bounds: " + e.getMessage());
      }
    });
  }

  private void showOnDisplay(FrontendScreenAsset asset) throws IOException {
    FrontendPlayerDisplay display = asset.getDisplay();
    String mimeType = asset.getMimeType();

    LOG.info("Showing asset on display \"" + display + "\"");
    if (mimeType.startsWith("image")) {
      showImage(asset, display);
    }
    else if (mimeType.startsWith("video")) {
      imageView.setVisible(false);

      mediaPlayer = new StudioMediaPlayer();
      Node node = mediaPlayer.render(display, asset);
      if (node != null) {
        showVideo(asset, display, (MediaView) node);
      }
    }
    else {
      LOG.error("Unsupported mime type for screen asset: " + mimeType);
      throw new UnsupportedEncodingException("Unsupported mime type for screen asset: " + mimeType);
    }
  }

  /**
   * Fills the display with the image. A sideways image keeps its aspect ratio, it would be distorted too much otherwise.
   */
  private void showImage(FrontendScreenAsset asset, FrontendPlayerDisplay display) throws IOException {
    boolean sideways = isSideways(asset.getRotation());
    try (InputStream in = asset.getUrl().openStream()) {
      imageView.setImage(sideways ? new Image(in) : new Image(in, display.getWidth(), display.getHeight(), false, true));
    }

    MonitorInfo monitor = findMonitor(display, MonitorInfoUtil.getMonitors());
    Rectangle2D bounds = toStageBounds(display, asset.getOffsetX(), asset.getOffsetY(), monitor, ServerFX.resolveFxScreen(monitor).getBounds());
    LOG.info("Showing image on {}, rotation: {}", bounds, asset.getRotation());

    imageView.setPreserveRatio(sideways);
    imageView.setSmooth(true);
    imageView.setFitWidth(sideways ? bounds.getHeight() : bounds.getWidth());
    imageView.setFitHeight(sideways ? bounds.getWidth() : bounds.getHeight());
    showNode(asset.getScreenStage(), imageView, bounds, asset.getRotation());
  }

  private static boolean isSideways(int rotation) {
    return rotation == 90 || rotation == 270;
  }

  /**
   * Fits the video into the display, or its whole monitor in fullscreen mode, with black borders if it has another aspect
   * ratio. Rotation and offset are not used in fullscreen mode, like in the one of VLC.
   */
  private void showVideo(FrontendScreenAsset asset, FrontendPlayerDisplay display, MediaView mediaView) {
    MonitorInfo monitor = findMonitor(display, MonitorInfoUtil.getMonitors());
    Rectangle2D bounds = ServerFX.resolveFxScreen(monitor).getBounds();
    int rotation = 0;
    if (!asset.isFullScreen()) {
      bounds = toStageBounds(display, asset.getOffsetX(), asset.getOffsetY(), monitor, bounds);
      rotation = asset.getRotation();
    }
    LOG.info("Showing video on {}, fullscreen: {}, rotation: {}", bounds, asset.isFullScreen(), rotation);

    boolean sideways = isSideways(rotation);
    mediaView.setPreserveRatio(true);
    mediaView.setFitWidth(sideways ? bounds.getHeight() : bounds.getWidth());
    mediaView.setFitHeight(sideways ? bounds.getWidth() : bounds.getHeight());
    asset.getScreenStage().getScene().setFill(Color.BLACK);
    showNode(asset.getScreenStage(), mediaView, bounds, rotation);
  }

  private void showNode(Stage screenStage, Node node, Rectangle2D bounds, int rotation) {
    node.setRotate(rotation);
    //the layout ignores the rotation of a node, but not the one of the content of a group
    root.getChildren().remove(node);
    root.getChildren().add(new Group(node));

    screenStage.setTitle("VPin UI");
    screenStage.setX(bounds.getMinX());
    screenStage.setY(bounds.getMinY());
    screenStage.setWidth(bounds.getWidth());
    screenStage.setHeight(bounds.getHeight());
  }

  /**
   * Converts the pixel coordinates of the display to the ones of JavaFX, which depend on the scaling of the monitors.
   *
   * @param screen the bounds of the JavaFX screen of the monitor
   */
  @NonNull
  static Rectangle2D toStageBounds(@NonNull FrontendPlayerDisplay display, int offsetX, int offsetY, @Nullable MonitorInfo monitor, @NonNull Rectangle2D screen) {
    double x = display.getX() + offsetX;
    double y = display.getY() + offsetY;
    if (monitor == null || monitor.getWidth() <= 0) {
      return new Rectangle2D(x, y, display.getWidth(), display.getHeight());
    }
    double factor = screen.getWidth() / monitor.getWidth();
    return new Rectangle2D(screen.getMinX() + (x - monitor.getX()) * factor, screen.getMinY() + (y - monitor.getY()) * factor,
        display.getWidth() * factor, display.getHeight() * factor);
  }

  /**
   * The displays use the pixel coordinates of the monitors, which differ from the ones of the JavaFX screens if a monitor
   * is scaled.
   *
   * @return the monitor with the center of the display, otherwise the closest one, null if there are no monitors
   */
  @Nullable
  static MonitorInfo findMonitor(@NonNull FrontendPlayerDisplay display, @NonNull List<MonitorInfo> monitors) {
    double centerX = display.getX() + display.getWidth() / 2d;
    double centerY = display.getY() + display.getHeight() / 2d;
    return monitors.stream()
        .min(Comparator.comparingDouble(m -> Math.hypot(
            distance(centerX, m.getX(), m.getX() + m.getWidth()),
            distance(centerY, m.getY(), m.getY() + m.getHeight()))))
        .orElse(null);
  }

  private static double distance(double value, double min, double max) {
    return Math.max(0, Math.max(min - value, value - max));
  }

  public void dispose() {
    root.getChildren().removeAll(root.getChildren());
    if (mediaPlayer != null) {
      mediaPlayer.dispose();
    }
  }
}