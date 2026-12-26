package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.components.ComponentInstallation;
import de.mephisto.vpin.restclient.components.NewVpxFolder;
import de.mephisto.vpin.restclient.system.FolderRepresentation;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FolderChooserDialog;
import javafx.animation.PauseTransition;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Confirmation of a side by side VPX installation, the user can change the folder of the new emulator.
 */
public class InstallVpxEmulatorDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(InstallVpxEmulatorDialogController.class);

  @FXML
  private Label titleLabel;

  @FXML
  private Label infoLabel;

  @FXML
  private TextField folderField;

  @FXML
  private Label errorLabel;

  @FXML
  private Button folderBtn;

  @FXML
  private Button installBtn;

  private final PauseTransition checkDelay = new PauseTransition(Duration.millis(300));

  private Stage stage;
  private ComponentInstallation installation;

  /** true while the text is set by the dialog itself, only the input of the user is checked by the listener */
  private boolean updatingFolder;

  private int checkId = 0;

  /** the last folder without an error */
  @Nullable
  private String validFolder;

  @Nullable
  private String result;

  /**
   * @param installation the release to install, its target folder is the existing installation
   * @return the folder to install into, null if the user has canceled
   */
  @Nullable
  static String open(@NonNull ComponentInstallation installation, @NonNull String version) {
    Stage stage = Dialogs.createStudioDialogStage(InstallVpxEmulatorDialogController.class, "dialog-install-vpx-emulator.fxml",
        Messages.get("dialog.new_emulator"));
    InstallVpxEmulatorDialogController controller = (InstallVpxEmulatorDialogController) stage.getUserData();
    controller.setData(stage, installation, version);
    stage.showAndWait();
    return controller.result;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    installBtn.setDisable(true);
    checkDelay.setOnFinished(e -> check(folderField.getText().trim(), false));
    folderField.textProperty().addListener((observable, oldValue, newValue) -> {
      if (!updatingFolder) {
        // outdates a running check too
        checkId++;
        installBtn.setDisable(true);
        checkDelay.playFromStart();
      }
    });
  }

  private void setData(Stage stage, ComponentInstallation installation, String version) {
    this.stage = stage;
    this.installation = installation;
    titleLabel.setText(Messages.get("components.vpx.new_emulator.confirm", version));
    infoLabel.setText(Messages.get("components.vpx.new_emulator.confirm_folder", installation.getTargetFolder()));
    // the server knows the default folder
    folderField.setDisable(true);
    folderBtn.setDisable(true);
    check(null, false);
  }

  @FXML
  private void onFolderSelect() {
    FolderRepresentation folder = FolderChooserDialog.open(stage, null, validFolder != null ? validFolder : installation.getTargetFolder(), false);
    if (folder != null) {
      setFolder(folder.getPath());
      check(folder.getPath(), true);
    }
  }

  @FXML
  private void onCancelClick() {
    stage.close();
  }

  @FXML
  private void onInstallClick() {
    result = folderField.getText().trim();
    stage.close();
  }

  @Override
  public void onDialogCancel() {
    result = null;
  }

  private void setFolder(String folder) {
    checkDelay.stop();
    updatingFolder = true;
    try {
      folderField.setText(folder);
    }
    finally {
      updatingFolder = false;
    }
  }

  /**
   * @param folder null for the default folder
   * @param selected true if the folder was selected in the chooser: a new subfolder is used if it is not empty
   */
  private void check(@Nullable String folder, boolean selected) {
    int id = ++checkId;
    installBtn.setDisable(true);
    if (folder != null && folder.isEmpty()) {
      errorLabel.setText(getErrorText(NewVpxFolder.Error.INVALID));
      return;
    }

    ComponentInstallation request = new ComponentInstallation();
    request.setComponent(installation.getComponent());
    request.setReleaseTag(installation.getReleaseTag());
    request.setTargetFolder(installation.getTargetFolder());
    request.setNewEmulatorFolder(folder);

    JFXFuture.supplyAsync(() -> client.getComponentService().checkNewVpxFolder(request)).thenAcceptLater(check -> {
      if (id != checkId) {
        return;
      }
      if (selected && check.getError() == NewVpxFolder.Error.NOT_EMPTY && !StringUtils.isEmpty(check.getSuggestion())) {
        setFolder(check.getSuggestion());
        check(check.getSuggestion(), false);
        return;
      }
      if (folder == null) {
        setFolder(check.getFolder());
      }
      enableFolderSelection();
      if (check.getError() == null) {
        validFolder = check.getFolder();
      }
      errorLabel.setText(check.getError() != null ? getErrorText(check.getError()) : "");
      installBtn.setDisable(check.getError() != null);
    }).onErrorLater(e -> {
      LOG.error("Failed to check the installation folder: {}", e.getMessage(), e);
      if (id == checkId) {
        enableFolderSelection();
        errorLabel.setText(Messages.get("components.vpx.new_emulator.folder_check_failed"));
      }
    });
  }

  private void enableFolderSelection() {
    folderField.setDisable(false);
    folderBtn.setDisable(false);
  }

  private static String getErrorText(NewVpxFolder.Error error) {
    return Messages.get(switch (error) {
      case INVALID -> "components.vpx.new_emulator.folder_invalid";
      case NOT_EMPTY -> "components.vpx.new_emulator.folder_not_empty";
      case INSIDE_INSTALLATION -> "components.vpx.new_emulator.folder_inside_installation";
    });
  }
}
