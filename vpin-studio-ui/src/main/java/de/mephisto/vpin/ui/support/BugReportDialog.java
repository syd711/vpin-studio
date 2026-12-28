package de.mephisto.vpin.ui.support;

import de.mephisto.vpin.commons.utils.FXResizeHelper;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.tables.TablesController;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.application.Platform;
import javafx.stage.Stage;
import org.jspecify.annotations.Nullable;

public class BugReportDialog {
  private static boolean open = false;

  /**
   * Adds the "Report Problem…" button to the alerts that are shown because of an error, see {@link RecentErrorAppender}.
   */
  public static void installAlertButton() {
    WidgetFactory.setAlertReporter(message -> {
      String error = open ? null : RecentErrorAppender.getRecentError();
      if (error == null) {
        return null;
      }
      // later: the code that showed the alert continues first
      return () -> Platform.runLater(() -> open(message, error));
    });
  }

  public static void open() {
    open(null, null);
  }

  private static void open(@Nullable String title, @Nullable String errorText) {
    if (open) {
      return;
    }
    Stage stage = Dialogs.createStudioDialogStage(Studio.stage, BugReportDialogController.class, "dialog-bug-report.fxml", Messages.get("dialog.bug_report.title"), null);
    BugReportDialogController controller = (BugReportDialogController) stage.getUserData();
    controller.setData(stage, title, errorText, errorText != null ? getSelectedTable() : null);

    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(640);
    stage.setMinHeight(480);

    open = true;
    try {
      stage.showAndWait();

      // only after the event loop of the closed dialog has ended: JavaFX holds back all pulses and runLater calls while
      // a loop is leaving, so a dialog opened by the controller after stage.close() stays invisible and blocks the UI
      if (controller.getReportNumber() != null) {
        BugReportSentDialogController.open(controller.getReportNumber(), controller.getContact());
      }
    }
    finally {
      open = false;
    }
  }

  @Nullable
  private static GameRepresentation getSelectedTable() {
    if (NavigationController.getActiveNavigationController() instanceof TablesController tablesController && tablesController.getTableOverviewController() != null) {
      return tablesController.getTableOverviewController().getSelection();
    }
    return null;
  }
}
