package de.mephisto.vpin.ui.backups.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.backups.BackupDescriptorRepresentation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.BackupRestoreCheckDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.BackupRestoreDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.preferences.BackupRestoreSettings;
import de.mephisto.vpin.restclient.preferences.BackupSettings;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.tables.dialogs.TableMoveCopyController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.jobs.JobPoller;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class BackupRestoreDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(BackupRestoreDialogController.class);

  @FXML
  private Label titleLabel;

  @FXML
  private Pane emuGrid;

  @FXML
  private CheckBox directb2sCheckBox;

  @FXML
  private CheckBox pupPackCheckBox;

  @FXML
  private CheckBox romCheckBox;

  @FXML
  private CheckBox nvRamCheckBox;

  @FXML
  private CheckBox resCheckBox;

  @FXML
  private CheckBox vbsCheckBox;

  @FXML
  private CheckBox popperMediaCheckBox;

  @FXML
  private CheckBox povCheckBox;

  @FXML
  private CheckBox iniCheckBox;

  @FXML
  private CheckBox musicCheckBox;

  @FXML
  private CheckBox altSoundCheckBox;

  @FXML
  private CheckBox altColorCheckBox;

  @FXML
  private CheckBox highscoreCheckBox;

  @FXML
  private CheckBox dmdCheckBox;

  @FXML
  private CheckBox dmdDataCheckBox;

  @FXML
  private CheckBox vpxCheckBox;

  @FXML
  private CheckBox registryDataCheckBox;

  @FXML
  private CheckBox b2sSettingsCheckbox;

  @FXML
  private CheckBox studioDataCheckBox;

  @FXML
  private VBox frontendColumn;


  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  @FXML
  private CheckBox replaceExistingCheckBox;

  @FXML
  private VBox enablePluginsBox;

  @FXML
  private CheckBox enablePluginsCheckBox;

  @FXML
  private Label enablePluginsHintLabel;

  private MoveCopyCheck checkResult;

  private List<BackupDescriptorRepresentation> backupDescriptors;


  @FXML
  private void onImport(ActionEvent e) {
    BackupRestoreDescriptor restoreDescriptor = new BackupRestoreDescriptor();
    restoreDescriptor.setEmulatorId(emulatorCombo.getValue().getId());
    restoreDescriptor.setReplaceExisting(replaceExistingCheckBox.isSelected());
    if (checkResult != null && enablePluginsCheckBox.isSelected()) {
      restoreDescriptor.setEnablePlugins(checkResult.getDisabledPlugins());
    }

    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();

    // the requests run off the FX thread, only the results are passed back
    new Thread(() -> {
      try {
        for (BackupDescriptorRepresentation descriptor : this.backupDescriptors) {
          restoreDescriptor.setFilename(descriptor.getFilename());
          restoreDescriptor.setArchiveSourceId(descriptor.getSource().getId());
          if (!client.getBackupService().restoreTable(restoreDescriptor)) {
            LOG.error("Restore of \"{}\" was not started by the server.", descriptor.getFilename());
          }
        }
        Platform.runLater(() -> JobPoller.getInstance().setPolling());
      }
      catch (Exception ex) {
        LOG.error("Failed to restore: " + ex.getMessage(), ex);
        Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.restore_failed"), Messages.get("msg.failed_to_trigger_import", ex.getMessage())));
      }
    }, "Backup Restore Trigger").start();
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void onDialogCancel() {

  }

  /**
   * Offers to enable the plugins the tables need on the selected emulator (VPX 10.9), see
   * {@code BackupService#checkRestore}. The check runs off the FX thread.
   */
  private void refreshCheck() {
    GameEmulatorRepresentation emulator = emulatorCombo.getValue();
    List<BackupDescriptorRepresentation> descriptors = this.backupDescriptors;
    if (emulator == null || descriptors == null || descriptors.isEmpty()) {
      setCheckResult(null);
      return;
    }
    BackupRestoreCheckDescriptor checkDescriptor = new BackupRestoreCheckDescriptor();
    checkDescriptor.setEmulatorId(emulator.getId());
    for (BackupDescriptorRepresentation descriptor : descriptors) {
      BackupRestoreDescriptor backup = new BackupRestoreDescriptor();
      backup.setFilename(descriptor.getFilename());
      backup.setArchiveSourceId(descriptor.getSource().getId());
      checkDescriptor.getBackups().add(backup);
    }
    new Thread(() -> {
      MoveCopyCheck check = client.getBackupService().checkRestore(checkDescriptor);
      Platform.runLater(() -> {
        // the emulator may have been changed in the meantime
        if (emulatorCombo.getValue() == emulator) {
          setCheckResult(check);
        }
      });
    }, "Backup Restore Check").start();
  }

  private void setCheckResult(MoveCopyCheck check) {
    checkResult = check;
    TableMoveCopyController.updateEnablePlugins(check, enablePluginsCheckBox, enablePluginsHintLabel);
    boolean visible = check != null && !check.getDisabledPlugins().isEmpty();
    enablePluginsBox.setVisible(visible);
    enablePluginsBox.setManaged(visible);
    if (enablePluginsBox.getScene() != null && enablePluginsBox.getScene().getWindow() != null) {
      enablePluginsBox.getScene().getWindow().sizeToScene();
    }
  }

  public void setData(List<BackupDescriptorRepresentation> archiveDescriptors) {
    this.backupDescriptors = archiveDescriptors;

    if (this.backupDescriptors.size() == 1) {
      titleLabel.setText(this.backupDescriptors.getFirst().getTableDetails().getGameDisplayName());
    }
    else {
      titleLabel.setText(Messages.get("backups.backup_restore.restore_n_tables", this.backupDescriptors.size()));
    }

    emuGrid.setVisible(true);
    refreshCheck();
  }

  private void refreshImportsSelection(BackupSettings backupSettings) {
    directb2sCheckBox.setSelected(backupSettings.isDirectb2s());
    pupPackCheckBox.setSelected(backupSettings.isPupPack());
    romCheckBox.setSelected(backupSettings.isRom());
    nvRamCheckBox.setSelected(backupSettings.isNvRam());
    resCheckBox.setSelected(backupSettings.isRes());
    vbsCheckBox.setSelected(backupSettings.isVbs());
    popperMediaCheckBox.setSelected(backupSettings.isFrontendMedia());
    povCheckBox.setSelected(backupSettings.isPov());
    iniCheckBox.setSelected(backupSettings.isIni());
    musicCheckBox.setSelected(backupSettings.isMusic());
    altSoundCheckBox.setSelected(backupSettings.isAltSound());
    altColorCheckBox.setSelected(backupSettings.isAltColor());
    highscoreCheckBox.setSelected(backupSettings.isHighscore());
    dmdCheckBox.setSelected(backupSettings.isDmd());
    vpxCheckBox.setSelected(backupSettings.isVpx());
    registryDataCheckBox.setSelected(backupSettings.isRegistryData());
    b2sSettingsCheckbox.setSelected(backupSettings.isB2sSettings());
    studioDataCheckBox.setSelected(backupSettings.isStudioData());
    dmdDataCheckBox.setSelected(backupSettings.isDmdDeviceData());
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    // stored separately from the backup settings, a selection here does not change what is backed up
    BackupRestoreSettings backupSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.BACKUP_RESTORE_SETTINGS, BackupRestoreSettings.class);

    List<GameEmulatorRepresentation> emulators = client.getEmulatorService().getFilteredEmulatorsWithoutAllVpx(uiSettings);
    ObservableList<GameEmulatorRepresentation> data = FXCollections.observableList(emulators);
    this.emulatorCombo.setItems(data);
    this.emulatorCombo.setValue(data.getFirst());


    frontendColumn.managedProperty().bindBidirectional(frontendColumn.visibleProperty());
    pupPackCheckBox.managedProperty().bindBidirectional(pupPackCheckBox.visibleProperty());
    popperMediaCheckBox.managedProperty().bindBidirectional(popperMediaCheckBox.visibleProperty());

    frontendColumn.setVisible(!Features.IS_STANDALONE);
    refreshImportsSelection(backupSettings);

    if (backupSettings.getEmulatorId() > 0) {
      Optional<GameEmulatorRepresentation> first = emulators.stream().filter(e -> e.getId() == backupSettings.getEmulatorId()).findFirst();
      if (first.isPresent()) {
        emulatorCombo.setValue(first.get());
      }
    }
    emulatorCombo.valueProperty().addListener(new ChangeListener<GameEmulatorRepresentation>() {
      @Override
      public void changed(ObservableValue<? extends GameEmulatorRepresentation> observable, GameEmulatorRepresentation oldValue, GameEmulatorRepresentation newValue) {
        if (newValue != null) {
          backupSettings.setEmulatorId(newValue.getId());
          refreshCheck();
          client.getPreferenceService().setJsonPreference(backupSettings);
        }
      }
    });

    replaceExistingCheckBox.setSelected(backupSettings.isReplaceExisting());
    replaceExistingCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setReplaceExisting(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });

    directb2sCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setDirectb2s(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    pupPackCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setPupPack(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    romCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setRom(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    nvRamCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setNvRam(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    resCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setRes(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    vbsCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setVbs(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    popperMediaCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setFrontendMedia(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    povCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setPov(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    iniCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setIni(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    musicCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setMusic(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    altSoundCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setAltSound(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    altColorCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setAltColor(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    highscoreCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setHighscore(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    dmdCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setDmd(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    vpxCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setVpx(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    registryDataCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setRegistryData(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    b2sSettingsCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setB2sSettings(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    studioDataCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setStudioData(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
    dmdDataCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      backupSettings.setDmdDeviceData(newValue);
      client.getPreferenceService().setJsonPreference(backupSettings);
    });
  }
}
