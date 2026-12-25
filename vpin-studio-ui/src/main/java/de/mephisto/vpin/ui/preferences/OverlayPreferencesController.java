package de.mephisto.vpin.ui.preferences;

import javafx.scene.layout.Pane;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.preferences.OverlaySettings;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.preferences.dialogs.PreferencesDialogs;
import javafx.animation.PauseTransition;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.util.PreferenceBindingUtil.debouncer;

public class OverlayPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(OverlayPreferencesController.class);

  private static final int TEST_SECONDS = 10;

  @FXML
  private CheckBox showOverlayOnStartupCheckbox;

  @FXML
  private RadioButton radioB;

  @FXML
  private RadioButton radioC;

  @FXML
  private RadioButton radioD;

  @FXML
  private ComboBox<MonitorInfo> screenInfoComboBox;

  @FXML
  private TextField externalPageUrl;

  @FXML
  private Pane exclusiveFullscreenWarning;

  @FXML
  private Label exclusiveFullscreenText;

  @FXML
  private void onOpenExternalPage() {
    String url = this.externalPageUrl.getText();
    Studio.browse(url);
  }

  @FXML
  private Button testBtn;

  @FXML
  private void onTestClick() {
    testBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getSystemService().testOverlay(TEST_SECONDS))
        .thenAcceptLater(available -> {
          if (!available) {
            testBtn.setDisable(false);
            WidgetFactory.showAlert(Studio.stage, Messages.get("pref.overlay.test_overlay"), Messages.get("pref.overlay.test_overlay_unavailable"));
            return;
          }
          //the overlay hides itself after the test time
          PauseTransition pause = new PauseTransition(Duration.seconds(TEST_SECONDS));
          pause.setOnFinished(e -> testBtn.setDisable(false));
          pause.play();
        })
        .onErrorLater(e -> {
          testBtn.setDisable(false);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        });
  }

  @FXML
  private void onButtonRecord() {
    PreferencesDialogs.openButtonRecorder();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    exclusiveFullscreenWarning.managedProperty().bindBidirectional(exclusiveFullscreenWarning.visibleProperty());
    JFXFuture.supplyAsync(() -> client.getVpxService().checkPauseMenu().getExclusiveFullscreen())
        .thenAcceptLater(emulators -> {
          exclusiveFullscreenText.setText(Messages.get("pref.inputs.exclusive_fullscreen_text", String.join(", ", emulators)));
          exclusiveFullscreenWarning.setVisible(!emulators.isEmpty());
        })
        .onErrorLater(e -> LOG.error("Failed to check the VPX settings: {}", e.getMessage(), e));

    OverlaySettings overlaySettings = client.getPreferenceService().getJsonPreference(PreferenceNames.OVERLAY_SETTINGS, OverlaySettings.class);

    screenInfoComboBox.setItems(FXCollections.observableList(client.getSystemService().getSystemSummary().getMonitorInfos()));
    if (overlaySettings.getOverlayScreenId() == -1) {
      screenInfoComboBox.setValue(client.getSystemService().getSystemSummary().getPrimaryMonitor());
    }
    else {
      screenInfoComboBox.setValue(client.getSystemService().getSystemSummary().getMonitorInfo(overlaySettings.getOverlayScreenId()));
    }
    screenInfoComboBox.valueProperty().addListener(new ChangeListener<MonitorInfo>() {
      @Override
      public void changed(ObservableValue<? extends MonitorInfo> observable, MonitorInfo oldValue, MonitorInfo newValue) {
        overlaySettings.setOverlayScreenId(newValue.getId());
        client.getPreferenceService().setJsonPreference(overlaySettings);
      }
    });

    showOverlayOnStartupCheckbox.setSelected(overlaySettings.isShowOnStartup());
    showOverlayOnStartupCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      overlaySettings.setShowOnStartup(newValue);
      client.getPreferenceService().setJsonPreference(overlaySettings);
    });

    radioB.setUserData(OverlaySettings.DESIGN_HS_PLAYERS_OFFLINE);
    radioC.setUserData("-hs");
    radioD.setUserData("-hs-plrs-iframe");

    String value = overlaySettings.getDesignType();

    ToggleGroup toggleGroup = new ToggleGroup();
    radioB.setToggleGroup(toggleGroup);
    radioC.setToggleGroup(toggleGroup);
    radioD.setToggleGroup(toggleGroup);

    externalPageUrl.setDisable(true);
    switch (value) {
      case "-hs": {
        toggleGroup.selectToggle(radioC);
        break;
      }
      case "-hs-plrs-iframe": {
        toggleGroup.selectToggle(radioD);
        externalPageUrl.setDisable(false);
        break;
      }
      default: {
        toggleGroup.selectToggle(radioB);
        break;
      }
    }

    toggleGroup.selectedToggleProperty().addListener((observableValue, toggle, t1) -> {
      String type = (String) t1.getUserData();
      externalPageUrl.setDisable(!type.contains("iframe"));
      overlaySettings.setDesignType(type);
      client.getPreferenceService().setJsonPreference(overlaySettings);
    });

    externalPageUrl.setText(overlaySettings.getPageUrl());
    externalPageUrl.textProperty().addListener((observableValue, s, t1) -> debouncer.debounce("overlayPageUrl", () -> {
      overlaySettings.setPageUrl(t1);
      client.getPreferenceService().setJsonPreference(overlaySettings);
    }, 300));
  }
}
