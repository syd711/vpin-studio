package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.commons.fx.notifications.Notification;
import de.mephisto.vpin.commons.fx.notifications.NotificationFactory;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.notifications.NotificationSettings;
import de.mephisto.vpin.restclient.recorder.*;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.util.ServerMessages;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Records the game that is currently played, triggered by the recording button.
 * The game keeps running: unlike the other recorder jobs, nothing is launched or killed.
 */
public class InGameRecorderJob extends FrontendRecorderJob {
  private final static Logger LOG = LoggerFactory.getLogger(InGameRecorderJob.class);

  /** how long the recording waits for a start notification that is queued behind other notifications */
  private final static long START_NOTIFICATION_TIMEOUT_MS = 30_000;

  private final NotificationSettings notificationSettings;

  public InGameRecorderJob(RecorderService recorderService, NotificationSettings notificationSettings,
                           RecorderSettings settings, RecordingDataSummary recordingDataSummary, List<FrontendPlayerDisplay> recordingScreens) {
    super(recorderService, settings, recordingDataSummary, recordingScreens);
    this.notificationSettings = notificationSettings;
  }

  @Override
  public void execute(JobDescriptor jobDescriptor) {
    FrontendConnector frontend = recorderService.getFrontendConnector();

    LOG.info("***************************** In-Game Recording Log ******************************************************");
    try {
      for (RecordingData data : recordingDataSummary.getRecordingData()) {
        Game game = recorderService.getGame(data);
        if (game == null) {
          LOG.warn("Skipped in-game recording, game id {} does not exist.", data.getGameId());
          continue;
        }
        LOG.info("************************ \"{}\" ************************", game.getGameDisplayName());

        // with the write mode "If Missing", screens that already have media are not recorded
        data.getScreens().removeIf(screen -> !isScreenRecordingRequired(game, screen));
        if (data.getScreens().isEmpty()) {
          LOG.info("Skipped in-game recording of \"{}\", media exists for all screens with the write mode \"If Missing\".", game.getGameDisplayName());
          if (notificationSettings.isRecordingStartNotification() || notificationSettings.isRecordingEndNotification()) {
            showNotification(ServerMessages.get("notification.recording.skipped", localLocale()), ServerMessages.get("notification.recording.skipped_message", localLocale()));
          }
          continue;
        }

        try {
          if (showStartNotification(jobDescriptor, data)) {
            return;
          }

          updateSingleProgress(jobDescriptor, recordingDataSummary, 10);
          if (isStopped(jobDescriptor)) {
            break;
          }

          jobDescriptor.setGameId(game.getId());
          record(jobDescriptor, frontend, game, data);
          LOG.info("Recording for \"{}\" finished.", game.getGameDisplayName());
          jobDescriptor.setTasksExecuted(jobDescriptor.getTasksExecuted() + 1);
        }
        catch (Exception e) {
          LOG.error("Game recording failed: {}", e.getMessage(), e);
        }
        finally {
          if (gameRecorder != null) {
            finalizeRecordings(jobDescriptor, game);
          }
          recorderService.notifyGameAssetsChanged(game.getId(), AssetType.FRONTEND_MEDIA, null);
        }

        if (!jobDescriptor.isCancelled() && notificationSettings.isRecordingEndNotification()) {
          showNotification(ServerMessages.get("notification.recording.end", localLocale()), ServerMessages.get("notification.recording.end_message", localLocale()));
        }
      }
    }
    finally {
      reportFailedRecordings(jobDescriptor);
      jobDescriptor.setGameId(-1);
      jobDescriptor.setProgress(1);
      LOG.info("***************************** /In-Game Recording Log *****************************************************");
    }
  }

  private Locale localLocale() {
    return ServerMessages.resolveLocalLocale();
  }

  private void showNotification(String title, String text) {
    Locale locale = localLocale();
    Notification notification = NotificationFactory.createNotification(null, ServerMessages.get("notification.recording.title", locale), title, text);
    recorderService.showNotificationNow(notification);
  }

  /**
   * Shows the start notification and waits until it is gone, so that it is not part of the recording.
   *
   * @return true if the job has been cancelled while waiting
   */
  private boolean showStartNotification(JobDescriptor jobDescriptor, RecordingData data) throws InterruptedException {
    if (!notificationSettings.isRecordingStartNotification()) {
      return false;
    }

    int countdown = notificationSettings.getDurationSec();

    // the screen recorders wait for their initial delay after the countdown, the first one starts after the shortest delay
    int shortestDelay = -1;
    for (VPinScreen screen : data.getScreens()) {
      int delay = Math.max(0, recorderSettings.getRecordingScreenOption(screen).getInitialDelay());
      if (shortestDelay < 0 || delay < shortestDelay) {
        shortestDelay = delay;
      }
    }
    int startsIn = countdown + Math.max(0, shortestDelay);

    Locale startLocale = localLocale();
    Notification notification = NotificationFactory.createNotification(null, ServerMessages.get("notification.recording.title", startLocale), ServerMessages.get("notification.recording.start", startLocale), ServerMessages.get("notification.recording.start_message", startLocale, startsIn));
    // the slide-in and slide-out take 300 ms each, together with the display time this matches the countdown
    notification.setDurationSec(Math.max(1, countdown - 1));
    CountDownLatch hidden = new CountDownLatch(1);
    notification.setOnHidden(hidden::countDown);

    long startedAt = System.currentTimeMillis();
    if (!recorderService.showNotificationNow(notification)) {
      // notifications are turned off
      return false;
    }

    // wait for the countdown and until the notification is gone: it may have been queued behind other notifications
    long countdownMs = countdown * 1000L;
    long deadline = startedAt + countdownMs + START_NOTIFICATION_TIMEOUT_MS;
    int lastLogged = -1;
    while (true) {
      if (isStopped(jobDescriptor)) {
        return true;
      }
      long elapsed = System.currentTimeMillis() - startedAt;
      if (elapsed >= countdownMs && hidden.getCount() == 0) {
        return false;
      }
      if (System.currentTimeMillis() > deadline) {
        LOG.warn("The recording start notification is still visible, starting the recording anyway.");
        return false;
      }
      int remaining = (int) Math.max(0, (countdownMs - elapsed + 999) / 1000);
      if (remaining > 0 && remaining != lastLogged) {
        LOG.info("Recording starting in {} seconds.", remaining);
        lastLogged = remaining;
      }
      hidden.await(200, TimeUnit.MILLISECONDS);
    }
  }

  @Override
  public void cancel(JobDescriptor jobDescriptor) {
    // the game is played by the user, so only the recording is stopped
    LOG.info("Cancelling in-game recording.");
    GameRecorder recorder = gameRecorder;
    if (recorder != null) {
      recorder.cancel(jobDescriptor);
    }
    jobDescriptor.setProgress(1);
  }
}
