package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.backups.BackupSourceRepresentation;
import de.mephisto.vpin.restclient.vpauthenticators.AuthenticationSettings;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.backups.BackupDialogs;
import de.mephisto.vpin.ui.events.EventManager;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import org.apache.commons.lang3.StringUtils;

import java.net.URL;
import java.util.*;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class BackupRepositoriesPreferencesController implements Initializable {
  private final Debouncer debouncer = new Debouncer();

  @FXML
  private TableView<BackupSourceRepresentation> tableView;

  @FXML
  private TableColumn<BackupSourceRepresentation, String> nameColumn;

  @FXML
  private TableColumn<BackupSourceRepresentation, String> urlColumn;

  @FXML
  private TableColumn<BackupSourceRepresentation, String> enabledColumn;

  @FXML
  private Button deleteBtn;

  @FXML
  private TextField legacyLoginText;

  @FXML
  private Button editBtn;

  @FXML
  private void onEdit() {
    BackupSourceRepresentation selectedItem = tableView.getSelectionModel().getSelectedItem();
    if (selectedItem != null) {
      BackupSourceRepresentation sourceRepresentation = BackupDialogs.openArchiveSourceFolderDialog(selectedItem);

      if (sourceRepresentation != null) {
        try {
          client.getBackupService().saveBackupSource(sourceRepresentation);
        }
        catch (Exception e) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_saving_repository", e.getMessage()));
        }
        onReload();
      }
    }
  }

  @FXML
  private void onFolderAdd() {
    BackupSourceRepresentation sourceRepresentation = BackupDialogs.openArchiveSourceFolderDialog(null);
    if (sourceRepresentation != null) {
      try {
        client.getBackupService().saveBackupSource(sourceRepresentation);
      }
      catch (Exception e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_saving_repository", e.getMessage()));
      }
      onReload();
    }
  }

  @FXML
  private void onDelete() {
    BackupSourceRepresentation selectedItem = tableView.getSelectionModel().getSelectedItem();
    if (selectedItem != null) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_repository", selectedItem.getName()));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        try {
          client.getBackupService().deleteBackupSource(selectedItem.getId());
        }
        catch (Exception e) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_deleting", selectedItem.getName(), e.getMessage()));
        }
        finally {
          onReload();
        }
      }
    }
  }

  private void onReload() {
    List<BackupSourceRepresentation> sources = client.getBackupService().getBackupSources();
    tableView.setItems(FXCollections.observableList(sources));
    tableView.refresh();
    EventManager.getInstance().notifyRepositoryUpdate();
    PreferencesController.markDirty(PreferenceType.backups);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    tableView.setPlaceholder(new Label("              " + Messages.get("pref.backup_repositories.no_table_repository_found")));
    deleteBtn.setDisable(true);
    editBtn.setDisable(true);

    AuthenticationSettings authenticationSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.AUTHENTICATION_SETTINGS, AuthenticationSettings.class);
    legacyLoginText.setText(authenticationSettings.getToken());
    legacyLoginText.textProperty().addListener((observable, oldValue, newValue) -> debouncer.debounce("legacyLoginText", () -> {
      authenticationSettings.setToken(StringUtils.trimToNull(newValue));
      client.getPreferenceService().setJsonPreference(authenticationSettings);
      onReload();
    }, 500, true));

    nameColumn.setCellValueFactory(cellData -> {
      BackupSourceRepresentation value = cellData.getValue();
      return new SimpleObjectProperty(value.getName());
    });

    urlColumn.setCellValueFactory(cellData -> {
      BackupSourceRepresentation value = cellData.getValue();
      return new SimpleObjectProperty(value.getLocation());
    });

    enabledColumn.setCellValueFactory(cellData -> {
      BackupSourceRepresentation value = cellData.getValue();
      if (value.isEnabled()) {
        return new SimpleObjectProperty(WidgetFactory.createCheckIcon());
      }
      return new SimpleObjectProperty(WidgetFactory.createExclamationIcon());
    });

    tableView.getSelectionModel().selectedItemProperty().addListener((obs, oldSelection, newSelection) -> {
      boolean disable = newSelection == null;
      deleteBtn.setDisable(disable || tableView.getItems().size() == 1);
//      deleteBtn.setDisable(false);
      editBtn.setDisable(disable);
    });

    tableView.setRowFactory(tv -> {
      TableRow<BackupSourceRepresentation> row = new TableRow<>();
      row.setOnMouseClicked(event -> {
        if (event.getClickCount() == 2 && (!row.isEmpty())) {
          onEdit();
        }
      });
      return row;
    });

    onReload();
  }
}
