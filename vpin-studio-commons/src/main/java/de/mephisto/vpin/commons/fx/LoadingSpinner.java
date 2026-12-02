package de.mephisto.vpin.commons.fx;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.RotateTransition;
import javafx.scene.Node;
import javafx.util.Duration;

/**
 * Turns the arc spinner of the loading overlays (a Group of a ring and an arc around the same center).
 * The animation only runs while the node is part of a scene and visible.
 */
public final class LoadingSpinner {

  private LoadingSpinner() {
  }

  public static void install(Node spinner) {
    RotateTransition rotation = new RotateTransition(Duration.millis(900), spinner);
    rotation.setByAngle(360);
    rotation.setInterpolator(Interpolator.LINEAR);
    rotation.setCycleCount(Animation.INDEFINITE);

    Runnable update = () -> {
      if (spinner.getScene() != null && spinner.isVisible()) {
        rotation.play();
      }
      else {
        rotation.stop();
      }
    };
    spinner.sceneProperty().addListener((obs, oldScene, newScene) -> update.run());
    spinner.visibleProperty().addListener((obs, oldValue, newValue) -> update.run());
    update.run();
  }
}
