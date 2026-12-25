package de.mephisto.vpin.ui.backups.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.backups.BackupSourceRepresentation;
import de.mephisto.vpin.restclient.backups.BackupSourceType;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.Studio.stage;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class BackupUploadController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(BackupUploadController.class);

  @FXML
  private TextField fileNameField;

  @FXML
  private Button uploadBtn;

  @FXML
  private ComboBox<BackupSourceRepresentation> repositoryCombo;

  private List<File> selection;

  private Runnable finalizer;

  private boolean result = false;

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onUploadClick(ActionEvent event) {
    if (selection != null && !selection.isEmpty()) {
      result = true;
      try {
        Platform.runLater(() -> {
          Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();
          stage.close();
        });

        BackupSourceRepresentation selectedItem = this.repositoryCombo.getSelectionModel().getSelectedItem();
        BackupUploadProgressModel model = new BackupUploadProgressModel(Messages.get("dialog.upload_backup"), selectedItem.getId(), selection);
        ProgressResultModel progressResult = ProgressDialog.createProgressDialog(model);

        // Cancelling the upload progress doesn't actually cancel the HTTP request, however we still do not want to continue to the next step.
        if (progressResult.isCancelled()) {
          result = false;
        }
        else if (progressResult.isSuccess() && finalizer != null) {
          finalizer.run();
        }
      }
      catch (Exception e) {
        LOG.error("Upload failed: " + e.getMessage(), e);
        WidgetFactory.showAlert(stage, Messages.get("dialog.uploading_archive_failed"), Messages.get("dialog.please_check_the_log_file_for_details_2"), Messages.get("msg.error", e.getMessage()));
      }
    }
  }

  @FXML
  private void onFileSelect(ActionEvent event) {
    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();

    List<String> filters = Arrays.asList("*.vpa");
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_archives"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(Messages.get("dialog.filter_vp_archive"), filters));

    this.selection = fileChooser.showOpenMultipleDialog(stage);
    if (this.selection != null && !this.selection.isEmpty()) {
      this.fileNameField.setText(this.selection.stream().map(f -> f.getName()).collect(Collectors.joining()));
    }
    else {
      this.fileNameField.setText("");
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    this.result = false;
    this.selection = null;

    this.uploadBtn.setDisable(true);
    this.fileNameField.textProperty().addListener((observableValue, s, t1) -> uploadBtn.setDisable(StringUtils.isEmpty(t1)));

    List<BackupSourceRepresentation> repositories = new ArrayList<>(client.getBackupService().getBackupSources());
    repositories = repositories.stream().filter(r -> r.getType().equals(BackupSourceType.Folder.name())).collect(Collectors.toList());
    repositoryCombo.setItems(FXCollections.observableList(repositories));
    repositoryCombo.getSelectionModel().select(0);
  }

  public void setFile(@Nullable File file, @Nullable Runnable finalizer) {
    this.finalizer = finalizer;
    if (file != null) {
      selection = List.of(file);
      fileNameField.setText(file.getAbsolutePath());
    }
  }

  @Override
  public void onDialogCancel() {
    result = false;
  }

  public boolean uploadFinished() {
    return result;
  }
}
