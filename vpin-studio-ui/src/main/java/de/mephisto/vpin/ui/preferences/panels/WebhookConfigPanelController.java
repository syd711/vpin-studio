package de.mephisto.vpin.ui.preferences.panels;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.webhooks.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.collections.FXCollections;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

public class WebhookConfigPanelController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(WebhookConfigPanelController.class);

  private static final String[] PILL_VARIANTS = {"sm-pill-ok", "sm-pill-error", "sm-pill-unknown"};

  @FXML
  private Label titleLabel;

  @FXML
  private TextField endpointText;
  @FXML
  private Label endpointError;
  @FXML
  private TextField parametersText;
  @FXML
  private TextField headersText;
  @FXML
  private ComboBox<WebhookHttpMethod> methodCombo;
  @FXML
  private CheckBox createCheckbox;
  @FXML
  private CheckBox updateCheckbox;
  @FXML
  private CheckBox deleteCheckbox;
  @FXML
  private Button testBtn;
  @FXML
  private Label statusPill;
  @FXML
  private Label statusText;

  private Webhook webhook;
  private WebhookType webhookType;
  private WebhookSet webhookSet;
  private Runnable validationListener;

  @FXML
  private void onTest() {
    Webhook testHook = webhook.copy();
    applyValues(testHook);
    WebhookTestRequest request = new WebhookTestRequest();
    request.setSetUuid(webhookSet.getUuid());
    request.setSetName(webhookSet.getName());
    request.setType(webhookType);
    request.setEventType(WebhookEventType.update);
    request.setWebhook(testHook);

    testBtn.setDisable(true);
    showStatus("sm-pill-unknown", Messages.get("pref.webhook_config_panel.status_sending"), "");
    JFXFuture.supplyAsync(() -> client.getWebhooksService().test(request))
        .thenAcceptLater(result -> {
          testBtn.setDisable(!isEndpointValid());
          showResult(result);
        })
        .onErrorLater(e -> {
          testBtn.setDisable(!isEndpointValid());
          LOG.error("Webhook test failed: {}", e.getMessage(), e);
          showStatus("sm-pill-error", Messages.get("pref.webhook_config_panel.status_failed"), String.valueOf(e.getMessage()));
        });
  }

  public void setData(WebhookSet webhookSet, Webhook webhook, WebhookType webhookType, @Nullable WebhookDeliveryResult lastResult) {
    this.webhookSet = webhookSet;
    this.webhook = webhook;
    this.webhookType = webhookType;
    endpointText.setText(webhook.getEndpoint());
    parametersText.setText(webhook.toParameterString());
    headersText.setText(webhook.toHeaderString());
    methodCombo.setValue(webhook.getUpdateMethod());

    List<WebhookEventType> subscribe = webhook.getSubscribe();
    createCheckbox.setSelected(subscribe.contains(WebhookEventType.create));
    updateCheckbox.setSelected(subscribe.contains(WebhookEventType.update));
    deleteCheckbox.setSelected(subscribe.contains(WebhookEventType.delete));

    switch (webhookType) {
      case game:
        titleLabel.setText(Messages.get("pref.webhook_config_panel.games_webhook"));
        break;
      case score:
        titleLabel.setText(Messages.get("pref.webhook_config_panel.highscores_webhook"));
        deleteCheckbox.setVisible(false);
        createCheckbox.setVisible(false);
        break;
      case player:
        titleLabel.setText(Messages.get("pref.webhook_config_panel.players_webhook"));
        break;
      case pause:
        titleLabel.setText(Messages.get("pref.webhook_config_panel.game_pause"));
        deleteCheckbox.setVisible(false);
        createCheckbox.setVisible(false);
        break;
      case unpause:
        titleLabel.setText(Messages.get("pref.webhook_config_panel.game_unpause"));
        deleteCheckbox.setVisible(false);
        createCheckbox.setVisible(false);
        break;
      case launch:
        titleLabel.setText(Messages.get("pref.webhook_config_panel.table_launch"));
        deleteCheckbox.setVisible(false);
        createCheckbox.setVisible(false);
        break;
      case exit:
        titleLabel.setText(Messages.get("pref.webhook_config_panel.table_exit"));
        deleteCheckbox.setVisible(false);
        createCheckbox.setVisible(false);
        break;
    }

    if (lastResult != null) {
      showResult(lastResult);
    }
    else {
      showStatus("sm-pill-unknown", Messages.get("pref.webhook_config_panel.status_none"), "");
    }
    updateValidation();
  }

  public void setValidationListener(Runnable validationListener) {
    this.validationListener = validationListener;
  }

  /**
   * An empty endpoint is valid (the hook is not used), otherwise an http or https URL is required.
   */
  public boolean isValid() {
    return StringUtils.isBlank(endpointText.getText()) || isEndpointValid();
  }

  private boolean isEndpointValid() {
    return WebhookUtil.isValidEndpoint(endpointText.getText());
  }

  private void updateValidation() {
    endpointError.setVisible(!isValid());
    testBtn.setDisable(!isEndpointValid());
    if (validationListener != null) {
      validationListener.run();
    }
  }

  private void showResult(WebhookDeliveryResult result) {
    String time = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(result.getTimestamp()));
    String details = result.isTest() ? Messages.get("pref.webhook_config_panel.status_test_details", time, result.getMessage())
        : Messages.get("pref.webhook_config_panel.status_details", time, result.getEventType(), result.getMessage());
    if (result.isSuccess()) {
      showStatus("sm-pill-ok", Messages.get("pref.webhook_config_panel.status_ok"), details);
    }
    else {
      showStatus("sm-pill-error", Messages.get("pref.webhook_config_panel.status_failed"), details);
    }
  }

  private void showStatus(String pillVariant, String pillText, String text) {
    statusPill.getStyleClass().removeAll(PILL_VARIANTS);
    statusPill.getStyleClass().add(pillVariant);
    statusPill.setText(pillText);
    statusText.setText(text);
  }

  public void applyValues() {
    applyValues(webhook);
  }

  private void applyValues(Webhook target) {
    target.setEndpoint(StringUtils.trimToNull(endpointText.getText()));
    target.applyParameterString(parametersText.getText());
    target.applyHeaderString(headersText.getText());
    target.setUpdateMethod(methodCombo.getValue());

    List<WebhookEventType> subscriptions = new ArrayList<>();
    if (createCheckbox.isSelected()) {
      subscriptions.add(WebhookEventType.create);
    }
    if (updateCheckbox.isSelected()) {
      subscriptions.add(WebhookEventType.update);
    }
    if (deleteCheckbox.isSelected()) {
      subscriptions.add(WebhookEventType.delete);
    }
    target.setSubscribe(subscriptions);
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    deleteCheckbox.managedProperty().bindBidirectional(deleteCheckbox.visibleProperty());
    createCheckbox.managedProperty().bindBidirectional(createCheckbox.visibleProperty());
    updateCheckbox.managedProperty().bindBidirectional(updateCheckbox.visibleProperty());
    endpointError.managedProperty().bindBidirectional(endpointError.visibleProperty());
    endpointError.setVisible(false);

    methodCombo.setItems(FXCollections.observableArrayList(WebhookHttpMethod.values()));
    methodCombo.setValue(WebhookHttpMethod.PUT);
    methodCombo.disableProperty().bind(updateCheckbox.selectedProperty().not());

    endpointText.textProperty().addListener((obs, o, n) -> updateValidation());
  }
}
