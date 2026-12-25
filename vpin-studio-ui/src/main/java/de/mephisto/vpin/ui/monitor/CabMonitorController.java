package de.mephisto.vpin.ui.monitor;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.monitor.MonitoringMode;
import de.mephisto.vpin.restclient.monitor.MonitoringSettings;
import de.mephisto.vpin.restclient.monitor.PlayfieldRotation;
import de.mephisto.vpin.ui.ToolbarController;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.util.StringConverter;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.Arrays;
import java.util.List;
import java.util.ResourceBundle;
import java.util.function.Consumer;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class CabMonitorController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(CabMonitorController.class);
  public static final double MIN_ZOOM = 0.2;
  private final Debouncer debouncer = new Debouncer();
  public static final int DEBOUNCE_MS = 200;
  public static String MODAL_STATE_ID = "cabinetMonitorController";
  /**
   * Local setting of this client: the monitor is opened again on the next start.
   */
  public static final String OPEN_STATE = "cabinetMonitorOpen";
  private static final Object SETTINGS_LOCK = new Object();

  private double scaling = 1;

  @FXML
  private ScrollPane scrollPane;

  @FXML
  private MenuButton screenMenuButton;

  @FXML
  private ComboBox<MonitoringMode> monitoringModeCombo;

  @FXML
  private ComboBox<PlayfieldRotation> playfieldRotationCombo;

  @FXML
  private HBox playfieldRotationBox;

  @FXML
  private Separator playfieldRotationSeparator;

  @FXML
  private Spinner<Integer> refreshInterval;

  @FXML
  private Button zoomInBtn;

  @FXML
  private Button zoomOutBtn;

  @FXML
  private Button reloadBtn;

  private Thread screenRefresher;
  private Stage stage;
  private IMonitoringView monitoringView;
  private volatile boolean refreshEnabled = true;

  private File folder;

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onScreenshot() {
    DirectoryChooser chooser = new DirectoryChooser();
    chooser.setTitle(Messages.get("dialog.select_target_folder"));

    if (folder != null && folder.exists()) {
      chooser.setInitialDirectory(folder);
    }
    File targetFolder = chooser.showDialog(stage);

    if (targetFolder != null && targetFolder.exists()) {
      this.folder = targetFolder;
      ProgressResultModel resultModel = ProgressDialog.createProgressDialog(new ScreenshotsDownloadProgressModel(Messages.get("dialog.download_screenshots"), targetFolder, isMonitorsMode()));
      if (!resultModel.getResults().isEmpty()) {
        File target = (File) resultModel.getResults().getFirst();
        WidgetFactory.showInformation(stage, Messages.get("dialog.screenshots_generated"), Messages.get("msg.downloaded", target.getAbsolutePath()));
      }
      else if (!resultModel.isCancelled()) {
        WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.screenshots_failed"));
      }
    }
  }

  @FXML
  private void zoomOut() {
    scaling = scaling - 0.1;
    if (scaling < MIN_ZOOM) {
      scaling = MIN_ZOOM;
    }
    monitoringView.setZoom(scaling);

    Platform.runLater(() -> {
      refreshPreview();
      saveScaling();
    });
  }

  @FXML
  private void zoomIn() {
    scaling = scaling + 0.1;
    if (scaling > 1) {
      scaling = 1;
    }
    monitoringView.setZoom(scaling);

    Platform.runLater(() -> {
      refreshPreview();
      saveScaling();
    });
  }

  /**
   * The screens of the frontend or the monitors have been changed.
   */
  @FXML
  private void onClearCache() {
    reloadBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> {
      client.getFrontendService().clearCache();
      client.getSystemService().getSystemSummary(true);
      return client.getRecorderService().getRecordingScreens();
    }).thenAcceptLater(recordingScreens -> {
      reloadBtn.setDisable(false);
      if (refreshEnabled) {
        refreshScreensMenu(recordingScreens);
        updateMonitoringMode(monitoringModeCombo.getValue());
      }
    }).onErrorLater(e -> {
      LOG.error("Failed to reload the screens: {}", e.getMessage(), e);
      reloadBtn.setDisable(false);
    });
  }

  private void saveScaling() {
    updateSettings(settings -> settings.setScaling(scaling));
  }

  /**
   * Only changes single values of the latest settings, so that the changes of the other controls are kept.
   */
  private static void updateSettings(@NonNull Consumer<MonitoringSettings> change) {
    synchronized (SETTINGS_LOCK) {
      MonitoringSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class);
      if (settings != null) {
        change.accept(settings);
        client.getPreferenceService().setJsonPreference(settings);
      }
    }
  }

  private boolean isMonitorsMode() {
    return MonitoringMode.monitors.equals(monitoringModeCombo.getValue());
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    MonitoringSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class);
    scaling = settings.getScaling();

    monitoringModeCombo.setItems(FXCollections.observableList(Arrays.asList(MonitoringMode.values())));
    MonitoringMode monitoringMode = settings.getMonitoringMode();
    if (monitoringMode == null) {
      monitoringMode = MonitoringMode.frontendScreens;
    }
    monitoringModeCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(MonitoringMode mode) {
        return mode != null ? Messages.get("monitor.mode." + mode.name()) : "";
      }

      @Override
      public MonitoringMode fromString(String string) {
        return null;
      }
    });
    monitoringModeCombo.setValue(monitoringMode);

    playfieldRotationCombo.setItems(FXCollections.observableList(Arrays.asList(PlayfieldRotation.values())));
    playfieldRotationCombo.setValue(settings.getPlayfieldRotation());
    updateToolbar(monitoringMode);
    playfieldRotationCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      updateSettings(s -> s.setPlayfieldRotation(newValue));
      if (monitoringView != null) {
        monitoringView.setPlayfieldRotation(newValue);
      }
    });

    monitoringModeCombo.valueProperty().addListener(new ChangeListener<MonitoringMode>() {
      @Override
      public void changed(ObservableValue<? extends MonitoringMode> observable, MonitoringMode oldValue, MonitoringMode newValue) {
        Platform.runLater(() -> {
          updateToolbar(newValue);
          updateSettings(s -> s.setMonitoringMode(newValue));
          updateMonitoringMode(newValue);
        });
      }
    });
  }

  private void updateToolbar(MonitoringMode mode) {
    screenMenuButton.setDisable(mode.equals(MonitoringMode.monitors));
    boolean streaming = mode.equals(MonitoringMode.streamingView);
    // the streaming view always uses the whole width
    zoomInBtn.setDisable(streaming);
    zoomOutBtn.setDisable(streaming);
    playfieldRotationBox.setVisible(streaming);
    playfieldRotationBox.setManaged(streaming);
    playfieldRotationSeparator.setVisible(streaming);
    playfieldRotationSeparator.setManaged(streaming);
  }

  public void setData(Stage stage) {
    this.stage = stage;

    MonitoringSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class);
    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 60, settings.getRefreshInterval());
    refreshInterval.setValueFactory(factory);
    refreshInterval.valueProperty().addListener((observable, oldValue, newValue) -> {
      debouncer.debounce("refresh", () -> {
        refreshPreview();
        if (refreshEnabled) {
          MonitoringManager.getInstance().setMonitoringRefreshIntervalSec(newValue);
        }
        updateSettings(s -> s.setRefreshInterval(newValue));
      }, 300);
    });

    refreshScreensMenu(client.getRecorderService().getRecordingScreens());

    stage.widthProperty().addListener(new ChangeListener<Number>() {
      @Override
      public void changed(ObservableValue<? extends Number> observable, Number oldValue, Number newValue) {
        refreshPreview();
      }
    });

    stage.heightProperty().addListener(new ChangeListener<Number>() {
      @Override
      public void changed(ObservableValue<? extends Number> observable, Number oldValue, Number newValue) {
        refreshPreview();
      }
    });

    stage.setOnHiding(new EventHandler<WindowEvent>() {
      @Override
      public void handle(WindowEvent event) {
        refreshEnabled = false;
        MonitoringManager.getInstance().setMonitoringRefreshIntervalSec(Integer.MAX_VALUE);
        LocalUISettings.saveProperty(OPEN_STATE, "false");
        ToolbarController.INSTANCE.onMonitorClose();
      }
    });

    screenRefresher = new Thread(() -> {
      try {
        LOG.info("Cabinet Monitor Refresh");
        while (refreshEnabled) {
          Platform.runLater(() -> {
            refreshPreview();
          });

          Thread.sleep(500);
        }
        LOG.info("Cab monitoring thread exited.");
      }
      catch (Exception e) {
        LOG.error("Error in monitor refresh thread: " + e.getMessage(), e);
      }
      finally {
        LOG.info("Exited monitor refresh thread.");
      }
    }, "Cabinet Monitor Refresher");
    screenRefresher.setDaemon(true);

    updateMonitoringMode(monitoringModeCombo.getValue());
    MonitoringManager.getInstance().setMonitoringRefreshIntervalSec(refreshInterval.getValue());
    screenRefresher.start();
    LocalUISettings.saveProperty(OPEN_STATE, "true");
  }

  private void refreshScreensMenu(List<FrontendPlayerDisplay> recordingScreens) {
    MonitoringSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class);
    screenMenuButton.getItems().clear();
    for (FrontendPlayerDisplay recordingScreen : recordingScreens) {
      VPinScreen screen = recordingScreen.getScreen();
      CustomMenuItem item = new CustomMenuItem();
      CheckBox checkBox = new CheckBox();
      checkBox.setText(recordingScreen.getName());
      checkBox.getStyleClass().add("sm-text");
      checkBox.setStyle("-fx-font-size: 1em;-fx-padding: 0 6 0 6;");
      checkBox.setPrefHeight(30);
      checkBox.setSelected(!settings.getDisabledScreens().contains(screen));
      item.setContent(checkBox);
      item.setGraphic(WidgetFactory.createIcon("mdi2m-monitor"));
      item.setOnAction(actionEvent -> {
        boolean enabled = checkBox.isSelected();
        updateSettings(s -> {
          s.getDisabledScreens().remove(screen);
          if (!enabled) {
            s.getDisabledScreens().add(screen);
          }
        });
        refreshPreviewPanelVisibilities();
      });
      screenMenuButton.getItems().add(item);
    }
  }

  private void updateMonitoringMode(MonitoringMode value) {
    if (monitoringView != null) {
      monitoringView.dispose();
    }

    switch (value) {
      case monitors: {
        monitoringView = new MonitorsView(stage, this, scrollPane);
        break;
      }
      case frontendScreens: {
        monitoringView = new ScreensView(stage, this, scrollPane);
        break;
      }
      case streamingView: {
        monitoringView = new StreamingView(stage, this, scrollPane);
        break;
      }
    }
    refreshPreviewPanelVisibilities();
  }

  private void refreshPreviewPanelVisibilities() {
    MonitoringSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class);
    List<VPinScreen> disabledScreens = settings.getDisabledScreens();
    monitoringView.updateScreens(disabledScreens);
  }

  private void refreshPreview() {
    debouncer.debounce("resizeMonitors", () -> {
      Platform.runLater(() -> {
        // the window may have been closed in the meantime
        if (refreshEnabled) {
          monitoringView.refresh();
        }
      });
    }, DEBOUNCE_MS);
  }

  @Override
  public void onDialogCancel() {

  }
}
