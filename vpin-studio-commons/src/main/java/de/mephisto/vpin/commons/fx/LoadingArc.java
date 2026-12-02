package de.mephisto.vpin.commons.fx;

import javafx.scene.Group;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;

import java.net.URL;

/**
 * The turning arc spinner of the loading overlay (loading-overlay.fxml) as a standalone node, for places that
 * only need the spinner and not the whole overlay box, e.g. media previews or the pause menu.
 * Usable from code and from FXML, the stroke grows with the radius.
 */
public class LoadingArc extends Group {

  private static final double DEFAULT_RADIUS = 20;

  private final Circle track = new Circle();
  private final Arc arc = new Arc();

  public LoadingArc() {
    this(DEFAULT_RADIUS);
  }

  public LoadingArc(double radius) {
    URL css = LoadingArc.class.getResource("stylesheet.css");
    if (css != null) {
      getStylesheets().add(css.toExternalForm());
    }
    track.getStyleClass().add("loading-overlay-track");
    arc.getStyleClass().add("loading-overlay-arc");
    arc.setStartAngle(90);
    arc.setLength(-100);
    arc.setType(ArcType.OPEN);
    getChildren().addAll(track, arc);
    setRadius(radius);
    LoadingSpinner.install(this);
  }

  public double getRadius() {
    return track.getRadius();
  }

  public void setRadius(double radius) {
    track.setRadius(radius);
    arc.setRadiusX(radius);
    arc.setRadiusY(radius);
    // inline style, the stylesheet's stroke width would win over a plain setter
    String stroke = "-fx-stroke-width: " + Math.max(3, Math.round(radius / 12)) + ";";
    track.setStyle(stroke);
    arc.setStyle(stroke);
  }
}
