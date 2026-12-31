package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.pinvol.PinVolExtendedSettings;
import de.mephisto.vpin.restclient.pinvol.PinVolExtendedStatus;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.representations.PreferenceEntryRepresentation;
import de.mephisto.vpin.restclient.system.FolderRepresentation;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.panels.PinVolSettingsController;
import de.mephisto.vpin.ui.util.FolderChooserDialog;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import javafx.util.converter.IntegerStringConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.*;
import java.util.function.UnaryOperator;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.Studio.stage;
import static de.mephisto.vpin.ui.util.FrontendUtil.addIntegerValidation;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class PinVolPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(PinVolPreferencesController.class);
  private final Debouncer debouncer = new Debouncer();

  @FXML
  private CheckBox useDefaultFolderCheckBox;

  @FXML
  private GridPane installationPane;

  @FXML
  private TextField installationFolderText;

  @FXML
  private Label pinvolFolderErrorLabel;

  @FXML
  private CheckBox toggleAutoStart;

  @FXML
  private VBox preferenceList;

  @FXML
  private VBox pinVolSettingsCard;

  @FXML
  private VBox errorContainer;

  @FXML
  private Label pinvolFolderLabel;

  @FXML
  private Button openBtn;

  @FXML
  private Button restartBtn;

  @FXML
  private Button stopBtn;

  @FXML
  private CheckBox columnPinVol;

  @FXML
  private CheckBox muteCheckbox;

  @FXML
  private GridPane adjustSystemVolumePane;

  @FXML
  private Spinner<Integer> volumeSpinner;

  /** the experimental PinVol (Ltek) */
  @FXML
  private VBox extendedCard;

  @FXML
  private Button extendedInstallBtn;

  @FXML
  private Label extendedVersionLabel;

  @FXML
  private VBox extendedSettingsPane;

  @FXML
  private Spinner<Integer> fadeSpinner;

  @FXML
  private CheckBox nightCheckbox;

  @FXML
  private TextField nightFromText;

  @FXML
  private TextField nightToText;

  @FXML
  private CheckBox measureCheckbox;

  @FXML
  private Button extendedSaveBtn;

  private PinVolSettingsController pinVolController;

  private BooleanProperty notvalid = new SimpleBooleanProperty(false);
  private BooleanProperty running = new SimpleBooleanProperty(false);


  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    errorContainer.managedProperty().bindBidirectional(errorContainer.visibleProperty());
    extendedCard.managedProperty().bind(extendedCard.visibleProperty());
    extendedCard.setVisible(false);
    extendedSettingsPane.managedProperty().bind(extendedSettingsPane.visibleProperty());
    extendedSettingsPane.setVisible(false);
    extendedInstallBtn.managedProperty().bind(extendedInstallBtn.visibleProperty());
    fadeSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, PinVolExtendedSettings.MAX_FADE_MS, new PinVolExtendedSettings().getFadeMs(), 100));
    addIntegerValidation(fadeSpinner);
    nightFromText.disableProperty().bind(nightCheckbox.selectedProperty().not());
    nightToText.disableProperty().bind(nightCheckbox.selectedProperty().not());

    try {
      FXMLLoader loader = new FXMLLoader(PinVolSettingsController.class.getResource("pinvol-settings.fxml"));
      loader.setResources(Messages.getBundle());
      Parent builtInRoot = loader.load();
      pinVolController = loader.getController();
      pinVolController.setData(stage, Collections.emptyList(), true);
      pinVolSettingsCard.getChildren().add(builtInRoot);
      builtInRoot.disableProperty().bind(notvalid);
    }
    catch (IOException e) {
      LOG.error("Failed to load pinvol settings panel: " + e.getMessage(), e);
    }

    ServerSettings serverSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    Frontend frontendCached = client.getFrontendService().getFrontend();
    PreferenceEntryRepresentation autostartPreference = client.getPreferenceService().getPreference(PreferenceNames.PINVOL_AUTOSTART_ENABLED);
    PreferenceEntryRepresentation installFolderPreferences = client.getPreferenceService().getPreference(PreferenceNames.PINVOL_FOLDER);

    installationPane.disableProperty().bind(useDefaultFolderCheckBox.selectedProperty());
    useDefaultFolderCheckBox.selectedProperty().addListener((observableValue, integer, selected) -> {
      installationFolderText.setText(selected ? null : Messages.get("dialog.change_me"));
    });

    pinvolFolderErrorLabel.visibleProperty().bind(notvalid);

    openBtn.disableProperty().bind(notvalid.or(new SimpleBooleanProperty(!client.getSystemService().isLocal())));
    restartBtn.disableProperty().bind(notvalid);
    stopBtn.disableProperty().bind(notvalid.or(running.not()));
    toggleAutoStart.disableProperty().bind(notvalid);
    adjustSystemVolumePane.disableProperty().bind(notvalid);

    installationFolderText.textProperty().addListener((observableValue, integer, folder) -> {
      debouncer.debounce("installationFolderText", () -> {
        JFXFuture.runAsync(() -> client.getPreferenceService().setPreference(PreferenceNames.PINVOL_FOLDER, folder))
            .thenLater(() -> refresh(true))
            .onErrorLater(e -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage()));
      }, 300);
    });

    String installFolder = installFolderPreferences.getValue();
    if (installFolder == null) {
      useDefaultFolderCheckBox.setSelected(true);
    }
    else {
      useDefaultFolderCheckBox.setSelected(false);
      installationFolderText.setText(installFolder);
    }
    refresh(false);

    boolean volConflict = autostartPreference.getBooleanValue() && frontendCached.isSystemVolumeControlEnabled();
    errorContainer.setVisible(volConflict);

    toggleAutoStart.setSelected(autostartPreference.getBooleanValue());
    toggleAutoStart.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observableValue, Boolean aBoolean, Boolean t1) {
        client.getPreferenceService().setPreference(PreferenceNames.PINVOL_AUTOSTART_ENABLED, t1);

        boolean volConflict = t1 && frontendCached.isSystemVolumeControlEnabled();
        errorContainer.setVisible(volConflict);
      }
    });

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, serverSettings.getVolume());
    volumeSpinner.setValueFactory(factory);
    addIntegerValidation(volumeSpinner);

    volumeSpinner.valueProperty().addListener((observable, oldValue, newValue) -> {
      debouncer.debounce("volume", () -> {
        serverSettings.setVolume(newValue);
        client.getPreferenceService().setJsonPreference(serverSettings);
      }, 300);
    });

    columnPinVol.setSelected(uiSettings.isColumnPinVol());
    columnPinVol.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnPinVol(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    muteCheckbox.setSelected(serverSettings.isInitialMute());
    muteCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      serverSettings.setInitialMute(t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });
  }

  private void refresh(boolean clearCache) {
    JFXFuture.supplyAsync(() -> client.getPinVolService().isValid())
      .thenAcceptLater(res -> {
        notvalid.set(!res);
      });

    JFXFuture.supplyAsync(() -> client.getPinVolService().isRunning())
      .thenAcceptLater(res -> {
        running.set(res);
      });

    pinVolController.reload(clearCache);
    refreshExtended();
  }

  /**
   * The server may have to wait for GitHub, so the card is shown later.
   */
  private void refreshExtended() {
    JFXFuture.supplyAsync(() -> client.getPinVolService().getExtendedStatus())
      .thenAcceptLater(this::showExtended)
      .onErrorLater(e -> LOG.warn("Failed to load the state of PinVol (Ltek): {}", e.getMessage(), e));
  }

  private void showExtended(PinVolExtendedStatus status) {
    extendedCard.setVisible(status.isSupported());

    String latest = status.getLatestVersion();
    String version = latest != null ? Messages.get("components.vpx.plugins.backglass_plugin.latest", latest)
        : Messages.get("components.vpx.plugins.backglass_plugin.latest_unknown");
    if (status.isActive()) {
      String installed = Messages.get("pref.pinvol.extended.installed", status.getInstalledVersion() != null ? status.getInstalledVersion() : "?");
      version = installed + " · " + (latest != null && !status.isUpdateAvailable() ? Messages.get("components.vpx.plugins.backglass_plugin.up_to_date") : version);
    }
    extendedVersionLabel.setText(version);
    extendedVersionLabel.setTooltip(status.getLatestVersionError() != null ? new Tooltip(status.getLatestVersionError()) : null);
    extendedInstallBtn.setText(Messages.get(status.isActive() ? "common.update" : "components.vpx.plugins.backglass_plugin.install"));
    extendedInstallBtn.setVisible(latest != null && (!status.isActive() || status.isUpdateAvailable()));

    extendedSettingsPane.setVisible(status.isActive());
    showExtendedSettings(status.getSettings());
  }

  private void showExtendedSettings(PinVolExtendedSettings settings) {
    fadeSpinner.getValueFactory().setValue(settings.getFadeMs());
    nightCheckbox.setSelected(settings.isNightSchedule());
    nightFromText.setText(settings.getNightFrom());
    nightToText.setText(settings.getNightTo());
    measureCheckbox.setSelected(settings.isMeasureNewTables());
  }

  @FXML
  private void onExtendedLink() {
    Studio.browse("https://github.com/Ltek/PinVol");
  }

  @FXML
  private void onExtendedInstall() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("pref.pinvol.extended.install_confirm"),
        Messages.get("pref.pinvol.extended.install_confirm_hint"));
    if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
      return;
    }
    extendedCard.setDisable(true);
    extendedVersionLabel.setText(Messages.get("pref.pinvol.extended.installing"));
    JFXFuture.supplyAsync(() -> client.getPinVolService().installExtended())
      .thenAcceptLater(status -> {
        extendedCard.setDisable(false);
        // the folder is already saved by the server
        useDefaultFolderCheckBox.setSelected(false);
        installationFolderText.setText(status.getFolder());
        showExtended(status);
        refresh(true);
        // the PinVolLink plugin is updated too
        EventManager.getInstance().notify3rdPartyVersionUpdate(ComponentType.vpinball);
        if (!status.getPluginErrors().isEmpty()) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("pref.pinvol.extended.plugin_failed"), String.join("\n", status.getPluginErrors()),
              Messages.get("pref.pinvol.extended.plugin_failed_hint"));
        }
      })
      .onErrorLater(e -> {
        LOG.error("Failed to install PinVol (Ltek): {}", e.getMessage(), e);
        extendedCard.setDisable(false);
        refresh(true);
        WidgetFactory.showAlert(Studio.stage, Messages.get("pref.pinvol.extended.install_failed"), e.getMessage());
      });
  }

  @FXML
  private void onExtendedSave() {
    PinVolExtendedSettings settings = new PinVolExtendedSettings();
    settings.setFadeMs(fadeSpinner.getValue());
    settings.setNightSchedule(nightCheckbox.isSelected());
    settings.setNightFrom(nightFromText.getText().trim());
    settings.setNightTo(nightToText.getText().trim());
    settings.setMeasureNewTables(measureCheckbox.isSelected());
    extendedSaveBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getPinVolService().saveExtendedSettings(settings))
      .thenAcceptLater(saved -> {
        extendedSaveBtn.setDisable(false);
        showExtendedSettings(saved);
      })
      .onErrorLater(e -> {
        extendedSaveBtn.setDisable(false);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      });
  }

  @FXML
  private void onFolder(ActionEvent event) {
    FolderRepresentation folder = FolderChooserDialog.open(null);
    if (folder != null) {
      this.installationFolderText.setText(folder.getPath());
    }
  }


  @FXML
  private void onRestart() {
    JFXFuture.supplyAsync(() -> client.getPinVolService().restart())
      .thenAcceptLater(success -> running.set(success));
  }

  @FXML
  private void onStop() {
    JFXFuture.supplyAsync(() -> client.getPinVolService().kill())
      .thenAcceptLater(success -> running.set(!success));
  }

  @FXML
  private void onVolumeApply() {
    client.getPinVolService().setVolume();
  }

  @FXML
  private void onLink() {
    Studio.browse("http://mjrnet.org/pinscape/PinVol.html");
  }

  @FXML
  private void onOpen() {
    if (running.get()) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.pinvol_running"), Messages.get("dialog.the_pinvol_exe_is_currently_running_to"),
          Messages.get("dialog.the_process_has_to_be_restarted_afterwards"), Messages.get("dialog.kill_process"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        JFXFuture.supplyAsync(() -> client.getPinVolService().kill())
          .thenAcceptLater(success -> {
            running.set(!success);
            if (success) {
              openUI();
            }
          });
      }
    } else {
      openUI();
    }
  }

  private void openUI() {
    File file = useDefaultFolderCheckBox.isSelected() ? new File("./resources", "PinVol.exe") : 
          new File(installationFolderText.getText(), "PinVol.exe");
    if (!file.exists()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.did_not_find_pinvol_exe"), Messages.get("msg.the_exe_file_was_not_found", file.getAbsolutePath()));
    }
    else {
      try {
        List<String> commands = Arrays.asList(file.getName());
        SystemCommandExecutor executor = new SystemCommandExecutor(commands);
        executor.setDir(file.getParentFile());
        executor.executeCommandAsync();
        LOG.info("Executed PinVol command: " + String.join(" ", commands));
      }
      catch (Exception e) {
        LOG.error("Error opening browser: " + e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_opening_browser", e.getMessage()));
      }
    }
  }
}
