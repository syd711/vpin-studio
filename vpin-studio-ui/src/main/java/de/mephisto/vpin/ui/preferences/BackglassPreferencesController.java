package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.vpx.VpxPluginSettings;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.tables.TablesSidebarDirectB2SController;
import de.mephisto.vpin.ui.tables.models.B2SDualMode;
import de.mephisto.vpin.ui.tables.models.B2SFormPosition;
import de.mephisto.vpin.ui.tables.models.B2SLedType;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class BackglassPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassPreferencesController.class);

  @FXML
  private CheckBox pluginsCheckbox;

  @FXML
  private CheckBox backglassMissingCheckbox;

  @FXML
  private CheckBox fuzzyMatchingCheckbox;

  @FXML
  private CheckBox startModeCheckbox;

  @FXML
  private CheckBox hideGrillCheckbox;

  @FXML
  private CheckBox hideB2SDMDCheckbox;

  @FXML
  private CheckBox extendedSearchCheckbox;

  @FXML
  private CheckBox hideDMDCheckbox;

  @FXML
  private ComboBox<B2SFormPosition> formToPosition;

    @FXML
  private CheckBox formNoFocusCheckbox;

  @FXML
  private Label backglassServerFolder;

  @FXML
  private Label b2STableSettingsDescr;
  @FXML
  private Label b2STableSettingsFile;

  @FXML
  private ComboBox<B2SLedType> usedLEDType;

  @FXML
  private Label noMatchFound;

  @FXML
  private Pane serverCard;

  @FXML
  private Pane vpxCard;

  @FXML
  private ComboBox<GameEmulatorRepresentation> vpxEmulatorCombo;

  @FXML
  private Label vpxHint;

  @FXML
  private CheckBox vpxHideGrill;

  @FXML
  private ComboBox<B2SDualMode> vpxDualMode;

  @FXML
  private ComboBox<B2SLedType> vpxLedType;

  /** the plugin has no "standard" value for all tables */
  private static final List<B2SDualMode> DUAL_MODES = TablesSidebarDirectB2SController.DUAL_MODES.stream().filter(v -> v.getId() != 0).toList();

  private VpxPluginSettingsCard vpxPluginSettingsCard;

  private DirectB2ServerSettings backglassServerSettings;

  private boolean saveEnabled = false;

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    backglassServerFolder.managedProperty().bind(backglassServerFolder.visibleProperty());
    b2STableSettingsDescr.managedProperty().bind(b2STableSettingsDescr.visibleProperty());
    b2STableSettingsFile.managedProperty().bind(b2STableSettingsFile.visibleProperty());

    try {
      initVpxCard();
      VpxPluginSettingsCard.setVisible(serverCard, !isServerUnused());
      backglassServerSettings = Studio.client.getBackglassServiceClient().getServerSettings();
      boolean serverInstalled = backglassServerSettings != null;

      backglassServerFolder.setVisible(serverInstalled && !Features.IS_STANDALONE);
      b2STableSettingsDescr.setVisible(serverInstalled && !Features.IS_STANDALONE);
      b2STableSettingsFile.setVisible(serverInstalled && !Features.IS_STANDALONE);

      noMatchFound.setVisible(!serverInstalled);
      pluginsCheckbox.setDisable(!serverInstalled);
      backglassMissingCheckbox.setDisable(!serverInstalled);
      fuzzyMatchingCheckbox.setDisable(!serverInstalled);
      startModeCheckbox.setDisable(!serverInstalled);
      hideGrillCheckbox.setDisable(!serverInstalled);
      hideB2SDMDCheckbox.setDisable(!serverInstalled);
      extendedSearchCheckbox.setDisable(!serverInstalled);
      hideDMDCheckbox.setDisable(!serverInstalled);
      formToPosition.setDisable(!serverInstalled);
      formNoFocusCheckbox.setDisable(!serverInstalled);
      usedLEDType.setDisable(!serverInstalled);

      if (serverInstalled) {
        formToPosition.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.FORM_POSITIONS));
        List<B2SLedType> ledTypeList = new ArrayList<>(TablesSidebarDirectB2SController.LED_TYPES);
        ledTypeList.addFirst(null);
        usedLEDType.setItems(FXCollections.observableList(ledTypeList));
        showSettings();

        pluginsCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setPluginsOn(newValue)));
        backglassMissingCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setShowStartupError(newValue)));
        fuzzyMatchingCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setDisableFuzzyMatching(newValue)));
        startModeCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> update(() ->
            backglassServerSettings.setDefaultStartMode(newValue ? DirectB2ServerSettings.EXE_START_MODE : DirectB2ServerSettings.STANDARD_START_MODE)));
        hideGrillCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setHideGrillBoolean(newValue)));
        hideB2SDMDCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setHideB2SDMD(newValue)));
        hideDMDCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setHideDMDBoolean(newValue)));
        extendedSearchCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setExtendedSearch(newValue)));
        formToPosition.valueProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setFormToPosition(newValue.getId())));
        formNoFocusCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setFormNoFocus(newValue)));
        usedLEDType.valueProperty().addListener((observable, oldValue, newValue) -> update(() -> backglassServerSettings.setUsedLEDType(newValue != null ? newValue.getId() : -1)));
      }
    }
    catch (Exception e) {
      LOG.info("Failed to initialize backglass setting preferences: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_initialize_backglass_setting_preferences", e.getMessage()));
    }
  }

  private void showSettings() {
    saveEnabled = false;
    try {
      backglassServerFolder.setText(backglassServerSettings.getBackglassServerFolder());
      b2STableSettingsFile.setText(backglassServerSettings.getB2STableSettingsFile());
      pluginsCheckbox.setSelected(backglassServerSettings.isPluginsOn());
      backglassMissingCheckbox.setSelected(backglassServerSettings.isShowStartupError());
      fuzzyMatchingCheckbox.setSelected(backglassServerSettings.isDisableFuzzyMatching());
      startModeCheckbox.setSelected(backglassServerSettings.getDefaultStartMode() == DirectB2ServerSettings.EXE_START_MODE);
      hideGrillCheckbox.setSelected(backglassServerSettings.isHideGrill());
      hideB2SDMDCheckbox.setSelected(backglassServerSettings.isHideB2SDMD());
      hideDMDCheckbox.setSelected(backglassServerSettings.isHideDMD());
      extendedSearchCheckbox.setSelected(backglassServerSettings.isExtendedSearch());
      formToPosition.setValue(TablesSidebarDirectB2SController.FORM_POSITIONS.stream().filter(v -> v.getId() == backglassServerSettings.getFormToPosition()).findFirst().orElse(null));
      formNoFocusCheckbox.setSelected(backglassServerSettings.isFormNoFocus());
      usedLEDType.setValue(TablesSidebarDirectB2SController.LED_TYPES.stream().filter(v -> v.getId() == backglassServerSettings.getUsedLEDType()).findFirst().orElse(null));
    }
    finally {
      saveEnabled = true;
    }
  }

  private void initVpxCard() {
    VpxPluginSettingsCard card = new VpxPluginSettingsCard(vpxCard, vpxHint, List.of(vpxHideGrill, vpxDualMode, vpxLedType),
        settings -> {
          vpxHideGrill.setSelected(settings.isHideGrill());
          vpxDualMode.setValue(DUAL_MODES.stream().filter(v -> v.getId() == settings.getDualMode()).findFirst().orElse(null));
          vpxLedType.setValue(TablesSidebarDirectB2SController.TABLE_LED_TYPES.stream().filter(v -> v.getId() == settings.getUsedLedType()).findFirst().orElse(null));
          vpxLedType.setDisable(vpxLedType.isDisable() || !settings.isLedTypeSupported());
        },
        settings -> settings.isB2sEnabled() ? null : Messages.get("pref.backglass.vpx_plugin_disabled"));
    vpxDualMode.setItems(FXCollections.observableList(DUAL_MODES));
    vpxLedType.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.TABLE_LED_TYPES));
    vpxHideGrill.selectedProperty().addListener((observable, oldValue, newValue) -> card.save(VpxPluginSettings.Setting.HideGrill, newValue ? 1 : 0));
    vpxDualMode.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (newValue != null) {
        card.save(VpxPluginSettings.Setting.DualMode, newValue.getId());
      }
    });
    vpxLedType.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (newValue != null) {
        card.save(VpxPluginSettings.Setting.UsedLedType, newValue.getId());
      }
    });
    card.init(vpxEmulatorCombo);
    vpxPluginSettingsCard = card;
  }

  /**
   * The server settings of the Standalone mode are stored in the VPinballX.ini files of the emulators, they have no effect
   * if all of them show the backglasses with the B2S plugin.
   */
  private static boolean isServerUnused() {
    List<GameEmulatorRepresentation> emulators = Studio.client.getEmulatorService().getVpxGameEmulators();
    return Features.IS_STANDALONE && !emulators.isEmpty() && emulators.stream().allMatch(e -> {
      if (!e.isB2SPluginEmulator()) {
        return false;
      }
      VpxPluginSettings settings = Studio.client.getVpxService().getPluginSettings(e.getId());
      return settings.getIniFile() != null && settings.isB2sEnabled();
    });
  }

  private void update(Runnable change) {
    if (saveEnabled) {
      saveSettings(change);
    }
  }

  private void saveSettings(Runnable change) {
    try {
      // in Standalone mode, the card of the VPX plugins changes some of these settings too
      DirectB2ServerSettings current = Studio.client.getBackglassServiceClient().getServerSettings();
      if (current != null) {
        backglassServerSettings = current;
      }
      change.run();
      Studio.client.getBackglassServiceClient().saveServerSettings(backglassServerSettings);
      if (Features.IS_STANDALONE) {
        showSettings();
        vpxPluginSettingsCard.show(vpxEmulatorCombo.getValue());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to save backglass server settings: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_backglass_server_settings", e.getMessage()));
      reloadSettings();
    }
  }

  /** the controls show the value that has not been saved */
  private void reloadSettings() {
    try {
      DirectB2ServerSettings settings = Studio.client.getBackglassServiceClient().getServerSettings();
      if (settings != null) {
        backglassServerSettings = settings;
        showSettings();
      }
    }
    catch (Exception e) {
      LOG.error("Failed to reload the backglass server settings: {}", e.getMessage(), e);
    }
  }
}
