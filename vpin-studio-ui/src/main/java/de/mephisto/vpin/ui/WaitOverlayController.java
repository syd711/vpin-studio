package de.mephisto.vpin.ui;

import de.mephisto.vpin.commons.fx.LoadingSpinner;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Group;
import javafx.scene.control.Label;

import java.net.URL;
import java.util.ResourceBundle;

public class WaitOverlayController implements Initializable {

  @FXML
  private Group spinner;

  @FXML
  private Label messageLabel;

  @FXML
  private Label progressLabel;

  @FXML
  private Label hintLabel;

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    LoadingSpinner.install(spinner);
  }

  public void setLoadingMessage(String msg) {
    this.messageLabel.setText(msg);
  }

  /**
   * Shows "current of total" below the message, a total <= 0 hides the line again.
   */
  public void setProgress(int current, int total) {
    String text = total > 0 ? Messages.get("loading_overlay.progress", current, total) : null;
    setLabel(progressLabel, text);
  }

  /**
   * Optional smaller, wrapped text shown below the loading message.
   */
  public void setHint(String hint) {
    setLabel(hintLabel, hint);
  }

  private static void setLabel(Label label, String text) {
    boolean show = text != null && !text.isBlank();
    label.setText(show ? text : "");
    label.setVisible(show);
    label.setManaged(show);
  }
}
