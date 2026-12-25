package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.vpx.VpxPluginSettings;
import de.mephisto.vpin.ui.Studio;
import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * The card of a preference page with the settings of the VPX 10.9 plugins, which is only shown for these emulators.
 */
class VpxPluginSettingsCard {
  private final static Logger LOG = LoggerFactory.getLogger(VpxPluginSettingsCard.class);

  private final Pane card;
  private final Label hintLabel;
  private final List<Node> controls;
  private final Consumer<VpxPluginSettings> view;
  private final Function<VpxPluginSettings, String> hint;

  private GameEmulatorRepresentation emulator;
  private boolean refreshing;

  /**
   * @param controls disabled if the settings can't be changed
   * @param view     shows the values, changes of the controls are not saved meanwhile
   * @param hint     returns why the settings have no effect, null if they have
   */
  VpxPluginSettingsCard(@NonNull Pane card, @NonNull Label hintLabel, @NonNull List<Node> controls,
                        @NonNull Consumer<VpxPluginSettings> view, @NonNull Function<VpxPluginSettings, String> hint) {
    this.card = card;
    this.hintLabel = hintLabel;
    this.controls = controls;
    this.view = view;
    this.hint = hint;
    setVisible(card, false);
    setVisible(hintLabel, false);
  }

  @NonNull
  static List<GameEmulatorRepresentation> getEmulators() {
    return client.getEmulatorService().getVpxGameEmulators().stream().filter(GameEmulatorRepresentation::isB2SPluginEmulator).toList();
  }

  /**
   * Shows the card with an own emulator selection.
   */
  void init(@NonNull ComboBox<GameEmulatorRepresentation> emulatorCombo) {
    emulatorCombo.setItems(FXCollections.observableArrayList(getEmulators()));
    emulatorCombo.valueProperty().addListener((observable, oldValue, newValue) -> show(newValue));
    emulatorCombo.getSelectionModel().selectFirst();
  }

  /**
   * Shows the settings of the given emulator, the card is hidden if it is no VPX 10.9 emulator.
   */
  void show(@Nullable GameEmulatorRepresentation emulator) {
    this.emulator = emulator != null && emulator.isB2SPluginEmulator() ? emulator : null;
    setVisible(card, this.emulator != null);
    if (this.emulator != null) {
      reload();
    }
  }

  void save(VpxPluginSettings.@NonNull Setting setting, int value) {
    if (refreshing || emulator == null) {
      return;
    }
    try {
      refresh(client.getVpxService().updatePluginSetting(emulator.getId(), setting, value));
    }
    catch (Exception e) {
      LOG.error("Failed to save the VPX plugin setting {}: {}", setting, e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      // the control shows the value that has not been saved
      reload();
    }
  }

  private void reload() {
    try {
      refresh(client.getVpxService().getPluginSettings(emulator.getId()));
    }
    catch (Exception e) {
      LOG.error("Failed to load the VPX plugin settings of \"{}\": {}", emulator.getName(), e.getMessage(), e);
      controls.forEach(control -> control.setDisable(true));
      showHint(e.getMessage());
    }
  }

  private void refresh(@NonNull VpxPluginSettings settings) {
    refreshing = true;
    try {
      boolean available = settings.getIniFile() != null;
      controls.forEach(control -> control.setDisable(!available));
      view.accept(settings);
      showHint(available ? hint.apply(settings) : Messages.get("pref.vpx_plugins.no_ini"));
    }
    finally {
      refreshing = false;
    }
  }

  private void showHint(@Nullable String text) {
    hintLabel.setText(text);
    setVisible(hintLabel, text != null);
  }

  static void setVisible(@NonNull Node node, boolean visible) {
    node.setManaged(visible);
    node.setVisible(visible);
  }
}
