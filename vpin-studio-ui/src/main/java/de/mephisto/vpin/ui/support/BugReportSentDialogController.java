package de.mephisto.vpin.ui.support;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.tiles.InfoTile;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.stage.Stage;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Confirms a sent bug report and tells what happens next.
 */
public class BugReportSentDialogController implements DialogController {

  @FXML
  private Label sentLabel;

  @FXML
  private InfoTile questionsTile;

  private Stage stage;

  static void open(@NonNull String reportNumber, @Nullable String contact) {
    Stage stage = Dialogs.createStudioDialogStage(BugReportSentDialogController.class, "dialog-bug-report-sent.fxml", Messages.get("dialog.bug_report.sent_title"));
    BugReportSentDialogController controller = (BugReportSentDialogController) stage.getUserData();
    controller.setData(stage, reportNumber, contact);
    stage.showAndWait();
  }

  void setData(@NonNull Stage stage, @NonNull String reportNumber, @Nullable String contact) {
    this.stage = stage;
    sentLabel.setText(Messages.get("dialog.bug_report.sent", reportNumber));
    questionsTile.setText(contact != null
        ? Messages.get("dialog.bug_report.sent_questions_contact", contact, reportNumber)
        : Messages.get("dialog.bug_report.sent_questions_no_contact", reportNumber));
  }

  @FXML
  @Override
  public void onDialogCancel() {
    stage.close();
  }
}
