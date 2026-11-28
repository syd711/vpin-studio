package de.mephisto.vpin.ui;

import java.io.IOException;
import java.util.Iterator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.layout.StackPane;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class WaitOverlay {
  private final static Logger LOG = LoggerFactory.getLogger(WaitOverlay.class);

  private StackPane pane;
  
  private Parent overlay;

  private WaitOverlayController controller;

  public WaitOverlay(StackPane pane, String message) {
    this.pane = pane;

    try {
      FXMLLoader loader = new FXMLLoader(WaitOverlayController.class.getResource("overlay-wait.fxml"));
      loader.setResources(Messages.getBundle());
      this.overlay = loader.load();
      this.controller = loader.getController();
      controller.setLoadingMessage(message);
    }
    catch (IOException e) {
      LOG.error("Failed to load loading overlay: " + e.getMessage());
    }
  }

  public void show() {

    // hide all children
    for (Iterator<Node> iter = pane.getChildren().iterator(); iter.hasNext(); ) {
      Node child = iter.next();
      if (child != overlay) {
        child.setVisible(false);
      }
    }

    if (!pane.getChildren().contains(overlay)) {
      pane.getChildren().add(overlay);
    }
  }

  public void hide() {
    pane.getChildren().remove(overlay);

    // hide all children
    for (Iterator<Node> iter = pane.getChildren().iterator(); iter.hasNext(); ) {
      Node child = iter.next();
      if (child != overlay) {
        child.setVisible(true);
      }
    }
  }

  public void toggle(boolean b) {
    if (b) {
      show();
    }
    else {
      hide();
    }
  }

  public void setBusy(String msg, boolean b) {
    controller.setLoadingMessage(msg);
    controller.setProgress(0, 0);
    toggle(b);
  }

  public void setMessage(String message) {
    controller.setLoadingMessage(message);
  }

  /**
   * Shows "current of total" below the message, a total <= 0 hides it.
   */
  public void setProgress(int current, int total) {
    controller.setProgress(current, total);
  }

}
