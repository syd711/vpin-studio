package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.preferences.dialogs.PreferencesDialogs;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.StudioFolderChooser;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.net.URL;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.*;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class ServerSettingsPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(ServerSettingsPreferencesController.class);

  private final Debouncer debouncer = new Debouncer();

  @FXML
  private Label startupTimeLabel;

  @FXML
  private Label versionLabel;

  @FXML
  private CheckBox useOriginalVbsFilesCheckbox;

  @FXML
  private CheckBox keepModificationDateCheckbox;

  @FXML
  private CheckBox copySharedRomFilesCheckbox;

  @FXML
  private CheckBox uploadTableBackups;

  @FXML
  private ComboBox<SubfolderNaming> subfolderNamingCombo;

  @FXML
  private CheckBox launchFrontendCheckbox;

  @FXML
  private Node launchOnExitOption;

  @FXML
  private ComboBox<String> mappingHsFileNameCombo;

  @FXML
  private ComboBox<String> mappingVpsTableIdCombo;

  @FXML
  private ComboBox<String> mappingVpsVersionIdCombo;

  @FXML
  private ComboBox<String> patchVersionCombo;

  @FXML
  private Spinner<Integer> startupDelaySpinner;

  @FXML
  private VBox popperDataMappingFields;

  @FXML
  private void onMediaIndex() {
    Optional<ButtonType> result = WidgetFactory.showAlertOption(Studio.stage, Messages.get("dialog.media_cache"), Messages.get("common.cancel"), Messages.get("dialog.regenerate_media_cache"), Messages.get("dialog.regenerate_the_media_cache"), null);
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      // the server only drops the cached pictures, they are extracted again when requested
      try {
        client.getAssetService().clearMediaCache();
        EventManager.getInstance().notifyTablesChanged();
      }
      catch (Exception e) {
        LOG.error("Failed to clear the media cache: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      }
    }
  }

  @FXML
  private void onRestart() {
    Optional<ButtonType> result = WidgetFactory.showAlertOption(Studio.stage, Messages.get("dialog.server_restart"), Messages.get("common.cancel"), Messages.get("dialog.restart_server"), Messages.get("dialog.are_you_sure_you_want_to_restart"), null);
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      client.getSystemService().restart();
      ProgressDialog.createProgressDialog(new RestartProgressModel());
    }
  }

  @FXML
  private void onBackup() {
    StudioFolderChooser fileChooser = new StudioFolderChooser();
    fileChooser.setTitle(Messages.get("dialog.select_target_folder"));
    File selection = fileChooser.showOpenDialog(Studio.stage);
    if (selection != null) {
      try {
        String backup = client.getSystemService().backupSystem();
        if (backup != null) {
          String name = "VPin-Studio-Backup[" + DateTimeFormatter.ofPattern("yyyy-MM-dd--HH-mm").format(OffsetDateTime.now()) + "].json";
          File file = new File(selection, name);
          FileOutputStream fileOutputStream = new FileOutputStream(file);
          IOUtils.write(backup, fileOutputStream, StandardCharsets.UTF_8);
          LOG.info("Written backup file {}", file.getAbsolutePath());
          fileOutputStream.close();
          WidgetFactory.showInformation(Studio.stage, Messages.get("dialog.backup_finished"), Messages.get("msg.written_backup_file", file.getAbsolutePath()));
        }
      }
      catch (Exception e) {
        LOG.error("Error creating backup file {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_create_backup_file", e.getMessage()));
      }
    }
  }

  @FXML
  private void onRestore() {
    PreferencesDialogs.openRestoreBackupDialog();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    launchOnExitOption.managedProperty().bindBidirectional(launchOnExitOption.visibleProperty());

    popperDataMappingFields.managedProperty().bindBidirectional(popperDataMappingFields.visibleProperty());

    Frontend frontend = client.getFrontendService().getFrontendCached();
    popperDataMappingFields.setVisible(Features.FIELDS_EXTENDED);
    launchOnExitOption.setVisible(Features.MEDIA_ENABLED);
    launchFrontendCheckbox.setText(Messages.get("pref.settings_server.launch_on_maintenance_exit", frontend.getName()));

    OffsetDateTime startupTime = client.getSystemService().getStartupTime();
    startupTimeLabel.setText(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(startupTime));
    versionLabel.setText(client.getSystemService().getVersion());

    ServerSettings serverSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);

    List<String> hsFileNameMappingFields = Arrays.asList("WEBGameID", "CUSTOM2", "CUSTOM3", "CUSTOM4", "CUSTOM5");
    mappingHsFileNameCombo.setItems(FXCollections.observableList(hsFileNameMappingFields));
    mappingHsFileNameCombo.setValue(serverSettings.getMappingHsFileName());
    mappingHsFileNameCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      serverSettings.setMappingHsFileName(newValue);
      PreferencesController.markDirty(PreferenceType.serverSettings);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    List<String> tableIdFields = Arrays.asList("WEBGameID", "CUSTOM2", "CUSTOM3", "CUSTOM3", "CUSTOM4", "CUSTOM5");
    mappingVpsTableIdCombo.setItems(FXCollections.observableList(tableIdFields));
    mappingVpsTableIdCombo.setValue(serverSettings.getMappingVpsTableId());
    mappingVpsTableIdCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      serverSettings.setMappingVpsTableId(newValue);
      PreferencesController.markDirty(PreferenceType.serverSettings);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    List<String> vpsTableVersionFields = Arrays.asList("WEBGameID", "CUSTOM2", "CUSTOM3", "CUSTOM4", "CUSTOM5");
    mappingVpsVersionIdCombo.setItems(FXCollections.observableList(vpsTableVersionFields));
    mappingVpsVersionIdCombo.setValue(serverSettings.getMappingVpsTableVersionId());
    mappingVpsVersionIdCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      serverSettings.setMappingVpsTableVersionId(newValue);
      PreferencesController.markDirty(PreferenceType.serverSettings);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    List<String> patchVersionFields = Arrays.asList(null, "WEBGameID", "CUSTOM2", "CUSTOM3", "CUSTOM4", "CUSTOM5");
    patchVersionCombo.setItems(FXCollections.observableList(patchVersionFields));
    patchVersionCombo.setValue(serverSettings.getMappingPatchVersion());
    patchVersionCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      serverSettings.setMappingPatchVersion(newValue);
      PreferencesController.markDirty(PreferenceType.serverSettings);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    launchFrontendCheckbox.setSelected(serverSettings.isLaunchPopperOnExit());
    launchFrontendCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      serverSettings.setLaunchPopperOnExit(t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    useOriginalVbsFilesCheckbox.setSelected(serverSettings.isKeepVbsFiles());
    useOriginalVbsFilesCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      serverSettings.setKeepVbsFiles(t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    keepModificationDateCheckbox.setSelected(serverSettings.isKeepModificationDate());
    keepModificationDateCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      serverSettings.setKeepModificationDate(t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    copySharedRomFilesCheckbox.setSelected(serverSettings.isCopySharedRomFiles());
    copySharedRomFilesCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      serverSettings.setCopySharedRomFiles(t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    uploadTableBackups.setSelected(serverSettings.isBackupTableOnOverwrite());
    uploadTableBackups.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      serverSettings.setBackupTableOnOverwrite(t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    subfolderNamingCombo.setItems(FXCollections.observableArrayList(SubfolderNaming.values()));
    subfolderNamingCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(SubfolderNaming naming) {
        return naming == null ? "" : switch (naming) {
          case TABLE_NAME -> Messages.get("tables.table_move_copy.table_name_asset_basename");
          case TABLE_DISPLAY_NAME -> Messages.get("tables.table_move_copy.table_display_name");
          case TABLE_FILENAME -> Messages.get("tables.table_move_copy.table_filename");
          case VPS_NAME -> Messages.get("tables.table_move_copy.vps_name");
        };
      }

      @Override
      public SubfolderNaming fromString(String value) {
        return null;
      }
    });
    subfolderNamingCombo.setValue(serverSettings.getSubfolderNaming());
    subfolderNamingCombo.valueProperty().addListener((observableValue, oldValue, newValue) -> {
      serverSettings.setSubfolderNaming(newValue);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 120, 0);
    factory.setValue(serverSettings.getStartupDelay());
    startupDelaySpinner.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      debouncer.debounce("startupDelaySpinner", () -> {
        serverSettings.setStartupDelay(t1);
        client.getPreferenceService().setJsonPreference(serverSettings);
      }, 100);
    });
  }
}
