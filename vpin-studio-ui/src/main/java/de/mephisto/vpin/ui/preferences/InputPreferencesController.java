package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.preferences.PauseMenuSettings;
import de.mephisto.vpin.ui.preferences.dialogs.PreferencesDialogs;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.layout.Pane;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.util.PreferenceBindingUtil.debouncer;

public class InputPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(InputPreferencesController.class);

  @FXML
  private Button recordBtn;

  @FXML
  private TextField filterListText;

  @FXML
  private Pane fullScreenWarning;

  @FXML
  private Label fullScreenText;

  @FXML
  private Pane exclusiveFullscreenWarning;

  @FXML
  private Label exclusiveFullscreenText;

  @FXML
  private Spinner<Integer> inputDebounceSpinner;

  @FXML
  private void onButtonRecord() {
    PreferencesDialogs.openButtonRecorder();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    fullScreenWarning.managedProperty().bindBidirectional(fullScreenWarning.visibleProperty());
    exclusiveFullscreenWarning.managedProperty().bindBidirectional(exclusiveFullscreenWarning.visibleProperty());

    PauseMenuSettings pauseMenuSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.PAUSE_MENU_SETTINGS, PauseMenuSettings.class);

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100000, pauseMenuSettings.getInputDebounceMs());
    factory.setAmountToStepBy(100);
    inputDebounceSpinner.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> debouncer.debounce("inputDebounce", () -> {
      int value1 = Integer.parseInt(String.valueOf(t1));
      pauseMenuSettings.setInputDebounceMs(value1);
      client.getPreferenceService().setJsonPreference(pauseMenuSettings);
    }, 1000));

    filterListText.textProperty().addListener((observableValue, s, t1) -> debouncer.debounce("filterList", () -> {
      pauseMenuSettings.setInputFilterList(t1);
      client.getPreferenceService().setJsonPreference(pauseMenuSettings);
    }, 500));

    JFXFuture.supplyAsync(() -> client.getVpxService().checkPauseMenu().getExclusiveFullscreen())
        .thenAcceptLater(emulators -> {
          exclusiveFullscreenText.setText(Messages.get("pref.inputs.exclusive_fullscreen_text", String.join(", ", emulators)));
          exclusiveFullscreenWarning.setVisible(!emulators.isEmpty());
        })
        .onErrorLater(e -> LOG.error("Failed to check the VPX settings: {}", e.getMessage(), e));

    if (client.getFrontendService().getFrontendCached().getFrontendType().equals(FrontendType.Popper)) {
      JFXFuture.supplyAsync(() -> {
        return client.getEmulatorService().getVpxGameEmulators().stream()
            .filter(GameEmulatorRepresentation::isEnabled)
            .filter(InputPreferencesController::isTrueFullscreenEnabled)
            .map(GameEmulatorRepresentation::getName)
            .toList();
      }).thenAcceptLater(emulators -> {
        fullScreenText.setText(Messages.get("pref.inputs.true_fullscreen_text", String.join(", ", emulators)));
        fullScreenWarning.setVisible(!emulators.isEmpty());
      }).onErrorLater(e -> LOG.error("Failed to check the launch scripts: {}", e.getMessage(), e));
    }
  }

  private static boolean isTrueFullscreenEnabled(GameEmulatorRepresentation emulator) {
    String script = emulator.getLaunchScript() != null ? emulator.getLaunchScript().getScript() : null;
    return !StringUtils.isEmpty(script) && script.lines()
        .anyMatch(line -> line.contains("FSMODE=EnableTrueFullScreen") && !line.toLowerCase().contains("rem"));
  }
}
