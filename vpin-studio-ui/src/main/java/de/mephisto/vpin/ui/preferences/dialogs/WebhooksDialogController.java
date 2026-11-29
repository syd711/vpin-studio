package de.mephisto.vpin.ui.preferences.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.webhooks.WebhookDeliveryResult;
import de.mephisto.vpin.restclient.webhooks.WebhookSet;
import de.mephisto.vpin.restclient.webhooks.WebhookSettings;
import de.mephisto.vpin.restclient.webhooks.WebhookType;
import de.mephisto.vpin.ui.preferences.panels.WebhookConfigPanelController;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URL;
import java.util.*;

import static de.mephisto.vpin.ui.Studio.client;

public class WebhooksDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(WebhooksDialogController.class);

  @FXML
  private Button saveBtn;

  @FXML
  private VBox hookList;

  @FXML
  private CheckBox enabledCheckbox;

  @FXML
  private TextField nameField;

  /**
   * The edited copy, the original set is only replaced on save.
   */
  private WebhookSet webhookSet;

  private final List<WebhookConfigPanelController> webhookPanelsControllers = new ArrayList<>();

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onSaveClick(ActionEvent e) {
    webhookSet.setName(nameField.getText().trim());
    webhookSet.setEnabled(enabledCheckbox.isSelected());
    for (WebhookConfigPanelController webhookPanelsController : webhookPanelsControllers) {
      webhookPanelsController.applyValues();
    }

    //re-read the stored settings so that changes made in the meantime (e.g. through the REST API) are kept
    client.getPreferenceService().clearCache(PreferenceNames.WEBHOOK_SETTINGS);
    WebhookSettings webhookSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.WEBHOOK_SETTINGS, WebhookSettings.class);
    List<WebhookSet> sets = new ArrayList<>(webhookSettings.getSets());
    int index = sets.indexOf(webhookSet);
    if (index >= 0) {
      sets.set(index, webhookSet);
    }
    else {
      sets.add(webhookSet);
    }
    webhookSettings.setSets(sets);
    client.getPreferenceService().setJsonPreference(webhookSettings);

    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void onDialogCancel() {

  }

  public void setData(@NonNull WebhookSettings webhookSettings, @Nullable WebhookSet set) {
    if (set == null) {
      webhookSet = new WebhookSet();
      webhookSet.setName("Webhooks");
    }
    else {
      webhookSet = set.copy();
    }
    if (StringUtils.isBlank(webhookSet.getUuid())) {
      webhookSet.setUuid(UUID.randomUUID().toString());
    }

    nameField.setText(webhookSet.getName());
    enabledCheckbox.setSelected(webhookSet.isEnabled());

    Map<WebhookType, WebhookDeliveryResult> lastResults = new HashMap<>();
    try {
      for (WebhookDeliveryResult result : client.getWebhooksService().getStatus()) {
        if (Objects.equals(result.getSetUuid(), webhookSet.getUuid()) && result.getType() != null) {
          lastResults.put(result.getType(), result);
        }
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to read the webhook status: {}", e.getMessage());
    }

    for (WebhookType type : List.of(WebhookType.game, WebhookType.score, WebhookType.player, WebhookType.pause, WebhookType.unpause, WebhookType.launch, WebhookType.exit)) {
      addWebhookPanel(type, lastResults.get(type));
    }
    validate();
  }

  private void addWebhookPanel(WebhookType webhookType, @Nullable WebhookDeliveryResult lastResult) {
    try {
      FXMLLoader loader = new FXMLLoader(WebhookConfigPanelController.class.getResource("webhook-config-panel.fxml"));
      loader.setResources(Messages.getBundle());
      Parent builtInRoot = loader.load();
      WebhookConfigPanelController controller = loader.getController();
      webhookPanelsControllers.add(controller);
      controller.setData(webhookSet, webhookSet.getWebhook(webhookType), webhookType, lastResult);
      controller.setValidationListener(this::validate);
      hookList.getChildren().add(builtInRoot);
    }
    catch (IOException e) {
      LOG.error("Failed to load webhook panel: " + e.getMessage(), e);
    }
  }

  private void validate() {
    boolean valid = !StringUtils.isBlank(nameField.getText()) && webhookPanelsControllers.stream().allMatch(WebhookConfigPanelController::isValid);
    saveBtn.setDisable(!valid);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    saveBtn.setDisable(true);
    nameField.textProperty().addListener((observable, oldValue, newValue) -> {
      if (webhookSet != null) {
        validate();
      }
    });
  }
}
