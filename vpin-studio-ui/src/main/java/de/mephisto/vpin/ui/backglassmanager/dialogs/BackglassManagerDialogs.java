package de.mephisto.vpin.ui.backglassmanager.dialogs;

import de.mephisto.vpin.commons.utils.FXResizeHelper;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import javafx.stage.Stage;
import org.jspecify.annotations.Nullable;

public class BackglassManagerDialogs {

  public static void openResGenerator(int emulatorId, String fileName) {
    Stage stage = Dialogs.createStudioDialogStage(Studio.stage, ResGeneratorDialogController.class, "dialog-res-generator.fxml", Messages.get("dialog.res_file_generator"), null);
    ResGeneratorDialogController controller = (ResGeneratorDialogController) stage.getUserData();
    controller.setData(stage, emulatorId, fileName);
    stage.showAndWait();
  }

  public enum NixieChange {
    NONE, TABLE, ALL_TABLES
  }

  /**
   * The layout file (.nix) of the table with its display and a background image.
   *
   * @param layoutPath the existing layout file, null if there is none
   * @return true if it has been saved
   */
  static boolean openNixieTableLayout(Stage owner, int emulatorId, int gameId, NixieSettings settings, @Nullable String layoutPath) {
    Stage stage = Dialogs.createStudioDialogStage(owner, NixieTableLayoutDialogController.class, "dialog-nixie-table-layout.fxml", Messages.get("backglass.nixie_layout.title"), null);
    NixieTableLayoutDialogController controller = (NixieTableLayoutDialogController) stage.getUserData();
    controller.setData(stage, emulatorId, gameId, settings, layoutPath);
    stage.showAndWait();
    return controller.isSaved();
  }

  /**
   * The score displays of the Nixie plugin of VPX 10.9.
   *
   * @param gameId the table of the backglass, -1 if it has none
   */
  public static NixieChange openNixieLayout(int emulatorId, int gameId, NixieSettings settings) {
    Stage stage = Dialogs.createStudioDialogStage(Studio.stage, NixieLayoutDialogController.class, "dialog-nixie-layout.fxml", Messages.get("backglass.nixie.title"), null);
    NixieLayoutDialogController controller = (NixieLayoutDialogController) stage.getUserData();
    controller.setData(stage, emulatorId, gameId, settings);
    stage.showAndWait();
    return controller.isGlobalChanged() ? NixieChange.ALL_TABLES : controller.isTableChanged() ? NixieChange.TABLE : NixieChange.NONE;
  }

  /**
   * @return true if .res files have been changed
   */
  public static boolean openResBulkEdit(int emulatorId) {
    Stage stage = Dialogs.createStudioDialogStage(Studio.stage, ResBulkEditDialogController.class, "dialog-res-bulk-edit.fxml", Messages.get("backglass.res_bulk.title"), null);
    ResBulkEditDialogController controller = (ResBulkEditDialogController) stage.getUserData();
    controller.setData(stage, emulatorId);
    stage.showAndWait();
    return controller.isApplied();
  }

  public static void openBulkImport(int emulatorId, BackglassBulkImportType type) {
    Stage stage = Dialogs.createStudioDialogStage(Studio.stage, BackglassBulkImportDialogController.class, "dialog-backglass-bulk-import.fxml", Messages.get("backglass.bulk_import"), null);
    BackglassBulkImportDialogController controller = (BackglassBulkImportDialogController) stage.getUserData();
    controller.setData(stage, emulatorId, type);

    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(600);
    stage.setMinHeight(400);
    stage.showAndWait();
  }
}
