package de.mephisto.vpin.ui.preferences.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.controller.GameController;
import de.mephisto.vpin.commons.utils.controller.GameControllerInputListener;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.preferences.PauseMenuSettings;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

public class KeyBindingsDialogController implements Initializable, DialogController, GameControllerInputListener {
  private final static Logger LOG = LoggerFactory.getLogger(KeyBindingsDialogController.class);
  public static final String PRESS_KEY = Messages.get("dialog.press_key");

  @FXML
  private Button cancelBtn;

  @FXML
  private Button okBtn;

  @FXML
  private Button deleteStartBtn;

  @FXML
  private Button deletePauseBtn;

  @FXML
  private Button deleteLeftBtn;

  @FXML
  private Button deleteOverlayBtn;

  @FXML
  private Button deleteScreenshotBtn;

  @FXML
  private Button deleteRightBtn;

  @FXML
  private Button deleteVrBtn;

  @FXML
  private Button deletePlayerSwitchBtn;

  @FXML
  private Button bindPlayerSwitchBtn;

  @FXML
  private Label keyCodePlayerSwitch;

  @FXML
  private CheckBox doublePressPlayerSwitchCheckbox;

  @FXML
  private Button deleteResetBtn;

  @FXML
  private Button deleteRecordingBtn;

  @FXML
  private Button bindScreenshotBtn;

  @FXML
  private Button bindStartBtn;

  @FXML
  private Button bindPauseBtn;

  @FXML
  private Button bindLeftBtn;

  @FXML
  private Button bindOverlayBtn;

  @FXML
  private Button bindRightBtn;

  @FXML
  private Button bindResetBtn;

  @FXML
  private Button bindRecordingBtn;

  @FXML
  private Button bindVrButton;

  @FXML
  private Label keyCodeStart;

  @FXML
  private Label keyCodePause;

  @FXML
  private Label keyCodeScreenshot;

  @FXML
  private Label keyCodeLeft;

  @FXML
  private Label keyCodeRight;

  @FXML
  private Label keyCodeOverlay;

  @FXML
  private Label keyCodeReset;

  @FXML
  private Label keyCodeRecording;

  @FXML
  private Label keyToggleVr;

  @FXML
  private CheckBox doublePressResetCheckbox;

  @FXML
  private CheckBox doublePressOverlayCheckbox;

  @FXML
  private CheckBox doublePressScreenshotCheckbox;

  @FXML
  private CheckBox doublePressPauseCheckbox;

  @FXML
  private CheckBox doublePressRecordingCheckbox;

  @FXML
  private CheckBox doublePressVrCheckbox;

  @FXML
  private Spinner<Integer> doublePressIntervalSpinner;

  private PauseMenuSettings pauseMenuSettings;

  @FXML
  private void onDeleteBinding(ActionEvent e) {
    Button source = (Button) e.getSource();
    if (source.equals(deletePauseBtn)) {
      pauseMenuSettings.setPauseButton(null);
    }
    else if (source.equals(deleteStartBtn)) {
      pauseMenuSettings.setStartButton(null);
    }
    else if (source.equals(deleteLeftBtn)) {
      pauseMenuSettings.setLeftButton(null);
    }
    else if (source.equals(deleteRightBtn)) {
      pauseMenuSettings.setRightButton(null);
    }
    else if (source.equals(deleteOverlayBtn)) {
      pauseMenuSettings.setOverlayButton(null);
    }
    else if (source.equals(deleteScreenshotBtn)) {
      pauseMenuSettings.setScreenshotButton(null);
    }
    else if (source.equals(deleteResetBtn)) {
      pauseMenuSettings.setResetButton(null);
    }
    else if (source.equals(deleteRecordingBtn)) {
      pauseMenuSettings.setRecordingButton(null);
    }
    else if (source.equals(deleteVrBtn)) {
      pauseMenuSettings.setVrToggleButton(null);
    }
    else if (source.equals(deletePlayerSwitchBtn)) {
      pauseMenuSettings.setPlayerSwitchButton(null);
    }
    refreshView();
  }

  @FXML
  private void onBindClick(ActionEvent e) {
    refreshView();
    Button source = (Button) e.getSource();
    if (source.equals(bindPauseBtn)) {
      bindPauseBtn.setDisable(true);
      keyCodePause.setText(PRESS_KEY);
      keyCodePause.requestFocus();
    }
    else if (source.equals(bindStartBtn)) {
      bindStartBtn.setDisable(true);
      keyCodeStart.setText(PRESS_KEY);
      keyCodeStart.requestFocus();
    }
    else if (source.equals(bindLeftBtn)) {
      bindLeftBtn.setDisable(true);
      keyCodeLeft.setText(PRESS_KEY);
      keyCodeLeft.requestFocus();
    }
    else if (source.equals(bindRightBtn)) {
      bindRightBtn.setDisable(true);
      keyCodeRight.setText(PRESS_KEY);
      keyCodeRight.requestFocus();
    }
    else if (source.equals(bindOverlayBtn)) {
      bindOverlayBtn.setDisable(true);
      keyCodeOverlay.setText(PRESS_KEY);
      keyCodeOverlay.requestFocus();
    }
    else if (source.equals(bindScreenshotBtn)) {
      bindScreenshotBtn.setDisable(true);
      keyCodeScreenshot.setText(PRESS_KEY);
      keyCodeScreenshot.requestFocus();
    }
    else if (source.equals(bindResetBtn)) {
      bindResetBtn.setDisable(true);
      keyCodeReset.setText(PRESS_KEY);
      keyCodeReset.requestFocus();
    }
    else if (source.equals(bindRecordingBtn)) {
      bindRecordingBtn.setDisable(true);
      keyCodeRecording.setText(PRESS_KEY);
      keyCodeRecording.requestFocus();
    }
    else if (source.equals(bindVrButton)) {
      bindVrButton.setDisable(true);
      keyToggleVr.setText(PRESS_KEY);
      keyToggleVr.requestFocus();
    }
    else if (source.equals(bindPlayerSwitchBtn)) {
      bindPlayerSwitchBtn.setDisable(true);
      keyCodePlayerSwitch.setText(PRESS_KEY);
      keyCodePlayerSwitch.requestFocus();
    }
  }

  private void refreshView() {
    bindPauseBtn.setDisable(false);
    bindStartBtn.setDisable(false);
    bindLeftBtn.setDisable(false);
    bindRightBtn.setDisable(false);
    bindOverlayBtn.setDisable(false);
    bindResetBtn.setDisable(false);
    bindRecordingBtn.setDisable(false);
    bindScreenshotBtn.setDisable(false);
    bindVrButton.setDisable(false);
    bindPlayerSwitchBtn.setDisable(false);

    keyCodePause.setText(getInputValue(pauseMenuSettings.getPauseButton()));
    keyCodeStart.setText(getInputValue(pauseMenuSettings.getStartButton()));
    keyCodeLeft.setText(getInputValue(pauseMenuSettings.getLeftButton()));
    keyCodeRight.setText(getInputValue(pauseMenuSettings.getRightButton()));
    keyCodeOverlay.setText(getInputValue(pauseMenuSettings.getOverlayButton()));
    keyCodeScreenshot.setText(getInputValue(pauseMenuSettings.getScreenshotButton()));
    keyCodeReset.setText(getInputValue(pauseMenuSettings.getResetButton()));
    keyCodeRecording.setText(getInputValue(pauseMenuSettings.getRecordingButton()));
    keyToggleVr.setText(getInputValue(pauseMenuSettings.getVrToggleButton()));
    keyCodePlayerSwitch.setText(getInputValue(pauseMenuSettings.getPlayerSwitchButton()));

    doublePressResetCheckbox.setSelected(pauseMenuSettings.isResetButtonDoublePress());
    doublePressOverlayCheckbox.setSelected(pauseMenuSettings.isOverlayButtonDoublePress());
    doublePressScreenshotCheckbox.setSelected(pauseMenuSettings.isScreenshotButtonDoublePress());
    doublePressPauseCheckbox.setSelected(pauseMenuSettings.isPauseButtonDoublePress());
    doublePressRecordingCheckbox.setSelected(pauseMenuSettings.isRecordingButtonDoublePress());
    doublePressVrCheckbox.setSelected(pauseMenuSettings.isVrToggleButtonDoublePress());
    doublePressPlayerSwitchCheckbox.setSelected(pauseMenuSettings.isPlayerSwitchButtonDoublePress());
  }

  private String getInputValue(String customButton) {
    if (!StringUtils.isEmpty(customButton)) {
      return customButton;
    }
    return "-";
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    doDestroy();
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onSave(ActionEvent e) {
    doDestroy();
    client.getPreferenceService().setJsonPreference(pauseMenuSettings);
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onDelete(ActionEvent e) {
    pauseMenuSettings.setPauseButton(null);
    pauseMenuSettings.setStartButton(null);
    pauseMenuSettings.setLeftButton(null);
    pauseMenuSettings.setRightButton(null);
    pauseMenuSettings.setOverlayButton(null);
    pauseMenuSettings.setResetButton(null);
    pauseMenuSettings.setRecordingButton(null);
    pauseMenuSettings.setScreenshotButton(null);
    pauseMenuSettings.setVrToggleButton(null);
    pauseMenuSettings.setPlayerSwitchButton(null);
    pauseMenuSettings.setResetButtonDoublePress(false);
    pauseMenuSettings.setOverlayButtonDoublePress(false);
    pauseMenuSettings.setScreenshotButtonDoublePress(false);
    pauseMenuSettings.setPauseButtonDoublePress(false);
    pauseMenuSettings.setRecordingButtonDoublePress(false);
    pauseMenuSettings.setVrToggleButtonDoublePress(false);
    pauseMenuSettings.setPlayerSwitchButtonDoublePress(false);
    client.getPreferenceService().setJsonPreference(pauseMenuSettings);
    refreshView();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    pauseMenuSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.PAUSE_MENU_SETTINGS, PauseMenuSettings.class);

    doublePressResetCheckbox.selectedProperty().addListener((obs, o, n) -> pauseMenuSettings.setResetButtonDoublePress(n));
    doublePressOverlayCheckbox.selectedProperty().addListener((obs, o, n) -> pauseMenuSettings.setOverlayButtonDoublePress(n));
    doublePressScreenshotCheckbox.selectedProperty().addListener((obs, o, n) -> pauseMenuSettings.setScreenshotButtonDoublePress(n));
    doublePressPauseCheckbox.selectedProperty().addListener((obs, o, n) -> pauseMenuSettings.setPauseButtonDoublePress(n));
    doublePressRecordingCheckbox.selectedProperty().addListener((obs, o, n) -> pauseMenuSettings.setRecordingButtonDoublePress(n));
    doublePressVrCheckbox.selectedProperty().addListener((obs, o, n) -> pauseMenuSettings.setVrToggleButtonDoublePress(n));
    doublePressPlayerSwitchCheckbox.selectedProperty().addListener((obs, o, n) -> pauseMenuSettings.setPlayerSwitchButtonDoublePress(n));

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(50, 2000, pauseMenuSettings.getDoublePressIntervalMs(), 10);
    doublePressIntervalSpinner.setValueFactory(factory);
    factory.valueProperty().addListener((obs, o, n) -> {
      if (n != null) {
        pauseMenuSettings.setDoublePressIntervalMs(n);
      }
    });

    GameController.getInstance().addListener(this);
    refreshView();
  }

  @Override
  public void onDialogCancel() {
    doDestroy();
  }

  @Override
  public void controllerEvent(String value) {
    Platform.runLater(() -> {
      if (bindPauseBtn.isDisabled()) {
        bindPauseBtn.setDisable(false);
        keyCodePause.setText(value);
        pauseMenuSettings.setPauseButton(value);
        LOG.info("Registered " + value + " for pause.");
      }
      else if (bindStartBtn.isDisabled()) {
        bindStartBtn.setDisable(false);
        keyCodeStart.setText(value);
        pauseMenuSettings.setStartButton(value);
        LOG.info("Registered " + value + " for start.");
      }
      else if (bindLeftBtn.isDisabled()) {
        bindLeftBtn.setDisable(false);
        keyCodeLeft.setText(value);
        pauseMenuSettings.setLeftButton(value);
        LOG.info("Registered " + value + " for left.");
      }
      else if (bindRightBtn.isDisabled()) {
        bindRightBtn.setDisable(false);
        keyCodeRight.setText(value);
        pauseMenuSettings.setRightButton(value);
        LOG.info("Registered " + value + " for right.");
      }
      else if (bindOverlayBtn.isDisabled()) {
        bindOverlayBtn.setDisable(false);
        keyCodeOverlay.setText(value);
        pauseMenuSettings.setOverlayButton(value);
        LOG.info("Registered " + value + " for overlay.");
      }
      else if (bindScreenshotBtn.isDisabled()) {
        bindScreenshotBtn.setDisable(false);
        keyCodeScreenshot.setText(value);
        pauseMenuSettings.setScreenshotButton(value);
        LOG.info("Registered " + value + " for screenshots.");
      }
      else if (bindResetBtn.isDisabled()) {
        bindResetBtn.setDisable(false);
        keyCodeReset.setText(value);
        pauseMenuSettings.setResetButton(value);
        LOG.info("Registered " + value + " for reset.");
      }
      else if (bindRecordingBtn.isDisabled()) {
        bindRecordingBtn.setDisable(false);
        keyCodeRecording.setText(value);
        pauseMenuSettings.setRecordingButton(value);
        LOG.info("Registered " + value + " for recording.");
      }
      else if (bindVrButton.isDisabled()) {
        bindVrButton.setDisable(false);
        keyToggleVr.setText(value);
        pauseMenuSettings.setVrToggleButton(value);
        LOG.info("Registered " + value + " for VR toggle.");
      }
      else if (bindPlayerSwitchBtn.isDisabled()) {
        bindPlayerSwitchBtn.setDisable(false);
        keyCodePlayerSwitch.setText(value);
        pauseMenuSettings.setPlayerSwitchButton(value);
        LOG.info("Registered " + value + " for player switch.");
      }
      refreshView();
    });
  }

  private void doDestroy() {
    GameController.getInstance().removeListener(this);
  }
}
