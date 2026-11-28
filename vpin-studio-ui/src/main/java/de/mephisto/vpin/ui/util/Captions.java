package de.mephisto.vpin.ui.util;

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TitledPane;

import java.util.Locale;

/**
 * Section captions (sm-caption) are upper case (see UI-STYLEGUIDE.md), the resource bundles keep the title case
 * texts. JavaFX CSS can not transform text, so the captions of a loaded view are upper-cased once. A trailing colon
 * of a reused field label ("Table Rules:") is dropped.
 */
public class Captions {

  public static void upperCase(Node node) {
    if (node == null) {
      return;
    }
    if (node instanceof Label label && label.getStyleClass().contains("sm-caption") && label.getText() != null) {
      String text = label.getText().strip();
      if (text.endsWith(":")) {
        text = text.substring(0, text.length() - 1).strip();
      }
      label.setText(text.toUpperCase(Locale.getDefault()));
    }
    if (node instanceof ScrollPane scrollPane) {
      upperCase(scrollPane.getContent());
    }
    else if (node instanceof TitledPane titledPane) {
      upperCase(titledPane.getContent());
    }
    else if (node instanceof Parent parent) {
      for (Node child : parent.getChildrenUnmodifiable()) {
        upperCase(child);
      }
    }
  }
}
