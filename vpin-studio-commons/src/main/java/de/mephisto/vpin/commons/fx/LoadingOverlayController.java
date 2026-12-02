package de.mephisto.vpin.commons.fx;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Group;
import javafx.scene.control.Label;

import java.net.URL;
import java.util.ResourceBundle;

/**
 * Loading overlay: a thin accent arc turning on a grey ring, the loading message and, when the count is known,
 * an "x of y" progress line below it.
 */
public class LoadingOverlayController implements Initializable {

  @FXML
  private Group spinner;

  @FXML
  private Label messageLabel;

  @FXML
  private Label progressLabel;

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
    if (total <= 0) {
      setProgressText(null);
    }
    else {
      setProgressText(Messages.get("loading_overlay.progress", current, total));
    }
  }

  /**
   * Free text for the line below the message, null or empty hides it.
   */
  public void setProgressText(String text) {
    boolean show = text != null && !text.isEmpty();
    progressLabel.setText(show ? text : "");
    progressLabel.setVisible(show);
    progressLabel.setManaged(show);
  }
}
