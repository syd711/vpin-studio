package de.mephisto.vpin.ui.components.emulators.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.emulators.EmulatorTemplate;
import de.mephisto.vpin.restclient.emulators.EmulatorValidation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.system.FolderRepresentation;
import de.mephisto.vpin.ui.util.FolderChooserDialog;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.ResourceBundle;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;

public class DialogNewEmulatorController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(DialogNewEmulatorController.class);

  @FXML
  private Button installBtn;

  @FXML
  private Button cancelBtn;

  @FXML
  private ComboBox<EmulatorTypeModel> emulatorTypeComboBox;

  @FXML
  private TextField nameField;

  @FXML
  private Label validationTitle;

  @FXML
  private Label validationText;

  @FXML
  private Label errorTitle;

  @FXML
  private Label errorText;

  @FXML
  private VBox errorContainer;

  @FXML
  private VBox infoContainer;

  @FXML
  private Label folderLabel;

  @FXML
  private HBox folderBox;

  @FXML
  private TextField folderField;

  @FXML
  private Button folderBtn;

  private GameEmulatorRepresentation validatedEmulator;

  private int validationId = 0;

  @FXML
  private void onCancelClick(ActionEvent e) {
    validatedEmulator = null;
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onInstall(ActionEvent event) {
    validatedEmulator.setName(nameField.getText());

    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    errorContainer.managedProperty().bindBidirectional(errorContainer.visibleProperty());
    infoContainer.managedProperty().bindBidirectional(infoContainer.visibleProperty());
    folderLabel.managedProperty().bind(folderLabel.visibleProperty());
    folderBox.managedProperty().bind(folderBox.visibleProperty());
    installBtn.setDisable(true);

    errorContainer.setVisible(false);
    // the other modes detect the installation or are configured in the emulator form
    folderLabel.setVisible(Features.IS_STANDALONE);
    folderBox.setVisible(Features.IS_STANDALONE);
    folderBtn.setDisable(true);

    ArrayList<EmulatorType> emulatorTypes = new ArrayList<>(Arrays.asList(EmulatorType.values()));
    emulatorTypes.remove(EmulatorType.OTHER);
    emulatorTypes.remove(EmulatorType.ZenFX2);
    List<EmulatorTypeModel> collect = emulatorTypes.stream().map(EmulatorTypeModel::new).collect(Collectors.toList());
    int vpxIndex = emulatorTypes.indexOf(EmulatorType.VisualPinball);
    collect.add(vpxIndex + 1, new EmulatorTypeModel(EmulatorTemplate.VPX_109));
    emulatorTypeComboBox.setItems(FXCollections.observableList(collect));

    emulatorTypeComboBox.valueProperty().addListener((observable, oldValue, model) -> {
      if (model == null) {
        return;
      }
      nameField.setText(model.toString());
      folderField.setText("");
      folderBtn.setDisable(false);
      validate(() -> model.template != null
          ? client.getEmulatorService().validate(model.template)
          : client.getEmulatorService().validate(model.emulatorType), true);
    });
  }

  /**
   * Standalone mode: the user confirms the detected installation folder or selects another one.
   */
  @FXML
  private void onFolderSelect() {
    EmulatorTypeModel model = emulatorTypeComboBox.getValue();
    FolderRepresentation folder = FolderChooserDialog.open(StringUtils.trimToNull(folderField.getText()));
    if (model == null || folder == null) {
      return;
    }
    folderField.setText(folder.getPath());
    validate(() -> client.getEmulatorService().validateInstallation(model.emulatorType, folder.getPath()), false);
  }

  private void validate(Supplier<EmulatorValidation> request, boolean typeChanged) {
    // the user may select another type or folder before the server has answered
    int id = ++validationId;
    validatedEmulator = null;
    installBtn.setDisable(true);

    JFXFuture.supplyAsync(request).thenAcceptLater(validation -> {
      if (id == validationId) {
        showValidation(validation);
        if (typeChanged) {
          nameField.selectAll();
          nameField.requestFocus();
        }
      }
    }).onErrorLater(e -> {
      LOG.error("Emulator validation failed: {}", e.getMessage(), e);
      if (id == validationId) {
        showError(Messages.get("components.emulators.new_emulator.emulator_validation_failed"), e.getMessage());
      }
    });
  }

  private void showValidation(EmulatorValidation validation) {
    if (validation.getErrorTitle() != null) {
      showError(validation.getErrorTitle(), validation.getErrorText());
      return;
    }

    validatedEmulator = validation.getGameEmulator();
    infoContainer.setVisible(true);
    errorContainer.setVisible(false);

    EmulatorType type = validatedEmulator.getType();
    if (Features.IS_STANDALONE) {
      showStandaloneValidation(type, validation);
    }
    else {
      installBtn.setDisable(false);
      validationTitle.setText(Messages.get("components.emulators.new_emulator.validation_successful"));
      validationText.setText(Messages.get(type.isPupGameImportSupported()
          ? "components.emulators.new_emulator.the_games_of_this_emulator_type_will_be"
          : "components.emulators.new_emulator.you_can_setup_the_emulator_and_continue_with"));
    }
    resizeToContent();
  }

  private void showStandaloneValidation(EmulatorType type, EmulatorValidation validation) {
    String folder = validatedEmulator.getInstallationDirectory();
    boolean folderSelected = !StringUtils.isEmpty(folder);
    folderField.setText(StringUtils.defaultString(folder));
    installBtn.setDisable(!folderSelected);

    boolean warning = !folderSelected || validation.isExecutableMissing() || type == EmulatorType.PinballArcade;
    validationTitle.setText(Messages.get(warning
        ? "components.emulators.new_emulator.information"
        : "components.emulators.new_emulator.validation_successful"));

    List<String> texts = new ArrayList<>();
    if (!folderSelected) {
      texts.add(Messages.get("components.emulators.new_emulator.select_installation_folder"));
    }
    else if (type != EmulatorType.PinballArcade) {
      texts.add(Messages.get("components.emulators.new_emulator.tables_found", validation.getGameCount()));
    }
    if (type == EmulatorType.PinballArcade) {
      texts.add(Messages.get("components.emulators.new_emulator.tables_unknown"));
    }
    if (validation.isExecutableMissing()) {
      texts.add(Messages.get("components.emulators.new_emulator.executable_missing"));
    }
    validationText.setText(String.join("\n", texts));
  }

  private void showError(String title, String text) {
    validatedEmulator = null;
    installBtn.setDisable(true);
    infoContainer.setVisible(false);
    errorContainer.setVisible(true);
    errorTitle.setText(title);
    errorText.setText(text);
    resizeToContent();
  }

  /**
   * The texts have a different number of lines.
   */
  private void resizeToContent() {
    Platform.runLater(() -> {
      if (installBtn.getScene() != null && installBtn.getScene().getWindow() != null) {
        installBtn.getScene().getWindow().sizeToScene();
      }
    });
  }

  @Override
  public void onDialogCancel() {
    validatedEmulator = null;
  }

  public GameEmulatorRepresentation getValidatedEmulator() {
    return validatedEmulator;
  }

  static class EmulatorTypeModel {
    private final EmulatorType emulatorType;
    private final EmulatorTemplate template;

    EmulatorTypeModel(EmulatorType emulatorType) {
      this.emulatorType = emulatorType;
      this.template = null;
    }

    EmulatorTypeModel(EmulatorTemplate template) {
      this.emulatorType = template.getEmulatorType();
      this.template = template;
    }

    @Override
    public String toString() {
      return template != null ? template.getLabel() : emulatorType.folderName();
    }
  }
}
