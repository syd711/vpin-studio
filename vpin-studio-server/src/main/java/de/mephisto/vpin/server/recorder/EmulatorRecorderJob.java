package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.commons.utils.NirCmd;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.recorder.RecorderSettings;
import de.mephisto.vpin.restclient.recorder.RecordingData;
import de.mephisto.vpin.restclient.recorder.RecordingDataSummary;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Records the games by launching the emulators directly, without the frontend.
 */
public class EmulatorRecorderJob extends FrontendRecorderJob {
  private final static Logger LOG = LoggerFactory.getLogger(EmulatorRecorderJob.class);

  /**
   * How long to wait for the emulator of the previous game to be gone before launching the next one.
   */
  private static final int EMULATOR_EXIT_TIMEOUT_SECONDS = 10;

  public EmulatorRecorderJob(RecorderService recorderService,
                             RecorderSettings settings,
                             RecordingDataSummary recordingDataSummary,
                             List<FrontendPlayerDisplay> recordingScreens) {
    super(recorderService, settings, recordingDataSummary, recordingScreens);
  }

  @Override
  protected void recordGame(@NonNull JobDescriptor jobDescriptor, @NonNull FrontendConnector frontend, @NonNull Game game, @NonNull RecordingData data) throws Exception {
    frontend.killFrontend();
    // otherwise the window of the previous emulator could be taken for the newly launched one
    waitForEmulatorExit(jobDescriptor);
    //killing the frontend will also show the taskbar, so give nircmd a little time.
    Thread.sleep(500);
    NirCmd.setTaskBarVisible(false);

    jobDescriptor.setStatus(ServerMessages.get("recorder.status.launching_emulator", locale));
    if (isStopped(jobDescriptor)) {
      return;
    }
    updateSingleProgress(jobDescriptor, recordingDataSummary, 25);

    jobDescriptor.setStatus(ServerMessages.get("recorder.status.launching", locale, game.getGameDisplayName()));
    VpxStartupLog startupLog = recorderService.createStartupLog(game);
    recorderService.launchGame(game, recorderSettings);

    if (!waitForEmulator(jobDescriptor, game, startupLog)) {
      return;
    }
    updateSingleProgress(jobDescriptor, recordingDataSummary, 35);

    record(jobDescriptor, frontend, game, data);
  }

  @Override
  protected void cleanupGame(@NonNull FrontendConnector frontend, @NonNull Game game) {
    //this will kill the emulators too
    frontend.killFrontend();
  }

  private void waitForEmulatorExit(JobDescriptor jobDescriptor) throws InterruptedException {
    int secondsToWait = EMULATOR_EXIT_TIMEOUT_SECONDS;
    while (SystemService.isPinballEmulatorRunning() && secondsToWait > 0 && !isStopped(jobDescriptor)) {
      LOG.info("Waiting for the previous emulator to exit...");
      Thread.sleep(1000);
      secondsToWait--;
    }
  }
}
