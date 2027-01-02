package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.commons.utils.NirCmd;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.Job;
import de.mephisto.vpin.restclient.recorder.*;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Records the games by launching them through the frontend. Also the base for the other recorder jobs:
 * {@link #execute(JobDescriptor)} runs the loop over all games, the subclasses provide the launch and cleanup steps.
 */
public class FrontendRecorderJob implements Job {
  private final static Logger LOG = LoggerFactory.getLogger(FrontendRecorderJob.class);
  public static final int EMULATOR_WAITING_TIMEOUT_SECONDS = 60;
  private static final int MAX_REPORTED_SCREENS = 10;

  final RecorderService recorderService;
  final RecorderSettings recorderSettings;
  final RecordingDataSummary recordingDataSummary;
  final List<FrontendPlayerDisplay> recordingScreens;

  // currently recording game
  volatile GameRecorder gameRecorder;

  // "<game>: <screen>" entries of recordings that produced no video
  final List<String> failedRecordings = new ArrayList<>();
  // "<game>" entries of games that could not be launched
  final List<String> failedLaunches = new ArrayList<>();

  // "<game>: <screen>" entries of screens VPX shows no window for
  final List<String> skippedScreens = new ArrayList<>();
  // true if an emulator was closed or crashed during its recording
  boolean emulatorExited = false;

  // Resolved eagerly in the constructor, which always runs on the HTTP request thread.
  // execute() runs later on the async job-worker thread, where RequestContextHolder is empty.
  final Locale locale;

  public FrontendRecorderJob(RecorderService recorderService, RecorderSettings settings,
                             RecordingDataSummary recordingDataSummary, List<FrontendPlayerDisplay> recordingScreens) {
    this.recorderService = recorderService;
    this.recorderSettings = settings;
    this.recordingDataSummary = recordingDataSummary;
    this.recordingScreens = recordingScreens;
    this.locale = resolveLocale();
  }

  @Override
  public void execute(JobDescriptor jobDescriptor) {
    FrontendConnector frontend = recorderService.getFrontendConnector();

    LOG.info("***************************** Game Recording Log ******************************************************");
    recorderService.recordingStartHook();
    recorderService.setFrontedEventsEnabled(false);
    try {
      for (RecordingData data : recordingDataSummary.getRecordingData()) {
        if (isStopped(jobDescriptor)) {
          break;
        }
        gameRecorder = null;

        Game game = recorderService.getGame(data);
        if (game == null) {
          LOG.warn("Skipped recording of game id {}, the game does not exist anymore.", data.getGameId());
          failedLaunches.add("#" + data.getGameId());
          finishGame(jobDescriptor);
          continue;
        }

        if (!isRecordingRequired(game)) {
          LOG.info("Required assets have been found for \"{}\" or the overwrite option was not enabled, skipping recording.", game.getGameDisplayName());
          finishGame(jobDescriptor);
          continue;
        }

        try {
          LOG.info("************************ \"{}\" ************************", game.getGameDisplayName());
          jobDescriptor.setGameId(game.getId());
          updateSingleProgress(jobDescriptor, recordingDataSummary, 10);
          recordGame(jobDescriptor, frontend, game, data);
          LOG.info("Recording for \"{}\" finished.", game.getGameDisplayName());
        }
        catch (Exception e) {
          LOG.error("Game recording failed: {}", e.getMessage(), e);
          failedLaunches.add(game.getGameDisplayName());
        }
        finally {
          try {
            cleanupGame(frontend, game);
          }
          catch (Exception e) {
            LOG.error("Recording cleanup failed for \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
          }
          if (gameRecorder != null) {
            finalizeRecordings(jobDescriptor, game);
          }
          recorderService.notifyGameAssetsChanged(game.getId(), AssetType.FRONTEND_MEDIA, null);
          finishGame(jobDescriptor);
        }
      }
      LOG.info("Recordings for {} games finished.", recordingDataSummary.size());
    }
    finally {
      // also runs when the job ended early, otherwise the frontend events would stay disabled until the server is restarted
      reportFailedRecordings(jobDescriptor);
      jobDescriptor.setGameId(-1);
      NirCmd.setTaskBarVisible(true);
      recorderService.setFrontedEventsEnabled(true);
      recorderService.recodingEndHook();
      jobDescriptor.setProgress(1);
      LOG.info("***************************** /Game Recording Log *****************************************************");
    }
  }

  /**
   * Launches the game and records it.
   */
  protected void recordGame(@NonNull JobDescriptor jobDescriptor, @NonNull FrontendConnector frontend, @NonNull Game game, @NonNull RecordingData data) throws Exception {
    NirCmd.setTaskBarVisible(false);

    jobDescriptor.setStatus(ServerMessages.get("recorder.status.launching_frontend", locale));
    if (!frontend.startFrontendRecording()) {
      jobDescriptor.setError(ServerMessages.get("recorder.error.frontend_launch", locale));
      jobDescriptor.setErrorHint(ServerMessages.get("recorder.error.launch_hint", locale));
      LOG.error("Recording cancelled, the frontend could not be launched.");
      return;
    }
    if (isStopped(jobDescriptor)) {
      return;
    }
    updateSingleProgress(jobDescriptor, recordingDataSummary, 25);

    try {
      VpxStartupLog startupLog = recorderService.createStartupLog(game);
      jobDescriptor.setStatus(ServerMessages.get("recorder.status.launching", locale, game.getGameDisplayName()));
      if (!frontend.startGameRecording(game)) {
        jobDescriptor.setError(ServerMessages.get("recorder.error.game_launch", locale));
        jobDescriptor.setErrorHint(ServerMessages.get("recorder.error.launch_hint", locale));
        LOG.error("Recording cancelled, the game could not be launched.");
        return;
      }
      if (isStopped(jobDescriptor)) {
        return;
      }
      updateSingleProgress(jobDescriptor, recordingDataSummary, 35);

      if (!waitForEmulator(jobDescriptor, game, startupLog)) {
        return;
      }

      record(jobDescriptor, frontend, game, data);
    }
    finally {
      frontend.endGameRecording(game);
    }
  }

  /**
   * Called after each game, whether the recording succeeded or not.
   */
  protected void cleanupGame(@NonNull FrontendConnector frontend, @NonNull Game game) {
    frontend.endFrontendRecording();
  }

  /**
   * Waits for the emulator process and until the table is loaded.
   *
   * @param startupLog created before the game has been launched, see {@link RecorderService#createStartupLog}
   * @return false if the job has been cancelled or the emulator did not start, then the game is reported as failed
   */
  boolean waitForEmulator(@NonNull JobDescriptor jobDescriptor, @NonNull Game game, @Nullable VpxStartupLog startupLog) throws InterruptedException {
    int secondToWait = EMULATOR_WAITING_TIMEOUT_SECONDS;
    while (!SystemService.isPinballEmulatorRunning() && secondToWait > 0) {
      if (isStopped(jobDescriptor)) {
        return false;
      }
      LOG.info("Waiting for emulator game to launch...");
      Thread.sleep(1000);
      secondToWait--;
    }

    if (isStopped(jobDescriptor)) {
      return false;
    }
    if (!SystemService.isPinballEmulatorRunning()) {
      // continue with the next game instead of recording whatever is visible now
      LOG.error("Skipped recording of \"{}\", the emulator did not start within {} seconds.", game.getGameDisplayName(), EMULATOR_WAITING_TIMEOUT_SECONDS);
      jobDescriptor.setStatus(ServerMessages.get("recorder.status.timeout", locale));
      failedLaunches.add(game.getGameDisplayName());
      return false;
    }
    if (!recorderService.waitForTableLoaded(game, startupLog, () -> isStopped(jobDescriptor))) {
      if (!isStopped(jobDescriptor)) {
        LOG.error("Skipped recording of \"{}\", the emulator was closed while the table was loading.", game.getGameDisplayName());
        failedLaunches.add(game.getGameDisplayName());
      }
      return false;
    }
    return true;
  }

  /**
   * Records all screens of the running game.
   */
  protected void record(@NonNull JobDescriptor jobDescriptor, @NonNull FrontendConnector frontend, @NonNull Game game, @NonNull RecordingData data) {
    jobDescriptor.setStatus(ServerMessages.get("recorder.status.recording", locale, game.getGameDisplayName()));
    GameRecorder recorder = new GameRecorder(frontend, game, recorderSettings, data, getRecordingScreensForGame(game));
    recorder.setCaptureDisplayResolver(display -> recorderService.getCaptureDisplay(game, display));
    recorder.setEmulatorRunning(SystemService::isPinballEmulatorRunning);
    recorder.setOpenGlBackend(recorderService.isOpenGlBackend(game));
    gameRecorder = recorder;
    // the job may have been cancelled while the recorder was created
    if (jobDescriptor.isCancelled()) {
      gameRecorder.cancel(jobDescriptor);
      return;
    }
    gameRecorder.startRecording();
    updateSingleProgress(jobDescriptor, recordingDataSummary, 90);
  }

  protected boolean isStopped(JobDescriptor jobDescriptor) {
    return jobDescriptor.isFinished() || jobDescriptor.isCancelled();
  }

  /**
   * Counts the game as processed. The progress stays below 1 until the job is completely finished,
   * so that the client fetches the final state including the error report.
   */
  protected void finishGame(JobDescriptor jobDescriptor) {
    jobDescriptor.setTasksExecuted(jobDescriptor.getTasksExecuted() + 1);
    if (!isStopped(jobDescriptor)) {
      double progress = (double) jobDescriptor.getTasksExecuted() / recordingDataSummary.size();
      jobDescriptor.setProgress(Math.min(0.99, progress));
    }
  }

  /**
   * Manual update progress when there is only one game recorded.
   */
  protected void updateSingleProgress(JobDescriptor jobDescriptor, RecordingDataSummary recordingDataSummary, double progress) {
    if (recordingDataSummary.size() == 1 && !isStopped(jobDescriptor)) {
      jobDescriptor.setProgress(progress / 100d);
    }
  }

  void finalizeRecordings(JobDescriptor jobDescriptor, Game game) {
    GameRecorder recorder = gameRecorder;
    for (String screen : recorder.finalizeRecordings()) {
      failedRecordings.add(game.getGameDisplayName() + ": " + screen);
    }
    for (String screen : recorder.getSkippedScreens()) {
      skippedScreens.add(game.getGameDisplayName() + ": " + screen);
    }
    emulatorExited |= recorder.isEmulatorExited();
    synchronized (jobDescriptor) {
      int count = jobDescriptor.getUserData() instanceof Integer i ? i : 0;
      jobDescriptor.setUserData(count + recorder.getSuccessfulRecordings());
    }
  }

  /**
   * Set once all games are processed, as an error finishes the job descriptor and would stop the recording loop.
   * An error that is already set (e.g. the frontend could not be launched) is kept.
   */
  void reportFailedRecordings(JobDescriptor jobDescriptor) {
    if (jobDescriptor.getError() != null || jobDescriptor.isCancelled()) {
      return;
    }
    List<String> failed = new ArrayList<>(failedRecordings);
    for (String failedLaunch : failedLaunches) {
      failed.add(ServerMessages.get("recorder.error.not_launched", locale, failedLaunch));
    }
    if (!failed.isEmpty()) {
      jobDescriptor.setError(ServerMessages.get("recorder.error.failed_for", locale, String.join(", ", failed)));
      String hint = !failedLaunches.isEmpty() ? "recorder.error.launch_hint" : emulatorExited ? "recorder.error.exited_hint" : "recorder.error.ffmpeg_hint";
      jobDescriptor.setErrorHint(ServerMessages.get(hint, locale));
    }
    else if (!skippedScreens.isEmpty()) {
      // no error: many tables have no topper, for example
      String screens = String.join(", ", skippedScreens.subList(0, Math.min(MAX_REPORTED_SCREENS, skippedScreens.size())));
      jobDescriptor.setErrorHint(ServerMessages.get("recorder.hint.skipped_screens", locale, skippedScreens.size() > MAX_REPORTED_SCREENS ? screens + ", …" : screens));
    }
  }

  @Override
  public void cancel(JobDescriptor jobDescriptor) {
    LOG.info("Cancelling recorder job, {} of {} processed.", jobDescriptor.getTasksExecuted(), this.recordingDataSummary.size());
    GameRecorder recorder = gameRecorder;
    if (recorder != null) {
      recorder.cancel(jobDescriptor);
    }
    FrontendConnector frontend = recorderService.getFrontendConnector();
    frontend.killFrontend();
    jobDescriptor.setProgress(1);
  }

  /**
   * @return true while ffmpeg is capturing, false while a table is launched or the initial delay is running
   */
  public boolean isCapturing() {
    GameRecorder recorder = gameRecorder;
    return recorder != null && recorder.isCapturing();
  }

  @Override
  public boolean isCancelable() {
    return true;
  }

  protected boolean isRecordingRequired(Game game) {
    RecordingData recordingData = recordingDataSummary.get(game.getId());
    if (recordingData != null) {
      for (VPinScreen screen : recordingData.getScreens()) {
        if (isScreenRecordingRequired(game, screen)) {
          return true;
        }
      }
    }
    return false;
  }

  protected boolean isScreenRecordingRequired(Game game, VPinScreen screen) {
    RecordingScreenOptions recordingScreenOption = recorderSettings.getRecordingScreenOption(screen);
    if (!recordingScreenOption.isEnabled()) {
      return false;
    }
    if (RecordingWriteMode.ifMissing.equals(recordingScreenOption.getRecordMode())) {
      return recorderService.isMediaMissing(game, screen);
    }
    // overwrite and append
    return true;
  }

  /**
   * The recording screens of the given game: in Standalone mode, they depend on the emulator and the ini of the table.
   *
   * @param game the game to customize the recording screens for
   * @return the adapted screens
   */
  protected List<FrontendPlayerDisplay> getRecordingScreensForGame(Game game) {
    return recorderService.getRecordingScreens(game, recordingScreens);
  }

  private Locale resolveLocale() {
    try {
      ServletRequestAttributes attrs =
          (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attrs != null) {
        String lang = attrs.getRequest().getHeader("Accept-Language");
        return ServerMessages.parseLocale(lang);
      }
    }
    catch (Exception ignored) {}
    return Locale.ENGLISH;
  }

}
