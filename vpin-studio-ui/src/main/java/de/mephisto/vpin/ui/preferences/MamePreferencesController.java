package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.restclient.vpx.VpxPluginSettings;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.tables.TablesSidebarMameController;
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
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class MamePreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MamePreferencesController.class);

  @FXML
  private CheckBox skipPinballStartupTest;

  @FXML
  private CheckBox useSound;

  @FXML
  private CheckBox useSamples;

  @FXML
  private CheckBox compactDisplay;

  @FXML
  private CheckBox doubleDisplaySize;

  @FXML
  private CheckBox ignoreRomCrcError;

  @FXML
  private CheckBox cabinetMode;

  @FXML
  private CheckBox showDmd;

  @FXML
  private CheckBox useExternalDmd;

  @FXML
  private CheckBox colorizeDmd;

  @FXML
  private ComboBox<TablesSidebarMameController.SoundMode> soundModeCombo;

  @FXML
  private CheckBox forceStereo;

  @FXML
  private Pane vpinMameCard;

  @FXML
  private Pane vpxCard;

  @FXML
  private ComboBox<GameEmulatorRepresentation> vpxEmulatorCombo;

  @FXML
  private CheckBox vpxCheat;

  @FXML
  private Label vpxHint;

  private void saveOptions() {
    VPinMameOptions options = new VPinMameOptions();
    options.setRom(VPinMameOptions.DEFAULT_KEY);

    options.setIgnoreRomCrcError(ignoreRomCrcError.isSelected());
    options.setSkipPinballStartupTest(skipPinballStartupTest.isSelected());
    options.setUseSamples(useSamples.isSelected());
    options.setUseSound(useSound.isSelected());
    options.setCompactDisplay(compactDisplay.isSelected());
    options.setDoubleDisplaySize(doubleDisplaySize.isSelected());
    options.setSoundMode(soundModeCombo.getValue().getId());
    options.setShowDmd(showDmd.isSelected());
    options.setUseExternalDmd(useExternalDmd.isSelected());
    options.setCabinetMode(cabinetMode.isSelected());
    options.setColorizeDmd(colorizeDmd.isSelected());
    options.setSoundMode(soundModeCombo.getValue().getId());
    options.setForceStereo(forceStereo.isSelected());

    try {
      client.getMameService().saveOptions(options);
    } catch (Exception e) {
      LOG.error("Failed to save mame settings: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_mame_settings", e.getMessage()));
    }

    PreferencesController.markDirty(PreferenceType.serverSettings);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    VpxPluginSettingsCard card = new VpxPluginSettingsCard(vpxCard, vpxHint, List.of(vpxCheat),
        settings -> vpxCheat.setSelected(settings.isCheat()),
        settings -> settings.isPinMameEnabled() ? null : Messages.get("pref.mame.vpx_plugin_disabled"));
    vpxCheat.selectedProperty().addListener((observable, oldValue, newValue) -> card.save(VpxPluginSettings.Setting.Cheat, newValue ? 1 : 0));
    card.init(vpxEmulatorCombo);

    // the options are stored in the Windows registry
    VpxPluginSettingsCard.setVisible(vpinMameCard, Features.VPINMAME_OPTIONS);
    if (!Features.VPINMAME_OPTIONS) {
      return;
    }

    VPinMameOptions options = client.getMameService().getOptions(VPinMameOptions.DEFAULT_KEY);


    skipPinballStartupTest.setSelected(options.isSkipPinballStartupTest());
    skipPinballStartupTest.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    useSound.setSelected(options.isUseSound());
    useSound.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    useSamples.setSelected(options.isUseSamples());
    useSamples.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    compactDisplay.setSelected(options.isCompactDisplay());
    compactDisplay.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    doubleDisplaySize.setSelected(options.isDoubleDisplaySize());
    doubleDisplaySize.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    ignoreRomCrcError.setSelected(options.isIgnoreRomCrcError());
    ignoreRomCrcError.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    cabinetMode.setSelected(options.isCabinetMode());
    cabinetMode.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    showDmd.setSelected(options.isShowDmd());
    showDmd.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    useExternalDmd.setSelected(options.isUseExternalDmd());
    useExternalDmd.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    colorizeDmd.setSelected(options.isColorizeDmd());
    colorizeDmd.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    soundModeCombo.setItems(FXCollections.observableList(TablesSidebarMameController.SOUND_MODES));
    soundModeCombo.setValue(TablesSidebarMameController.SOUND_MODES.get(options.getSoundMode()));
    soundModeCombo.valueProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    forceStereo.setSelected(options.isForceStereo());
    forceStereo.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
  }
}
