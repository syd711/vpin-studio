package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.discord.DiscordBotStatus;
import de.mephisto.vpin.restclient.discord.DiscordChannel;
import de.mephisto.vpin.restclient.discord.DiscordServer;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.preferences.dialogs.PreferencesDialogs;
import de.mephisto.vpin.ui.util.ThemeColors;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

public class DiscordBotPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(DiscordBotPreferencesController.class);

  @FXML
  private Label botTokenLabel;

  @FXML
  private Label botNameLabel;

  @FXML
  private Button resetBtn;

  @FXML
  private ComboBox<DiscordServer> serverCombo;

  @FXML
  private ComboBox<DiscordChannel> channelCombo;

  @FXML
  private ComboBox<DiscordChannel> tableUpdatesCombo;

  @FXML
  private CheckBox activityEnabledCheckbox;

  @FXML
  private VBox allowListPane;

  @FXML
  private CheckBox commandsEnabledCheckbox;

  @FXML
  private Button selectUsersBtn;

  @FXML
  private Button validateBtn;

  /**
   * Set while the controls are filled programmatically, so the change listeners don't write preferences.
   */
  private boolean updating = false;

  /**
   * Everything the page shows, loaded off the JavaFX thread.
   */
  private record BotState(String maskedToken, DiscordBotStatus status, List<DiscordServer> servers, long serverId,
                          List<DiscordChannel> channels, long channelId, long updatesChannelId) {
  }

  @FXML
  private void onReset() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_token"), Messages.get("dialog.delete_this_discord_bot_token"),
        Messages.get("dialog.if_you_haven_t_stored_it_elsewhere"),
        Messages.get("dialog.delete_token"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      setControlsDisabled(true);
      JFXFuture.runAsync(() -> {
            client.getPreferenceService().setPreference(PreferenceNames.DISCORD_BOT_TOKEN, "");
            client.getPreferenceService().setPreference(PreferenceNames.DISCORD_GUILD_ID, "");
            client.getPreferenceService().setPreference(PreferenceNames.DISCORD_CHANNEL_ID, "");
            client.getPreferenceService().setPreference(PreferenceNames.DISCORD_UPDATES_CHANNEL_ID, "");
          })
          .thenLater(this::refresh)
          .onErrorLater(this::showError);
    }
  }

  @FXML
  private void onValidate() {
    validateBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> {
          client.getDiscordService().clearCache();
          return client.getDiscordService().validateSettings();
        })
        .thenAcceptLater(status -> {
          validateBtn.setDisable(false);
          if (status.getError() != null) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.issues_detected"), Messages.get("dialog.there_have_been_issues_detected_with_you"), status.getError());
          }
          else {
            WidgetFactory.showInformation(Studio.stage, Messages.get("common.information"), Messages.get("dialog.no_issues_found"));
          }
          refresh();
        })
        .onErrorLater(e -> {
          validateBtn.setDisable(false);
          showError(e);
        });
  }

  @FXML
  private void onUserSelect() {
    PreferencesDialogs.openBotWhitelistDialog(this);
  }

  /**
   * Changing the token keeps the server and channel selection: rotating the token of the same bot is the common case.
   * The selection is only validated afterwards.
   */
  @FXML
  private void onTokenEdit() {
    String token = WidgetFactory.showInputDialog(Studio.stage, Messages.get("dialog.discord_bot_token"), Messages.get("dialog.discord_bot_token"),
        Messages.get("dialog.paste_the_bot_token_copied_from_the"), null, "");
    if (StringUtils.isBlank(token)) {
      return;
    }

    setControlsDisabled(true);
    JFXFuture.supplyAsync(() -> {
          client.clearDiscordCache();
          client.getPreferenceService().setPreference(PreferenceNames.DISCORD_BOT_TOKEN, token.trim());
          return client.getDiscordService().validateSettings();
        })
        .thenAcceptLater(status -> {
          if (status.getError() != null) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.invalid_bot_configuration_found_check_your_token"), Messages.get("msg.error", String.valueOf(status.getError())));
          }
          refresh();
        })
        .onErrorLater(this::showError);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    setControlsDisabled(true);

    commandsEnabledCheckbox.selectedProperty().addListener((obs, oldValue, newValue) -> {
      selectUsersBtn.setDisable(!newValue);
      if (!updating) {
        client.getPreferenceService().setPreference(PreferenceNames.DISCORD_BOT_COMMANDS_ENABLED, newValue);
      }
    });

    activityEnabledCheckbox.selectedProperty().addListener((obs, oldValue, newValue) -> {
      if (!updating) {
        client.getPreferenceService().setPreference(PreferenceNames.DISCORD_BOT_ACTIVITY_ENABLED, newValue);
      }
    });

    serverCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (updating) {
        return;
      }
      // the channels belong to the previous server
      client.getPreferenceService().setPreference(PreferenceNames.DISCORD_GUILD_ID, newValue != null ? newValue.getId() : "");
      client.getPreferenceService().setPreference(PreferenceNames.DISCORD_CHANNEL_ID, "");
      client.getPreferenceService().setPreference(PreferenceNames.DISCORD_UPDATES_CHANNEL_ID, "");
      refresh();
    });

    channelCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (!updating) {
        client.getPreferenceService().setPreference(PreferenceNames.DISCORD_CHANNEL_ID, newValue != null ? newValue.getId() : "");
      }
    });

    tableUpdatesCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (!updating) {
        client.getPreferenceService().setPreference(PreferenceNames.DISCORD_UPDATES_CHANNEL_ID, newValue != null ? newValue.getId() : "");
      }
    });

    updating = true;
    try {
      boolean commandsEnabled = client.getPreferenceService().getPreference(PreferenceNames.DISCORD_BOT_COMMANDS_ENABLED).getBooleanValue();
      commandsEnabledCheckbox.setSelected(commandsEnabled);
      selectUsersBtn.setDisable(!commandsEnabled);
      activityEnabledCheckbox.setSelected(client.getPreferenceService().getPreference(PreferenceNames.DISCORD_BOT_ACTIVITY_ENABLED).getBooleanValue());
    }
    finally {
      updating = false;
    }

    refresh();
    refreshAllowList();
  }

  /**
   * Reloads the bot status, servers and channels in the background and updates the controls.
   */
  private void refresh() {
    JFXFuture.supplyAsync(this::loadState)
        .thenAcceptLater(this::applyState)
        .onErrorLater(this::showError);
  }

  private BotState loadState() {
    client.clearDiscordCache();
    String token = client.getPreferenceService().getPreference(PreferenceNames.DISCORD_BOT_TOKEN).getValue();
    if (StringUtils.isEmpty(token)) {
      return new BotState(null, null, Collections.emptyList(), -1, Collections.emptyList(), -1, -1);
    }

    DiscordBotStatus status = client.getDiscordService().validateSettings();
    List<DiscordServer> servers = status.getError() == null ? client.getDiscordService().getDiscordServers() : Collections.emptyList();
    long serverId = client.getPreferenceService().getPreference(PreferenceNames.DISCORD_GUILD_ID).getLongValue();
    long channelId = client.getPreferenceService().getPreference(PreferenceNames.DISCORD_CHANNEL_ID).getLongValue();
    long updatesChannelId = client.getPreferenceService().getPreference(PreferenceNames.DISCORD_UPDATES_CHANNEL_ID).getLongValue();
    List<DiscordChannel> channels = serverId > 0 && status.getError() == null ? client.getDiscordService().getDiscordChannels(serverId) : Collections.emptyList();
    return new BotState(token, status, servers, serverId, channels, channelId, updatesChannelId);
  }

  private void applyState(BotState state) {
    updating = true;
    try {
      boolean hasToken = !StringUtils.isEmpty(state.maskedToken());
      botTokenLabel.setText(hasToken ? state.maskedToken() : "-");
      resetBtn.setDisable(!hasToken);
      validateBtn.setDisable(!hasToken);

      DiscordBotStatus status = state.status();
      botNameLabel.setText(status != null && !StringUtils.isEmpty(status.getName()) ? status.getName() : "-");

      serverCombo.setItems(FXCollections.observableArrayList(state.servers()));
      DiscordServer server = state.servers().stream().filter(s -> s.getId() == state.serverId()).findFirst().orElse(null);
      serverCombo.setValue(server);
      serverCombo.setDisable(state.servers().isEmpty());

      List<DiscordChannel> items = new ArrayList<>(state.channels());
      items.addFirst(null);
      channelCombo.setItems(FXCollections.observableArrayList(items));
      tableUpdatesCombo.setItems(FXCollections.observableArrayList(items));
      channelCombo.setValue(findChannel(state.channels(), state.channelId()));
      tableUpdatesCombo.setValue(findChannel(state.channels(), state.updatesChannelId()));
      channelCombo.setDisable(server == null);
      tableUpdatesCombo.setDisable(server == null);
    }
    finally {
      updating = false;
    }
  }

  private static DiscordChannel findChannel(List<DiscordChannel> channels, long id) {
    return channels.stream().filter(c -> c.getId() == id).findFirst().orElse(null);
  }

  private void setControlsDisabled(boolean disabled) {
    serverCombo.setDisable(disabled);
    channelCombo.setDisable(disabled);
    tableUpdatesCombo.setDisable(disabled);
    resetBtn.setDisable(disabled);
    validateBtn.setDisable(disabled);
  }

  private void showError(Throwable e) {
    LOG.error("Discord bot settings update failed: {}", e.getMessage(), e);
    WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
  }

  public void refreshAllowList() {
    allowListPane.getChildren().clear();

    List<PlayerRepresentation> allowList = new ArrayList<>(client.getDiscordService().getAllowList());
    for (PlayerRepresentation user : allowList) {
      HBox root = new HBox();
      root.setStyle("-fx-padding: 3 0 3 0;");
      root.setAlignment(Pos.BASELINE_LEFT);
      root.setSpacing(3);
      Label label = new Label("- " + user.getName());
      label.setStyle("-fx-font-size: 14px;-fx-text-fill: " + ThemeColors.WHITE + ";");
      root.getChildren().add(label);
      allowListPane.getChildren().add(root);
    }

    if (allowList.isEmpty()) {
      Label label = new Label(Messages.get("pref.discord_bot.no_users_filtered"));
      label.setWrapText(true);
      label.setStyle("-fx-font-size: 14px;-fx-text-fill: " + ThemeColors.WHITE + ";");
      allowListPane.getChildren().add(label);
    }
  }
}
