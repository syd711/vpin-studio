package de.mephisto.vpin.ui.releasenotes;

import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import javafx.stage.Window;

/**
 * Holds a node at a whole device pixel position. A WebView at a fractional position (e.g. below the em-sized dialog
 * header) draws its page texture interpolated and loses 1px thin glyphs like hyphens.
 */
public class PixelAlignedPane extends Region {
  private final Node content;

  public PixelAlignedPane(Node content) {
    this.content = content;
    getChildren().add(content);
    // the offsets below are fractions of a pixel, snapping would round them away
    setSnapToPixel(false);
    localToSceneTransformProperty().addListener((obs, o, n) -> requestLayout());
  }

  @Override
  protected void layoutChildren() {
    double scaleX = 1;
    double scaleY = 1;
    if (getScene() != null && getScene().getWindow() != null) {
      Window window = getScene().getWindow();
      scaleX = window.getRenderScaleX();
      scaleY = window.getRenderScaleY();
    }
    Point2D origin = localToScene(0, 0);
    double dx = Math.ceil(origin.getX() * scaleX - 0.001) / scaleX - origin.getX();
    double dy = Math.ceil(origin.getY() * scaleY - 0.001) / scaleY - origin.getY();
    double width = Math.floor((getWidth() - dx) * scaleX) / scaleX;
    double height = Math.floor((getHeight() - dy) * scaleY) / scaleY;
    content.resizeRelocate(dx, dy, Math.max(0, width), Math.max(0, height));
  }
}
