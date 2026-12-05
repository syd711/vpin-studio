package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.connectors.wovp.models.ApiKeyValidationResponse;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.restclient.wovp.WOVPSettings;
import de.mephisto.vpin.restclient.wovp.WovpStatus;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.tags.TagField;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.ListChangeListener;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

public class WOVPPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(WOVPPreferencesController.class);

  /**
   * Width of the name column of the player rows, so that the key fields line up.
   */
  private static final double NAME_WIDTH = 170;
  private static final double STATUS_WIDTH = 160;

  private final Debouncer debouncer = new Debouncer();

  @FXML
  private Button invalidateAllBtn;

  @FXML
  private VBox playersBox;

  @FXML
  private VBox unassignedBox;

  @FXML
  private VBox unassignedList;

  @FXML
  private CheckBox subscriptionCheckbox;

  @FXML
  private CheckBox addInputCheckbox;

  @FXML
  private CheckBox badgeCheckbox;

  @FXML
  private CheckBox resetCheckbox;

  @FXML
  private CheckBox autoPatchCheckbox;

  @FXML
  private Pane tagPane;

  @FXML
  private CheckBox taggingEnabledCheckbox;

  private WOVPSettings wovpSettings;

  private List<PlayerRepresentation> players = List.of();

  /**
   * The status pill of each player row, by player id.
   */
  private final java.util.Map<Long, Label> playerPills = new java.util.HashMap<>();

  @FXML
  private void onClearCache() {
    invalidateAllBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> {
      return client.getWovpService().clearCache();
    }).thenAcceptLater(success -> {
      invalidateAllBtn.setDisable(false);
      refreshStatus(true);
    });
  }

  @FXML
  private void onLink(ActionEvent event) {
    Hyperlink link = (Hyperlink) event.getSource();
    String linkText = link.getText();
    Desktop desktop = Desktop.isDesktopSupported() ? Desktop.getDesktop() : null;
    if (linkText != null && linkText.startsWith("http") && desktop != null && desktop.isSupported(Desktop.Action.BROWSE)) {
      try {
        desktop.browse(new URI(linkText));
      }
      catch (Exception e) {
        LOG.error("Failed to open link: " + e.getMessage());
      }
    }
  }

  @FXML
  private void onPauseMenuLink(ActionEvent event) {
    PreferencesController.navigate("pause-menu");
  }

  /**
   * Loads the players and builds one row per player, then shows the WOVP accounts of the keys.
   */
  private void refreshPlayers() {
    JFXFuture.supplyAsync(() -> client.getPlayerService().getPlayers())
        .thenAcceptLater(result -> {
          players = new ArrayList<>(result);
          buildPlayerRows();
          refreshStatus(false);
        })
        .onErrorLater(e -> LOG.error("Failed to load the players: {}", e.getMessage(), e));
  }

  private void buildPlayerRows() {
    playersBox.getChildren().clear();
    playerPills.clear();
    if (players.isEmpty()) {
      playersBox.getChildren().add(createEmptyState());
      return;
    }
    for (PlayerRepresentation player : players) {
      playersBox.getChildren().add(createPlayerRow(player));
    }
  }

  private HBox createEmptyState() {
    FontIcon icon = new FontIcon("mdi2a-account-multiple-outline");
    icon.setIconSize(18);
    icon.getStyleClass().add("c-icon-muted");
    Label title = new Label(Messages.get("pref.wovp.no_players_title"));
    title.getStyleClass().add("sm-text-bold");
    Label hint = new Label(Messages.get("pref.wovp.no_players_hint"));
    hint.getStyleClass().add("sm-hint");
    hint.setWrapText(true);
    HBox box = new HBox(12, icon, new VBox(2, title, hint));
    box.setAlignment(Pos.CENTER_LEFT);
    box.getStyleClass().add("sm-empty-state");
    return box;
  }

  private HBox createPlayerRow(PlayerRepresentation player) {
    Label name = new Label(player.getName());
    name.getStyleClass().add("sm-text-bold");
    Label initials = new Label(StringUtils.defaultString(player.getInitials()));
    initials.getStyleClass().add("sm-hint");
    VBox nameBox = new VBox(0, name, initials);
    nameBox.setMinWidth(NAME_WIDTH);
    nameBox.setPrefWidth(NAME_WIDTH);
    nameBox.setMaxWidth(NAME_WIDTH);

    TextField keyField = new TextField(StringUtils.defaultString(player.getWovpApiKey()));
    keyField.setPromptText(Messages.get("pref.wovp.enter_the_api_key_here"));
    keyField.setMaxWidth(Double.MAX_VALUE);
    HBox.setHgrow(keyField, Priority.ALWAYS);

    Label pill = WovpAccountUI.createPill();
    playerPills.put(player.getId(), pill);
    HBox statusBox = new HBox(pill);
    statusBox.setAlignment(Pos.CENTER_LEFT);
    statusBox.setMinWidth(STATUS_WIDTH);
    statusBox.setPrefWidth(STATUS_WIDTH);
    statusBox.setMaxWidth(STATUS_WIDTH);

    Button testBtn = createIconButton("bi-shield-check", Messages.get("pref.wovp.test_api_key"));
    testBtn.disableProperty().bind(keyField.textProperty().isEmpty());
    testBtn.setOnAction(e -> testApiKey(keyField.getText(), pill));

    keyField.textProperty().addListener((observable, oldValue, newValue) -> {
      WovpAccountUI.clear(pill);
      debouncer.debounce("apiKey" + player.getId(), () -> saveApiKey(player, newValue), 500);
    });

    HBox row = new HBox(10, nameBox, keyField, statusBox, testBtn);
    row.setAlignment(Pos.CENTER_LEFT);
    row.getStyleClass().add("sm-row");
    row.setPadding(new Insets(6, 10, 6, 10));
    return row;
  }

  private void saveApiKey(PlayerRepresentation player, @Nullable String apiKey) {
    String key = StringUtils.trimToNull(apiKey);
    if (Objects.equals(key, StringUtils.trimToNull(player.getWovpApiKey()))) {
      return;
    }
    player.setWovpApiKey(key);
    try {
      //the server validates a new key with WOVP while saving
      client.getPlayerService().savePlayer(player);
      PreferencesController.markDirty(PreferenceType.competitionSettings);
      refreshStatus(false);
    }
    catch (Exception e) {
      LOG.error("Failed to save the WOVP API key of {}: {}", player.getName(), e.getMessage(), e);
      javafx.application.Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage()));
    }
  }

  private void testApiKey(String apiKey, Label pill) {
    String key = StringUtils.trimToNull(apiKey);
    if (key == null) {
      return;
    }
    JFXFuture.supplyAsync(() -> client.getWovpService().test(key))
        .thenAcceptLater(response -> {
          WovpAccountUI.showValidation(pill, response);
          if (response == null || !response.isSuccess()) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.api_key_validation_failed"), WovpAccountUI.getValidationFailure(response));
          }
        });
  }

  /**
   * Shows the WOVP accounts of the players and the keys that are not assigned to a player.
   *
   * @param reload drops the client's cached accounts first
   */
  private void refreshStatus(boolean reload) {
    if (reload) {
      client.getWovpService().invalidateApiKeyPlayers();
    }
    JFXFuture.supplyAsync(() -> client.getWovpService().getApiKeyPlayers())
        .thenAcceptLater(this::showStatus)
        .onErrorLater(e -> LOG.error("Failed to read the WOVP accounts: {}", e.getMessage(), e));
  }

  private void showStatus(List<WovpStatus.WovpApiKeyStatus> statuses) {
    for (java.util.Map.Entry<Long, Label> entry : playerPills.entrySet()) {
      WovpStatus.WovpApiKeyStatus status = statuses.stream().filter(s -> entry.getKey().equals(s.getStudioPlayerId())).findFirst().orElse(null);
      WovpAccountUI.showStatus(entry.getValue(), status);
    }

    unassignedList.getChildren().clear();
    for (WovpStatus.WovpApiKeyStatus status : statuses) {
      if (status.getStudioPlayerId() == null && status.getIndex() > 0) {
        unassignedList.getChildren().add(createUnassignedRow(status));
      }
    }
    unassignedBox.setVisible(!unassignedList.getChildren().isEmpty());
  }

  private HBox createUnassignedRow(WovpStatus.WovpApiKeyStatus status) {
    int index = status.getIndex();
    Label name = new Label(Messages.get("pref.wovp.unassigned_key", index));
    name.getStyleClass().add("sm-text-bold");
    name.setMinWidth(NAME_WIDTH);
    name.setPrefWidth(NAME_WIDTH);

    Label key = new Label(maskKey(wovpSettings.getApiKey(index)));
    key.getStyleClass().add("sm-mono");
    key.setMaxWidth(Double.MAX_VALUE);
    HBox.setHgrow(key, Priority.ALWAYS);

    Label pill = WovpAccountUI.createPill();
    WovpAccountUI.showStatus(pill, status);
    HBox statusBox = new HBox(pill);
    statusBox.setAlignment(Pos.CENTER_LEFT);
    statusBox.setMinWidth(STATUS_WIDTH);
    statusBox.setPrefWidth(STATUS_WIDTH);

    ComboBox<PlayerRepresentation> playerCombo = new ComboBox<>();
    playerCombo.setPromptText(Messages.get("pref.wovp.assign_to_player"));
    playerCombo.getItems().setAll(players.stream().filter(p -> StringUtils.isBlank(p.getWovpApiKey())).toList());
    playerCombo.setDisable(playerCombo.getItems().isEmpty());
    playerCombo.setCellFactory(list -> new PlayerCell());
    playerCombo.setButtonCell(new PlayerCell());
    playerCombo.setPrefWidth(180);
    playerCombo.valueProperty().addListener((observable, oldValue, player) -> {
      if (player != null) {
        assignApiKey(index, player);
      }
    });

    Button removeBtn = createIconButton("mdi2d-delete-outline", Messages.get("pref.wovp.remove_api_key"));
    removeBtn.setOnAction(e -> removeApiKey(index));

    HBox row = new HBox(10, name, key, statusBox, playerCombo, removeBtn);
    row.setAlignment(Pos.CENTER_LEFT);
    row.getStyleClass().add("sm-row");
    row.setPadding(new Insets(6, 10, 6, 10));
    return row;
  }

  private void assignApiKey(int index, PlayerRepresentation player) {
    JFXFuture.supplyAsync(() -> client.getWovpService().assignApiKey(index, player.getId()))
        .thenAcceptLater(success -> {
          //the server has changed the settings and the player
          wovpSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
          PreferencesController.markDirty(PreferenceType.competitionSettings);
          refreshPlayers();
        })
        .onErrorLater(e -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage()));
  }

  private void removeApiKey(int index) {
    wovpSettings.setApiKey(index, null);
    wovpSettings.setApiKeyEnabled(index, true);
    try {
      client.getPreferenceService().setJsonPreference(wovpSettings);
      PreferencesController.markDirty(PreferenceType.competitionSettings);
    }
    catch (Exception e) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
    }
    refreshStatus(true);
  }

  private static Button createIconButton(String iconLiteral, String tooltip) {
    FontIcon icon = new FontIcon(iconLiteral);
    icon.setIconSize(16);
    icon.getStyleClass().add("c-icon-white");
    Button button = new Button();
    button.setGraphic(icon);
    button.getStyleClass().addAll("sm-button", "sm-button-icon");
    button.setTooltip(new Tooltip(tooltip));
    return button;
  }

  /**
   * Only the start of a key is shown.
   */
  private static String maskKey(@Nullable String apiKey) {
    String key = StringUtils.trimToEmpty(apiKey);
    return key.length() > 8 ? key.substring(0, 8) + "…" : key;
  }

  private static class PlayerCell extends ListCell<PlayerRepresentation> {
    @Override
    protected void updateItem(PlayerRepresentation item, boolean empty) {
      super.updateItem(item, empty);
      setText(empty || item == null ? null : item.getName() + (item.getInitials() != null ? " (" + item.getInitials() + ")" : ""));
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    wovpSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);

    unassignedBox.managedProperty().bind(unassignedBox.visibleProperty());
    unassignedBox.setVisible(false);
    refreshPlayers();

    subscriptionCheckbox.setSelected(wovpSettings.isEnabled());
    subscriptionCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      wovpSettings.setEnabled(newValue);
      try {
        client.getPreferenceService().setJsonPreference(wovpSettings);
        PreferencesController.markDirty(PreferenceType.competitionSettings);
      }
      catch (Exception e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      }
    });

    addInputCheckbox.setSelected(wovpSettings.isAllowAdditionalInput());
    addInputCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      wovpSettings.setAllowAdditionalInput(newValue);
      try {
        client.getPreferenceService().setJsonPreference(wovpSettings);
        PreferencesController.markDirty(PreferenceType.competitionSettings);
      }
      catch (Exception e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      }
    });

    badgeCheckbox.setSelected(wovpSettings.isBadgeEnabled());
    badgeCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      wovpSettings.setBadgeEnabled(newValue);
      try {
        client.getPreferenceService().setJsonPreference(wovpSettings);
        PreferencesController.markDirty(PreferenceType.competitionSettings);
      }
      catch (Exception e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      }
    });

    resetCheckbox.setSelected(wovpSettings.isResetHighscores());
    resetCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      wovpSettings.setResetHighscores(newValue);
      try {
        client.getPreferenceService().setJsonPreference(wovpSettings);
        PreferencesController.markDirty(PreferenceType.competitionSettings);
      }
      catch (Exception e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      }
    });

    autoPatchCheckbox.setSelected(wovpSettings.isAutoPatchTables());
    autoPatchCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      wovpSettings.setAutoPatchTables(newValue);
      try {
        client.getPreferenceService().setJsonPreference(wovpSettings);
        PreferencesController.markDirty(PreferenceType.competitionSettings);
      }
      catch (Exception e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      }
    });

    List<String> suggestions = client.getTaggingService().getTags();
    TagField tagField = new TagField(suggestions);
    tagField.setInputDisabled(!wovpSettings.isTaggingEnabled());
    tagField.setAllowCustomTags(true);
    tagField.setPreferredWidth(500);
    tagField.setTags(wovpSettings.getTags());
    tagField.addListener(new ListChangeListener<String>() {
      @Override
      public void onChanged(Change<? extends String> c) {
        List<String> list = (List<String>) c.getList();
        wovpSettings.setTags(new ArrayList<>(list));
        client.getPreferenceService().setJsonPreference(wovpSettings);
      }
    });
    tagPane.getChildren().add(tagField);

    taggingEnabledCheckbox.setSelected(wovpSettings.isTaggingEnabled());
    taggingEnabledCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        wovpSettings.setTaggingEnabled(newValue);
        tagField.setInputDisabled(!newValue);
        client.getPreferenceService().setJsonPreference(wovpSettings);
      }
    });
  }
}
