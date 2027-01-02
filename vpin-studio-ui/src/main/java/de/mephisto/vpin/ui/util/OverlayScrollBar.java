package de.mephisto.vpin.ui.util;

import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollBar;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/**
 * Shows the vertical scroll bar of a list on top of its rows, so that they use the full width of the list.
 * The scroll bar of the list itself must be hidden with a width of 0 in the CSS, see "sm-log".
 */
public class OverlayScrollBar {

  private OverlayScrollBar() {
  }

  /**
   * @param parent contains the list, which must fill it
   */
  public static void install(ListView<?> list, StackPane parent) {
    ScrollBar overlay = new ScrollBar();
    overlay.setOrientation(Orientation.VERTICAL);
    overlay.getStyleClass().add("sm-overlay-scroll-bar");
    overlay.setMinWidth(Region.USE_PREF_SIZE);
    overlay.setMaxWidth(Region.USE_PREF_SIZE);
    overlay.setVisible(false);
    StackPane.setAlignment(overlay, Pos.CENTER_RIGHT);
    parent.getChildren().add(parent.getChildren().indexOf(list) + 1, overlay);

    if (list.getSkin() != null) {
      bind(list, overlay);
    }
    list.skinProperty().addListener((obs, o, n) -> {
      if (n != null) {
        bind(list, overlay);
      }
    });
  }

  private static void bind(ListView<?> list, ScrollBar overlay) {
    for (Node node : list.lookupAll(".scroll-bar")) {
      if (node instanceof ScrollBar bar && bar.getOrientation() == Orientation.VERTICAL) {
        overlay.minProperty().bind(bar.minProperty());
        overlay.maxProperty().bind(bar.maxProperty());
        overlay.visibleAmountProperty().bind(bar.visibleAmountProperty());
        overlay.blockIncrementProperty().bind(bar.visibleAmountProperty());
        overlay.valueProperty().bindBidirectional(bar.valueProperty());
        overlay.visibleProperty().bind(list.visibleProperty().and(bar.visibleProperty()));
        return;
      }
    }
  }
}
