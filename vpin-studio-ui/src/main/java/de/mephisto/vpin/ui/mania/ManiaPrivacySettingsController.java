package de.mephisto.vpin.ui.mania;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.connectors.mania.model.CabinetSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.mania.ManiaSettings;
import de.mephisto.vpin.ui.HeaderResizeableController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.mania.panels.AccountRowPanelController;
import de.mephisto.vpin.ui.mania.util.ManiaHelper;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.function.Consumer;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.Studio.maniaClient;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class ManiaPrivacySettingsController implements Initializable, ManiaSettingsPage {
  private final static Logger LOG = LoggerFactory.getLogger(ManiaPrivacySettingsController.class);

  @FXML
  private CheckBox showOnlineStatusCheckbox;

  @FXML
  private CheckBox showActiveGameCheckbox;

  @FXML
  private CheckBox searchableCheckbox;

  @FXML
  private CheckBox submitAllCheckbox;

  @FXML
  private CheckBox submitTablesCheckbox;

  @FXML
  private CheckBox submitAllRatingsCheckbox;

  @FXML
  private CheckBox submitPlayedCountCheckbox;

  @FXML
  private Button syncTablesBtn;

  @FXML
  private Button syncScoresBtn;

  @FXML
  private VBox playersCard;

  @FXML
  private VBox playersBox;

  private void showSyncPrompt() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.synchronize_cabinet"), Messages.get("dialog.you_privacy_settings_have_been_changed_do"), Messages.get("dialog.the_data_is_send_anonymously_and_will"), Messages.get("dialog.synchronize_data"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      ManiaHelper.runScoreSynchronization(false);
    }
  }

  @FXML
  private void onHighscoreSync() {
    ManiaHelper.runScoreSynchronization(true);
  }

  @FXML
  private void onTablesSync() {
    ManiaHelper.runTablesSynchronization();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    syncTablesBtn.setDisable(true);
    syncScoresBtn.setDisable(true);

    playersCard.managedProperty().bindBidirectional(playersCard.visibleProperty());
    playersCard.setVisible(false);
  }

  @Override
  public void setData(ManiaSettingsData data) {
    if (!data.isRegistered()) {
      HeaderResizeableController.toggleManiaView();
      return;
    }

    ManiaSettings settings = data.getSettings();
    Cabinet cabinet = data.getCabinet();

    if (cabinet == null) {
      return;
    }

    CabinetSettings cabinetSettings = cabinet.getSettings();

    showActiveGameCheckbox.setDisable(!settings.isShowOnlineStatus());

    showOnlineStatusCheckbox.setSelected(settings.isShowOnlineStatus());
    showOnlineStatusCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      updateSettings(s -> s.setShowOnlineStatus(newValue));
      if (!newValue) {
        showActiveGameCheckbox.setSelected(false);
      }
      showActiveGameCheckbox.setDisable(!newValue);
    });

    showActiveGameCheckbox.setSelected(settings.isShowActiveGameStatus());
    showActiveGameCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> updateSettings(s -> s.setShowActiveGameStatus(newValue)));

    syncTablesBtn.setDisable(!settings.isSubmitTables());

    submitTablesCheckbox.setSelected(settings.isSubmitTables());
    submitTablesCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      submitAllRatingsCheckbox.setDisable(!newValue);
      syncTablesBtn.setDisable(!newValue);
      updateSettings(s -> s.setSubmitTables(newValue));
    });

    searchableCheckbox.setSelected(cabinetSettings.isSearchable());
    searchableCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> updateSearchable(newValue));


    submitAllRatingsCheckbox.setSelected(settings.isSubmitRatings());
    submitPlayedCountCheckbox.setSelected(settings.isSubmitPlayed());
    submitAllCheckbox.setSelected(settings.isSubmitAllScores());
    submitAllRatingsCheckbox.setDisable(!settings.isSubmitTables());

    syncScoresBtn.setDisable(!settings.isSubmitAllScores());
    submitAllCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      syncScoresBtn.setDisable(!newValue);
      updateSettings(s -> s.setSubmitAllScores(newValue));
      if (newValue) {
        showSyncPrompt();
      }
    });

    submitAllRatingsCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> updateSettings(s -> s.setSubmitRatings(newValue)));

    submitPlayedCountCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> updateSettings(s -> s.setSubmitPlayed(newValue)));

    loadPlayers(data.getAccounts());
  }

  /**
   * Always changes the current settings: a settings object that is kept by a listener would revert the changes of the others.
   */
  private void updateSettings(Consumer<ManiaSettings> change) {
    try {
      client.getPreferenceService().clearCache(PreferenceNames.MANIA_SETTINGS);
      ManiaSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);
      change.accept(settings);
      client.getPreferenceService().setJsonPreference(settings);
    }
    catch (Exception e) {
      LOG.error("Failed to save mania settings: " + e.getMessage(), e);
    }
  }

  private void updateSearchable(boolean searchable) {
    searchableCheckbox.setDisable(true);
    JFXFuture.runAsync(() -> {
          try {
            maniaClient.getCabinetClient().modifyDefaultCabinet(cabinet -> {
              cabinet.getSettings().setSearchable(searchable);
              return true;
            });
          }
          catch (Exception e) {
            throw new JFXFuture.JFXRuntimeException(e.getMessage(), e);
          }
        })
        .thenLater(() -> searchableCheckbox.setDisable(false))
        .onErrorLater(e -> {
          LOG.error("Failed to save cabinet data: {}", e.getMessage(), e);
          searchableCheckbox.setDisable(false);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        });
  }

  private void loadPlayers(List<Account> accounts) {
    if (accounts == null || accounts.isEmpty()) {
      return;
    }

    try {
      for (Account account : accounts) {
        FXMLLoader loader = new FXMLLoader(AccountRowPanelController.class.getResource("account-row-panel.fxml"));
        loader.setResources(Messages.getBundle());
        Pane node = loader.load();
        AccountRowPanelController rowController = loader.getController();
        rowController.setData(account);
        playersBox.getChildren().add(node);
      }
      playersCard.setVisible(true);
    }
    catch (Exception e) {
      LOG.error("Error loading cabinet player data: " + e.getMessage(), e);
      Platform.runLater(() -> {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_loading_cabinet_player_data", e.getMessage()));
      });
    }
  }
}
