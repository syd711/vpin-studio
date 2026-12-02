package de.mephisto.vpin.ui.vpxz.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.vpxz.VPXZSourceRepresentation;
import de.mephisto.vpin.restclient.vpxz.VPXZSourceType;
import de.mephisto.vpin.restclient.vpxz.VPXZType;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.Studio.stage;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class VPXZUploadController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(VPXZUploadController.class);

  @FXML
  private TextField fileNameField;

  @FXML
  private Button uploadBtn;

  @FXML
  private ComboBox<VPXZSourceRepresentation> repositoryCombo;

  private List<File> selection;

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

        VPXZSourceRepresentation selectedItem = this.repositoryCombo.getSelectionModel().getSelectedItem();
        VPXZUploadProgressModel model = new VPXZUploadProgressModel(Messages.get("dialog.upload_vpxz"), selectedItem.getId(), selection);
        ProgressResultModel progressResult = ProgressDialog.createProgressDialog(model);

        // Cancelling the upload progress doesn't actually cancel the HTTP request, however we still do not want to continue to the next step.
        if (progressResult.isCancelled()) {
          result = false;
        }
        else if (!model.getErrors().isEmpty()) {
          WidgetFactory.showAlert(stage, Messages.get("dialog.uploading_vpxz_failed"), String.join(System.lineSeparator(), model.getErrors()));
        }
      }
      catch (Exception e) {
        LOG.error("Upload failed: " + e.getMessage(), e);
        WidgetFactory.showAlert(stage, Messages.get("dialog.uploading_vpxz_failed"), Messages.get("dialog.please_check_the_log_file_for_details_2"), Messages.get("msg.error", e.getMessage()));
      }
    }
  }

  @FXML
  private void onFileSelect(ActionEvent event) {
    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();

    List<String> filters = List.of("*." + VPXZType.VPXZ.name().toLowerCase());
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_files"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(Messages.get("dialog.filter_vpxz_file"), filters));

    this.selection = fileChooser.showOpenMultipleDialog(stage);
    if (this.selection != null && !this.selection.isEmpty()) {
      this.fileNameField.setText(this.selection.stream().map(f -> f.getName()).collect(Collectors.joining(", ")));
    }
    else {
      this.fileNameField.setText("");
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    this.result = false;
    this.selection = null;


    List<VPXZSourceRepresentation> repositories = new ArrayList<>(client.getVpxzService().getVPXZSources());
    repositories = repositories.stream().filter(VPXZSourceRepresentation::isEnabled).collect(Collectors.toList());
    repositoryCombo.setItems(FXCollections.observableList(repositories));
    repositoryCombo.getSelectionModel().select(0);
    this.uploadBtn.disableProperty().bind(fileNameField.textProperty().isEmpty().or(repositoryCombo.valueProperty().isNull()));
  }

  public void setFile(File file) {
    if (file != null) {
      this.selection = List.of(file);
      fileNameField.setText(file.getName());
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
