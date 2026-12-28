package de.mephisto.vpin.ui.recorder.dialogs;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.recorder.RecorderSettings;
import de.mephisto.vpin.restclient.recorder.RecordingData;
import de.mephisto.vpin.restclient.recorder.RecordingDataSummary;
import de.mephisto.vpin.restclient.recorder.RecordingMode;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.jobs.JobPoller;
import de.mephisto.vpin.ui.jobs.JobUpdatesListener;
import de.mephisto.vpin.ui.recorder.RecorderController;
import de.mephisto.vpin.ui.recorder.RecorderSettingsUpdater;
import de.mephisto.vpin.ui.tables.dialogs.TableAssetManagerDialogController;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.Studio.Features;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class RecordingProgressDialogController implements Initializable, DialogController, JobUpdatesListener {
  private final static Logger LOG = LoggerFactory.getLogger(RecordingProgressDialogController.class);

  @FXML
  private Button cancelBtn;

  @FXML
  private Button recordBtn;

  @FXML
  private Button stopBtn;

  @FXML
  private Label tablesLabel;

  @FXML
  private Label pTableLabel;

  @FXML
  private Label totalRecordingsLabel;

  @FXML
  private Label statusLabel;

  @FXML
  private ProgressBar progressBar;

  @FXML
  private Pane recordingProgressPanel;

  @FXML
  private Pane emulatorRecordingPanel;
  @FXML
  private RadioButton emulatorRecordingRadio;
  @FXML
  private Pane frontendRecordingPanel;
  @FXML
  private RadioButton frontendRecordingRadio;

  @FXML
  private CheckBox disableNvidiaDetectionCheckbox;

  @FXML
  private CheckBox customLauncherCheckbox;

  @FXML
  private CheckBox primaryCheckbox;

  @FXML
  private Label primaryLabel;

  @FXML
  private ComboBox<String> launcherCombo;

  @FXML
  private VBox emulatorSettings;

  @FXML
  private Pane vpxSettings;


  private Stage stage;
  private RecorderController recorderController;
  private RecordingDataSummary recordingDataSummary;

  private GameRepresentation game;
  private volatile JobDescriptor jobDescriptor;
  private Thread jobRefreshThread;
  private final AtomicBoolean finished = new AtomicBoolean(false);
  private RecorderSettings settings;

  @FXML
  private void onCancelClick(ActionEvent e) {
    stage.close();
  }

  @FXML
  private void onStop(ActionEvent e) {
    client.getRecorderService().stopRecording(jobDescriptor);
    finishRecording(true);
  }

  @FXML
  private void onRecord(ActionEvent e) {
    try {
      jobDescriptor = client.getRecorderService().startRecording(recordingDataSummary);
    }
    catch (Exception ex) {
      LOG.error("Failed to start recording: {}", ex.getMessage(), ex);
      WidgetFactory.showAlert(stage, Messages.get("dialog.recording_failed"), ex.getMessage());
      return;
    }

    TableAssetManagerDialogController.close();

    if (client.getSystemService().isLocal()) {
      new Thread(() -> {
        try {
          Thread.sleep(1000);
        }
        catch (InterruptedException ex) {
          //ignore
        }

        Platform.runLater(() -> {
          // the recording may have failed within the first second
          if (!finished.get()) {
            Studio.stage.setIconified(true);
          }
        });
      }).start();

    }

    finished.set(false);
    recordBtn.setVisible(false);
    cancelBtn.setVisible(false);
    stopBtn.setVisible(true);
    progressBar.setDisable(false);

    frontendRecordingRadio.setDisable(true);
    emulatorRecordingRadio.setDisable(true);
    launcherCombo.setDisable(true);
    customLauncherCheckbox.setDisable(true);
    primaryCheckbox.setDisable(true);

    emulatorRecordingPanel.getStyleClass().remove("sm-option-card-selected");
    frontendRecordingPanel.getStyleClass().remove("sm-option-card-selected");

    progressBar.setProgress(ProgressIndicator.INDETERMINATE_PROGRESS);

    JobPoller.getInstance().setPolling();
    JobPoller.getInstance().addListener(this);

    jobRefreshThread = new Thread(() -> {
      while (!this.jobDescriptor.isFinished() && !this.jobDescriptor.isCancelled() && !finished.get()) {
        Platform.runLater(() -> {
          refreshJobStatus();
          progressBar.setProgress(jobDescriptor.getProgress());
        });
        try {
          Thread.sleep(1000);
        }
        catch (InterruptedException ex) {
          //ignore
        }
      }
      finishRecording(false);
    }, "Recording Progress Refresher");
    jobRefreshThread.setDaemon(true);
    jobRefreshThread.start();
  }

  @Override
  public void jobsRefreshed(List<JobDescriptor> activeJobs) {
    Optional<JobDescriptor> first = activeJobs.stream().filter(j -> j.getUuid().equals(this.jobDescriptor.getUuid())).findFirst();
    if (first.isPresent()) {
      this.jobDescriptor = first.get();
    }
    else {
      this.jobDescriptor.setProgress(1);
    }
  }

  private void refreshJobStatus() {
    if (jobDescriptor.getProgress() > 0) {
      progressBar.setProgress(jobDescriptor.getProgress());
    }

    statusLabel.setText(jobDescriptor.getStatus());
    int gameId = jobDescriptor.getGameId();
    if (gameId > 0) {
      if (this.game == null || this.game.getId() != gameId) {
        if (this.game != null) {
          // the job continues with the next table, so the recording of the previous one is finished
          refreshRecordedTable(this.game.getId());
        }
        this.game = client.getGameService().getGame(gameId);
        if (this.game != null) {
          this.pTableLabel.setText(game.getGameDisplayName());
        }
      }
    }

    totalRecordingsLabel.setText(Messages.get("recorder.recording_progress_dialog.recording_status", jobDescriptor.getTasksExecuted(), recordingDataSummary.size(), jobDescriptor.getUserData()));
  }

  private void finishRecording(boolean cancelled) {
    // called by the stop button and the refresh thread, only the first call finishes the recording
    if (!finished.compareAndSet(false, true)) {
      return;
    }
    JobPoller.getInstance().removeListener(this);
    jobDescriptor.setProgress(1);

    //re-fetch finished job for errors status
    JobDescriptor finishedJob = client.getJobsService().getJob(jobDescriptor.getUuid());
    if (finishedJob != null) {
      jobDescriptor = finishedJob;
    }

    Platform.runLater(() -> {
      Studio.stage.setIconified(false);

      stopBtn.setVisible(false);
      progressBar.setDisable(true);
      cancelBtn.setVisible(true);

      this.pTableLabel.setText("-");
      this.totalRecordingsLabel.setText("-");
      //recorderController.doReload();
      progressBar.setProgress(1);

      // closed later: a dialog opened directly after stage.close() would never be painted and block the UI
      Platform.runLater(stage::close);
      if (game != null) {
        refreshRecordedTable(game.getId());
      }

      if (cancelled) {
        ProgressDialog.createProgressDialog(new CancelRecordingProgressModel());
      }

      // the summary is centered on the main window: an iconified window on Windows sits at -32000/-32000,
      // so wait until the restore has finished, otherwise the modal summary opens off-screen and blocks the UI
      whenMainStageRestored(() -> showSummary(cancelled));
    });
  }

  /**
   * Updates the table in all views, the recorder shows the new media in the table row.
   */
  private static void refreshRecordedTable(int gameId) {
    //give the server some time to detect the new media files
    JFXFuture.runAsync(() -> {
      try {
        Thread.sleep(2000);
      }
      catch (InterruptedException e) {
        //ignore
      }
    }).thenLater(() -> {
      // otherwise the views would show the cached media from before the recording
      client.getFrontendService().clearCache(gameId);
      EventManager.getInstance().notifyTableChange(gameId, null);
    });
  }

  private void showSummary(boolean cancelled) {
    Studio.stage.toFront();
    if (jobDescriptor.getError() != null) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.recording_failed"), jobDescriptor.getError(), jobDescriptor.getErrorHint());
    }
    else if (cancelled) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.recording_cancelled"), Messages.get("dialog.the_recording_has_been_cancelled"), jobDescriptor.getErrorHint());
    }
    else {
      WidgetFactory.showInformation(Studio.stage, Messages.get("dialog.recording_finished"), Messages.get("recorder.recording_progress_dialog.recording_summary", recordingDataSummary.size(), jobDescriptor.getUserData()), jobDescriptor.getErrorHint());
    }
  }

  private static void whenMainStageRestored(Runnable action) {
    JFXFuture.runAsync(() -> {
      // max. 3 seconds, the restore usually takes a few hundred milliseconds
      for (int i = 0; i < 30; i++) {
        if (!Studio.stage.isIconified() && Studio.stage.getX() > -10000 && Studio.stage.getY() > -10000) {
          break;
        }
        try {
          Thread.sleep(100);
        }
        catch (InterruptedException e) {
          return;
        }
      }
      try {
        // let the window manager finish the restore animation
        Thread.sleep(200);
      }
      catch (InterruptedException e) {
        //ignore
      }
    }).thenLater(action);
  }

  public void setData(Stage stage, GameEmulatorRepresentation emulator, RecorderController recorderController, RecordingDataSummary recordingDataSummary) {
    this.stage = stage;
    this.recorderController = recorderController;
    this.recordingDataSummary = recordingDataSummary;
    tablesLabel.setText(Messages.get("recorder.recording_progress_dialog.tables_selected_count", recordingDataSummary.size()));


    vpxSettings.setVisible(emulator.isVpxEmulator());
    // VPX 10.9 has no "-Primary" parameter anymore
    boolean primarySupported = !recorderController.isVpx109Selection(recordingDataSummary);
    for (Control control : List.of(primaryCheckbox, primaryLabel)) {
      control.setVisible(primarySupported);
      control.setManaged(primarySupported);
    }

    if (recordingDataSummary.size() == 1) {
      GameRepresentation game = client.getGameService().getGame(recordingDataSummary.getRecordingData().getFirst().getGameId());
      tablesLabel.setText(game.getGameDisplayName());
    }

    List<RecordingData> recordingData = recordingDataSummary.getRecordingData();
    for (RecordingData data : recordingData) {
      GameRepresentation game = client.getGameService().getGame(data.getGameId());
      if (!emulator.isVpxEmulator() && !emulator.isZaccariaEmulator() && !emulator.isFxEmulator() && !emulator.isMameEmulator() && !emulator.isFpEmulator()) {
        frontendRecordingRadio.setSelected(true);
        emulatorRecordingRadio.setDisable(true);
        launcherCombo.setDisable(true);
        customLauncherCheckbox.setDisable(true);
        primaryCheckbox.setDisable(true);
        break;
      }
      else {
        GameEmulatorRepresentation gameEmulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
        List<String> altExeNames = client.getEmulatorService().getAltExeNames(gameEmulator.getId());
        List<String> filteredAltExeNames = altExeNames.stream()
//            .filter(exe -> !exe.toLowerCase().contains("gl"))
            .collect(Collectors.toList());
        launcherCombo.setItems(FXCollections.observableList(filteredAltExeNames));
        break;
      }
    }


    refresh();
  }

  private void refresh() {
    this.recorderController.refreshScreens();
    totalRecordingsLabel.setText(Messages.get("recorder.recording_progress_dialog.recording_status_initial", recordingDataSummary.size()));
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    settings = client.getPreferenceService().getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);

    vpxSettings.managedProperty().bindBidirectional(vpxSettings.visibleProperty());

    stopBtn.managedProperty().bindBidirectional(stopBtn.visibleProperty());
    recordBtn.managedProperty().bindBidirectional(recordBtn.visibleProperty());
    cancelBtn.managedProperty().bindBidirectional(cancelBtn.visibleProperty());
    stopBtn.setVisible(false);

    ToggleGroup toggleGroup = new ToggleGroup();
    emulatorRecordingRadio.setToggleGroup(toggleGroup);
    frontendRecordingRadio.setToggleGroup(toggleGroup);
    emulatorRecordingPanel.setOnMouseClicked(e -> {
      if (!emulatorRecordingRadio.isDisabled()) {
        emulatorRecordingRadio.setSelected(true);
      }
    });
    frontendRecordingPanel.setOnMouseClicked(e -> {
      if (!frontendRecordingRadio.isDisabled()) {
        frontendRecordingRadio.setSelected(true);
      }
    });

    if (settings.getRecordingMode() == null || settings.getRecordingMode().equals(RecordingMode.emulator)) {
      frontendRecordingPanel.getStyleClass().remove("sm-option-card-selected");
      emulatorRecordingRadio.setSelected(true);
    }
    else {
      emulatorRecordingPanel.getStyleClass().remove("sm-option-card-selected");
      frontendRecordingRadio.setSelected(true);
    }

    emulatorRecordingRadio.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (newValue) {
          if (!emulatorRecordingPanel.getStyleClass().contains("sm-option-card-selected")) {
            emulatorRecordingPanel.getStyleClass().add("sm-option-card-selected");
          }
          frontendRecordingPanel.getStyleClass().remove("sm-option-card-selected");
          settings.setRecordingMode(RecordingMode.emulator);
        }
        else {
          frontendRecordingPanel.getStyleClass().remove("sm-option-card-selected");
        }
        saveSettings();
      }
    });

    frontendRecordingRadio.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (newValue) {
          if (!frontendRecordingPanel.getStyleClass().contains("sm-option-card-selected")) {
            frontendRecordingPanel.getStyleClass().add("sm-option-card-selected");
          }
          emulatorRecordingPanel.getStyleClass().remove("sm-option-card-selected");
          settings.setRecordingMode(RecordingMode.frontend);
        }
        else {
          emulatorRecordingPanel.getStyleClass().remove("sm-option-card-selected");
        }
        saveSettings();
      }
    });

    if (Features.IS_STANDALONE) {
      // there is no frontend to launch the tables with, the server always records in emulator mode
      frontendRecordingPanel.setVisible(false);
      frontendRecordingPanel.setManaged(false);
      emulatorRecordingRadio.setSelected(true);
    }

    disableNvidiaDetectionCheckbox.setSelected(!settings.isNvencEnabled());
    disableNvidiaDetectionCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        settings.setNvencEnabled(!newValue);
        saveSettings();
      }
    });

    if (!StringUtils.isEmpty(settings.getCustomLauncher())) {
      launcherCombo.setValue(settings.getCustomLauncher());
    }

    customLauncherCheckbox.setSelected(settings.isCustomLauncherEnabled());
    customLauncherCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        settings.setCustomLauncherEnabled(newValue);
        launcherCombo.setDisable(!newValue);
        primaryCheckbox.setDisable(!newValue);
        saveSettings();
      }
    });

    primaryCheckbox.setSelected(settings.isPrimaryParam());
    primaryCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        settings.setPrimaryParam(newValue);
        saveSettings();
      }
    });


    launcherCombo.setDisable(!settings.isCustomLauncherEnabled());
    launcherCombo.valueProperty().addListener(new ChangeListener<String>() {
      @Override
      public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue) {
        settings.setCustomLauncher(newValue);
        saveSettings();
      }
    });
  }

  /**
   * Writes the options of this dialog without overwriting other recorder settings with this dialog's copy.
   */
  private void saveSettings() {
    RecordingMode recordingMode = settings.getRecordingMode();
    boolean nvencEnabled = settings.isNvencEnabled();
    boolean customLauncherEnabled = settings.isCustomLauncherEnabled();
    String customLauncher = settings.getCustomLauncher();
    boolean primaryParam = settings.isPrimaryParam();
    RecorderSettingsUpdater.update(s -> {
      s.setRecordingMode(recordingMode);
      s.setNvencEnabled(nvencEnabled);
      s.setCustomLauncherEnabled(customLauncherEnabled);
      s.setCustomLauncher(customLauncher);
      s.setPrimaryParam(primaryParam);
    });
  }

  @Override
  public void onDialogCancel() {
  }
}
