package de.mephisto.vpin.ui.preferences.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.assets.AssetLookupStrategy;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.connectors.assets.TableAssetSourceType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.ui.Studio;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableAssetSourceWebAssetDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(TableAssetSourceWebAssetDialogController.class);

  @FXML
  private Button saveBtn;

  @FXML
  private TextField nameField;

  @FXML
  private CheckBox enabledCheckbox;

  @FXML
  private VBox apiKeyBox;

  @FXML
  private PasswordField apiKeyField;

  @FXML
  private Button testBtn;

  @FXML
  private Hyperlink apiKeyLink;

  @FXML
  private VBox screensPanel;

  @FXML
  private VBox screensBox;

  private final List<CheckBox> screenCheckboxes = new ArrayList<>();
  private TableAssetSource source;
  private boolean apiKeyRequired = false;
  private boolean testing = false;

  @FXML
  private void onCancelClick(ActionEvent e) {
    this.source = null;
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onApiKeyLink() {
    Studio.browse(apiKeyLink.getText());
  }

  @FXML
  private void onApiKeyTest(ActionEvent event) {
    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();
    testApiKey(stage, () -> WidgetFactory.showInformation(stage, Messages.get("dialog.api_key"), Messages.get("dialog.api_key_validation_successful")));
  }

  @FXML
  private void onSaveClick(ActionEvent event) {
    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();
    // a key that is already in use is not tested again, so the source can still be edited while the server is offline
    boolean keyInUse = source.isEnabled() && getApiKey().equals(source.getApiKey());
    if (apiKeyRequired && enabledCheckbox.isSelected() && !keyInUse) {
      testApiKey(stage, () -> save(stage));
    }
    else {
      save(stage);
    }
  }

  private void testApiKey(Stage stage, Runnable onSuccess) {
    TableAssetSource testSource = new TableAssetSource();
    testSource.setType(source.getType());
    testSource.setLocation(source.getLocation());
    testSource.setApiKey(getApiKey());

    setTesting(true);
    JFXFuture.supplyAsync(() -> client.getAssetSourcesService().testAssetSource(testSource))
        .onErrorSupply(e -> {
          LOG.error("API key test failed: {}", e.getMessage(), e);
          return false;
        })
        .thenAcceptLater(valid -> {
          setTesting(false);
          if (!stage.isShowing()) {
            return;
          }
          if (valid) {
            onSuccess.run();
          }
          else {
            WidgetFactory.showAlert(stage, Messages.get("dialog.api_key_validation_failed"), Messages.get("pref.asset_source_web_asset.api_key_test_failed"));
          }
        });
  }

  private void setTesting(boolean testing) {
    this.testing = testing;
    validateInput();
  }

  private String getApiKey() {
    return StringUtils.trimToEmpty(apiKeyField.getText());
  }

  private void save(Stage stage) {
    if (apiKeyRequired) {
      this.source.setApiKey(StringUtils.trimToNull(apiKeyField.getText()));
    }
    this.source.setName(nameField.getText().trim());
    this.source.setEnabled(enabledCheckbox.isSelected());
    this.source.setLookupStrategy(AssetLookupStrategy.screens);

    List<String> screens = this.screenCheckboxes.stream().filter(CheckBox::isSelected).map(c -> {
      VPinScreen screen = (VPinScreen) c.getUserData();
      return screen.name();
    }).collect(Collectors.toList());
    this.source.setSupportedScreens(screens);

    try {
      client.getAssetSourcesService().saveAssetSource(source);
    }
    catch (Exception e) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_saving_media_source", e.getMessage()));
    }

    stage.close();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    apiKeyBox.managedProperty().bind(apiKeyBox.visibleProperty());
    apiKeyBox.setVisible(false);
    apiKeyField.textProperty().addListener((observableValue, s, t1) -> validateInput());
    enabledCheckbox.selectedProperty().addListener((observableValue, s, t1) -> validateInput());

    nameField.textProperty().addListener((observableValue, s, t1) -> {
      source.setName(t1);
      validateInput();
    });
    this.validateInput();
    this.nameField.requestFocus();
  }

  private void setCheckboxesDisabled(boolean b) {
    screenCheckboxes.forEach(c -> c.setDisable(b));
  }

  private void validateInput() {
    String name = nameField.getText();
    boolean keyMissing = apiKeyRequired && getApiKey().isEmpty();
    testBtn.setDisable(testing || keyMissing);
    saveBtn.setDisable(testing || StringUtils.isEmpty(name) || (keyMissing && enabledCheckbox.isSelected()));
  }

  @Override
  public void onDialogCancel() {
    this.source = null;
  }

  public void setSource(TableAssetSource source) {
    this.source = source;
    nameField.setText(source.getName());
    enabledCheckbox.setSelected(source.isEnabled());

    apiKeyRequired = TableAssetSourceType.VPinPlayMedia.equals(source.getType());
    apiKeyBox.setVisible(apiKeyRequired);
    if (apiKeyRequired) {
      apiKeyField.setText(StringUtils.defaultString(source.getApiKey()));
      apiKeyLink.setText(source.getLocation());
    }

    for (VPinScreen screen : VPinScreen.values()) {
      CheckBox checkBox = new CheckBox(screen.name());
      checkBox.getStyleClass().add("sm-text");
      checkBox.setUserData(screen);
      checkBox.setSelected(source.getSupportedScreens().contains(screen.name()));
      screensPanel.getChildren().add(checkBox);
      screenCheckboxes.add(checkBox);
    }

    validateInput();
  }
}
