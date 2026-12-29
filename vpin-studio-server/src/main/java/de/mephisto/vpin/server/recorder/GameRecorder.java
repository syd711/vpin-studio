package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.recorder.RecorderSettings;
import de.mephisto.vpin.restclient.recorder.RecordingData;
import de.mephisto.vpin.restclient.recorder.RecordingScreenOptions;
import de.mephisto.vpin.restclient.recorder.RecordingWriteMode;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.io.FileUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;

public class GameRecorder {
  private final static Logger LOG = LoggerFactory.getLogger(GameRecorder.class);

  /**
   * Added to the longest recording time to cover ffmpeg's start-up and a possible encoder fallback.
   */
  private final static int TIMEOUT_MARGIN_SECONDS = 120;
  private final static int DELETE_RETRY_ATTEMPTS = 5;
  private final static long DELETE_RETRY_DELAY_MILLIS = 200;

  private final FrontendConnector frontend;
  private final Game game;
  private final RecorderSettings recorderSettings;
  private final RecordingData recordingData;
  private final List<FrontendPlayerDisplay> recordingScreens;

  private final List<Future<RecordingResult>> futures = new CopyOnWriteArrayList<>();
  private final List<ScreenRecorder> screenRecorders = new CopyOnWriteArrayList<>();

  private final List<RecordingResult> recordingResults = new ArrayList<>();
  // screens whose recording did not return a result, e.g. because of a timeout
  private final List<String> failedScreens = new ArrayList<>();
  // screens VPX shows no window for, e.g. because the table draws nothing on the topper
  private final List<String> skippedScreens = new ArrayList<>();
  private boolean emulatorExited = false;
  private int successfulRecordings = 0;

  private UnaryOperator<FrontendPlayerDisplay> captureDisplayResolver = UnaryOperator.identity();
  private BooleanSupplier emulatorRunning = () -> true;
  private boolean openGlBackend = false;

  private volatile boolean cancelled = false;

  public GameRecorder(FrontendConnector frontend, Game game, RecorderSettings recorderSettings, RecordingData recordingData, List<FrontendPlayerDisplay> recordingScreens) {
    this.frontend = frontend;
    this.game = game;
    this.recorderSettings = recorderSettings;
    this.recordingData = recordingData;
    this.recordingScreens = recordingScreens;
  }

  /**
   * @param captureDisplayResolver see {@link de.mephisto.vpin.server.frontend.VPinScreenService#getCaptureDisplay}
   */
  public void setCaptureDisplayResolver(@NonNull UnaryOperator<FrontendPlayerDisplay> captureDisplayResolver) {
    this.captureDisplayResolver = captureDisplayResolver;
  }

  /**
   * @param emulatorRunning checked at the end of each recording: without the emulator, the desktop has been recorded
   */
  public void setEmulatorRunning(@NonNull BooleanSupplier emulatorRunning) {
    this.emulatorRunning = emulatorRunning;
  }

  /**
   * @param openGlBackend true if the BGFX build of VPX is set to OpenGL, which can't be seen from the name of the process
   */
  public void setOpenGlBackend(boolean openGlBackend) {
    this.openGlBackend = openGlBackend;
  }

  /**
   * Records all screens in parallel and blocks until all of them are finished.
   */
  public void startRecording() {
    LOG.info("Launching recording of \"{}\"", game.getGameDisplayName());

    // the emulator is running at this point, so the capture method can be derived from the running processes
    boolean openGl = openGlBackend || isOpenGlRecording(recorderSettings);
    boolean nvenc = !openGl && recorderSettings.isNvencEnabled() && DxgiAdapterUtil.isNvidiaGpuPresent();

    List<Callable<RecordingResult>> callables = new ArrayList<>();
    int totalTime = 0;
    for (VPinScreen screen : recordingData.getScreens()) {
      try {
        RecordingScreenOptions option = validateScreen(screen);
        if (option == null) {
          continue;
        }

        Optional<FrontendPlayerDisplay> display = recordingScreens.stream().filter(s -> screen.equals(s.getScreen())).findFirst();
        if (display.isEmpty()) {
          LOG.warn("Skipped recording for {}, no display is configured for this screen.", screen);
          skippedScreens.add(screen.name());
          continue;
        }

        option.setOpenGlCommand(openGl);
        option.setNvencCommand(nvenc);
        totalTime = Math.max(totalTime, option.getRecordingDuration() + option.getInitialDelay());

        File recordingTempFile = createTemporaryRecordingFile(game, screen);
        ScreenRecorder screenRecorder = new ScreenRecorder(display.get(), recordingTempFile, captureDisplayResolver);
        screenRecorders.add(screenRecorder);

        callables.add(() -> {
          LOG.info("Starting [glmode={}, nvenc={}] recording for \"{}\", {}: {}", option.isOpenGlCommand(), option.isNvencCommand(), game.getGameDisplayName(), screen.name(), recordingTempFile.getAbsolutePath());
          RecordingResult result = screenRecorder.record(option);
          result.setEmulatorExited(!cancelled && !emulatorRunning.getAsBoolean());
          result.setGame(game);
          result.setScreen(screen);
          result.setRecordingScreenOptions(option);
          result.setRecordingTempFile(recordingTempFile);
          return result;
        });
      }
      catch (Exception e) {
        LOG.error("Recording of {} failed: {}", screen.name(), e.getMessage(), e);
        failedScreens.add(screen.name());
      }
    }

    if (callables.isEmpty()) {
      LOG.info("Skipped recording of {}, no screens to record.", game.getGameDisplayName());
      return;
    }
    if (cancelled) {
      return;
    }

    ExecutorService executorService = Executors.newFixedThreadPool(callables.size(), r -> {
      Thread t = new Thread(r, "Screen Recorder \"" + game.getGameDisplayName() + "\"");
      t.setDaemon(true);
      return t;
    });
    try {
      for (Callable<RecordingResult> callable : callables) {
        futures.add(executorService.submit(callable));
      }

      // the timeout covers a possible encoder fallback, which runs the recording a second time
      long timeoutSeconds = 2L * totalTime + TIMEOUT_MARGIN_SECONDS;
      long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(timeoutSeconds);
      for (int i = 0; i < futures.size(); i++) {
        Future<RecordingResult> future = futures.get(i);
        ScreenRecorder screenRecorder = screenRecorders.get(i);
        try {
          long remaining = Math.max(1000, deadline - System.currentTimeMillis());
          RecordingResult recordingResult = future.get(remaining, TimeUnit.MILLISECONDS);
          recordingResults.add(recordingResult);
          LOG.info("Recording finished: {}", recordingResult);
          // ffmpeg writes its whole progress output to stderr, it is only of interest if the recording failed
          boolean failed = !recordingResult.isSkipped() && (recordingResult.getExitCode() != 0 || recordingResult.getRecordingTempFile() == null || recordingResult.getRecordingTempFile().length() == 0);
          if (failed) {
            LOG.warn("Recording error log: {}", recordingResult.getErrorLog());
          }
          else {
            LOG.debug("Recording error log: {}", recordingResult.getErrorLog());
          }
        }
        catch (TimeoutException e) {
          LOG.error("{} did not finish within {} seconds, stopping it.", screenRecorder, timeoutSeconds);
          screenRecorder.cancel();
          future.cancel(true);
          failedScreens.add(screenRecorder.getScreen().name());
        }
        catch (CancellationException e) {
          LOG.info("{} has been cancelled.", screenRecorder);
        }
        catch (ExecutionException e) {
          LOG.error("{} failed: {}", screenRecorder, e.getCause() != null ? e.getCause().getMessage() : e.getMessage(), e.getCause());
          failedScreens.add(screenRecorder.getScreen().name());
        }
        catch (InterruptedException e) {
          LOG.info("Waiting for the recordings of \"{}\" has been interrupted.", game.getGameDisplayName());
          Thread.currentThread().interrupt();
          cancel(null);
          break;
        }
      }
    }
    finally {
      executorService.shutdownNow();
    }
  }

  /**
   * OpenGL renderers are captured with desktop duplication (ddagrab), as gdigrab only produces black frames for them.
   */
  static boolean isOpenGlRecording(@NonNull RecorderSettings recorderSettings) {
    if (SystemService.isFPRunning() || SystemService.isVPXGLRunning()) {
      return true;
    }
    return recorderSettings.isCustomLauncherEnabled() && SystemService.isGlExecutableName(recorderSettings.getCustomLauncher());
  }

  @Nullable
  protected RecordingScreenOptions validateScreen(VPinScreen screen) {
    RecordingScreenOptions option = recorderSettings.getRecordingScreenOption(screen);
    if (!option.isEnabled()) {
      LOG.info("Skipped recording for {}, screen is not enabled.", screen);
      return null;
    }

    if (!isRecordingRequired(screen, option.getRecordMode())) {
      LOG.info("Skipped recording for {}, asset not missing.", screen);
      return null;
    }
    return option;
  }

  /**
   * @return true while ffmpeg is capturing any of the screens
   */
  public boolean isCapturing() {
    return screenRecorders.stream().anyMatch(ScreenRecorder::isCapturing);
  }

  public void cancel(@Nullable JobDescriptor jobDescriptor) {
    cancelled = true;
    try {
      for (Future<RecordingResult> future : futures) {
        future.cancel(true);
      }

      for (ScreenRecorder screenRecorder : screenRecorders) {
        // kills ffmpeg and deletes the partially generated temporary file
        screenRecorder.cancel();
      }

      LOG.info("Finished game recorder cancellation.");
    }
    catch (Exception e) {
      if (jobDescriptor != null) {
        jobDescriptor.setError(e.getMessage());
      }
      LOG.error("Cancellation failed: {}", e.getMessage(), e);
    }
  }

  private boolean isRecordingRequired(VPinScreen screen, RecordingWriteMode recordingWriteMode) {
    if (RecordingWriteMode.ifMissing.equals(recordingWriteMode)) {
      // same lookup as the recorder jobs use, see RecorderService#isMediaMissing
      return frontend.getMediaAccessStrategy().isMediaMissing(game, screen, game.getMediaSearch());
    }
    return true;
  }

  /**
   * Let's not create temporary files inside the screen assets folder.
   */
  @NonNull
  private File createTemporaryRecordingFile(Game game, VPinScreen screen) throws IOException {
    String name = game.getGameDisplayName() + "-" + screen.name();
    name = de.mephisto.vpin.restclient.util.FileUtils.replaceWindowsChars(name);
    File tempFile = File.createTempFile(name, ".mp4");
    tempFile.deleteOnExit();
    return tempFile;
  }

  /**
   * Moves the recordings into the media folders.
   *
   * @return the names of the screens whose recording failed
   */
  public List<String> finalizeRecordings() {
    List<String> failed = new ArrayList<>(failedScreens);
    for (RecordingResult recordingResult : recordingResults) {
      if (cancelled) {
        deleteTemporaryFile(recordingResult.getRecordingTempFile());
        continue;
      }
      if (!finalizeGameRecorder(recordingResult)) {
        failed.add(recordingResult.getScreen().name());
      }
    }
    return failed;
  }

  /**
   * Visible for testing.
   */
  void addRecordingResult(@NonNull RecordingResult result) {
    recordingResults.add(result);
  }

  /**
   * @return the number of videos that have been added to the media folders by {@link #finalizeRecordings()}
   */
  public int getSuccessfulRecordings() {
    return successfulRecordings;
  }

  /**
   * @return the names of the screens that were not recorded, because VPX shows no window for them
   */
  public List<String> getSkippedScreens() {
    return skippedScreens;
  }

  /**
   * @return true if the emulator was closed or crashed during the recording
   */
  public boolean isEmulatorExited() {
    return emulatorExited;
  }

  private boolean finalizeGameRecorder(@NonNull RecordingResult result) {
    VPinScreen screen = result.getScreen();
    File recordingTempFile = result.getRecordingTempFile();
    if (!recordingTempFile.exists()) {
      // the recording was skipped or cancelled
      LOG.info("GameRecorder finalization cancelled for screen {}, recording temp file does not exist.", screen.name());
      return true;
    }

    if (result.isEmulatorExited()) {
      LOG.error("GameRecorder finalization cancelled for screen {}, the emulator was closed during the recording, keeping existing media untouched.", screen.name());
      emulatorExited = true;
      deleteTemporaryFile(recordingTempFile);
      return false;
    }

    if (result.isSkipped()) {
      skippedScreens.add(screen.name());
      deleteTemporaryFile(recordingTempFile);
      return true;
    }

    if (recordingTempFile.length() == 0 || result.getExitCode() != 0) {
      // a non-zero exit code means ffmpeg crashed or was killed, the mp4 is incomplete and may not be playable
      LOG.error("GameRecorder finalization cancelled for screen {}, ffmpeg exited with code {} and produced {}, keeping existing media untouched. Error log: {}",
          screen.name(), result.getExitCode(), FileUtils.byteCountToDisplaySize(recordingTempFile.length()), result.getErrorLog());
      deleteTemporaryFile(recordingTempFile);
      return false;
    }

    RecordingWriteMode recordingWriteMode = result.getRecordingScreenOptions().getRecordMode();
    LOG.info("Finalizing temporary recording file {} ({}) for screen {}", recordingTempFile.getAbsolutePath(), FileUtils.byteCountToDisplaySize(recordingTempFile.length()), screen.name());

    boolean success = true;
    try {
      MediaAccessStrategy mediaAccessStrategy = frontend.getMediaAccessStrategy();
      switch (recordingWriteMode) {
        case overwrite: {
          if (mediaAccessStrategy.isMediaFolderShared(game)) {
            File target = replaceMedia(mediaAccessStrategy, screen, recordingTempFile);
            LOG.info("Added recorded file {} to screen {}, used overwrite mode.", target.getAbsolutePath(), screen.name());
            break;
          }
          // when several folder possible for a VpinScreen like in pinballX, get the ones for mp4
          File mediaFolder = mediaAccessStrategy.getGameMediaFolder(game, screen, "mp4", true);
          // passing null here is ok, we are not interested in foreign assets here.
          // The list only contains the game's own media, including the numbered variants like "<game>01.mp4".
          List<File> screenMediaFiles = mediaAccessStrategy.getScreenMediaFiles(game, screen, null);
          // delete existing files in the generated folder only whatever their format (and there maybe several, not only mp4)
          // why only in the generated folder is because pinballX has separated folders for images that need to stay
          for (File screenMediaFile : screenMediaFiles) {
            if (mediaFolder.equals(screenMediaFile.getParentFile()) && !deleteWithRetry(screenMediaFile)) {
              LOG.error("Failed to delete {}, can't overwrite file with media recording for {}", screenMediaFile.getAbsolutePath(), screen.name());
            }
          }
          File target = moveRecordingToTarget(screen, recordingTempFile, mediaAccessStrategy.createMedia(game, screen, "mp4", false));
          LOG.info("Added recorded file {} to screen {}, used overwrite mode.", target.getAbsolutePath(), screen.name());
          break;
        }
        case ifMissing:
        case append: {
          // keep all other files and formats, the recording is added as a new (numbered) file
          File target = moveRecordingToTarget(screen, recordingTempFile, mediaAccessStrategy.createMedia(game, screen, "mp4", true));
          LOG.info("Added recorded file {} to screen {}, used {} mode.", target.getAbsolutePath(), screen.name(), recordingWriteMode.name());
          break;
        }
      }
    }
    catch (Exception e) {
      LOG.error("Error finalizing recording with mode {}: {}", recordingWriteMode.name(), e.getMessage(), e);
      success = false;
    }
    if (success) {
      successfulRecordings++;
    }

    deleteTemporaryFile(recordingTempFile);
    return success;
  }

  /**
   * Only deletes the media the frontend would show instead of the recording, the folder can have media of other tables.
   */
  private File replaceMedia(@NonNull MediaAccessStrategy mediaAccessStrategy, @NonNull VPinScreen screen, @NonNull File recordingTempFile) throws IOException {
    File current = mediaAccessStrategy.getDefaultMediaFile(game, screen, mediaAccessStrategy.getScreenMediaFiles(game, screen, null));
    File target = moveRecordingToTarget(screen, recordingTempFile, mediaAccessStrategy.createReplacement(game, screen, "mp4"));
    for (File obsolete : mediaAccessStrategy.getObsoleteMedia(game, screen, current, target)) {
      if (!deleteWithRetry(obsolete)) {
        LOG.error("Failed to delete {}, it may be shown instead of the recording for {}", obsolete.getAbsolutePath(), screen.name());
      }
    }
    return target;
  }

  /**
   * Moves the recording to the target. When the target exists and can't be deleted (e.g. locked by the frontend),
   * the recording is added as a new numbered file instead.
   *
   * @return the file the recording has been written to
   */
  private File moveRecordingToTarget(VPinScreen screen, File recordingTempFile, File target) throws IOException {
    if (target.exists() && !deleteWithRetry(target)) {
      target = frontend.getMediaAccessStrategy().createMedia(game, screen, "mp4", true);
      LOG.info("Appending instead of overwriting the existing media file of screen {} (original file was locked).", screen.name());
    }
    try {
      // a move is a rename when the temp folder is on the same drive, otherwise a copy + delete
      Files.move(recordingTempFile.toPath(), target.toPath());
    }
    catch (IOException e) {
      LOG.error("Moving temporary video file to {} failed, trying to append asset. ({})", target.getAbsolutePath(), e.getMessage());
      target = frontend.getMediaAccessStrategy().createMedia(game, screen, "mp4", true);
      FileUtils.copyFile(recordingTempFile, target);
    }
    LOG.info("Moved recording {} to {} ({}).", recordingTempFile.getAbsolutePath(), target.getAbsolutePath(), FileUtils.byteCountToDisplaySize(target.length()));
    return target;
  }

  private void deleteTemporaryFile(@Nullable File recordingTempFile) {
    if (recordingTempFile == null || !recordingTempFile.exists()) {
      return;
    }
    if (deleteWithRetry(recordingTempFile)) {
      LOG.info("Deleted temporary recording file {}", recordingTempFile.getAbsolutePath());
    }
    else {
      LOG.warn("Failed to delete temporary recording file {}", recordingTempFile.getAbsolutePath());
    }
  }

  /**
   * The frontend processes holding the previous media file open are killed just before this runs;
   * Windows can take a moment to actually release the file handle, so a single delete() attempt
   * right after the kill can fail intermittently. Retry with a short backoff before giving up.
   */
  private boolean deleteWithRetry(File file) {
    for (int attempt = 1; attempt <= DELETE_RETRY_ATTEMPTS; attempt++) {
      if (file.delete()) {
        return true;
      }
      if (attempt < DELETE_RETRY_ATTEMPTS) {
        try {
          Thread.sleep(DELETE_RETRY_DELAY_MILLIS);
        }
        catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          return false;
        }
      }
    }
    return false;
  }
}
