package de.mephisto.vpin.server.inputs;

import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.fx.pausemenu.PauseMenu;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.server.jobs.JobQueue;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;

public class ShutdownThread extends Thread {
  private final static Logger LOG = LoggerFactory.getLogger(ShutdownThread.class);

  private final PreferencesService preferencesService;
  private final JobQueue queue;
  private int idleMinutes;
  private boolean running = true;

  public ShutdownThread(PreferencesService preferencesService, JobQueue queue) {
    this.preferencesService = preferencesService;
    this.queue = queue;
  }

  public void run() {
    Thread.currentThread().setName("System Shutdown Listener");
    LOG.info("Started {} ({} minutes timeout)", Thread.currentThread().getName(), preferencesService.getPreferenceValue(PreferenceNames.IDLE_TIMEOUT));
    while (running) {
      try {
        Thread.sleep(60 * 1000);

        // no ServerFX instance when running headless or when JavaFX failed to start.
        // The overlay does not count: it is also shown on startup without anyone at the cabinet,
        // key presses reset the timer anyway (notifyKeyEvent).
        boolean uiRunning = ServerFX.getInstance() != null && PauseMenu.getInstance().isVisible();
        if (uiRunning) {
          LOG.info("Shutdown reset, because UI is visible.");
          idleMinutes = 0;
          continue;
        }

        idleMinutes += 1;

        Object preferenceValue = preferencesService.getPreferenceValue(PreferenceNames.IDLE_TIMEOUT);
        if (preferenceValue != null) {
          int idlePreference = Integer.parseInt(String.valueOf(preferenceValue));
          if (idlePreference > 0) {
            LOG.info("Current timeout minutes: {} of {}", idleMinutes, preferenceValue);
          }

          if (idlePreference > 0 && idlePreference <= idleMinutes) {
            if (!queue.isEmpty()) {
              LOG.info("Cancelled shutdown, because job queue is still executing {} jobs.", queue.size());
            }
            else {
              LOG.info("Executing shutdown after being idle for {} minutes", idleMinutes);
              shutdownSystem();
            }
          }
        }
      }
      catch (InterruptedException e) {
        LOG.error("Error in shutdown thread: {}", e.getMessage());
      }
    }
  }

  public void notifyKeyEvent() {
    this.idleMinutes = 0;
  }

  public void shutdown() {
    try {
      running = false;
      this.interrupt();
    }
    catch (Exception e) {
      LOG.warn("Unsafe shutdown listener shutdown: {}", e.getMessage());
    }
  }

  public static void shutdownSystem() {
    if (!OSUtil.isWindows()) {
      LOG.warn("System shutdown is only supported on Windows, skipped.");
      return;
    }
    try {
      SystemCommandExecutor executor = new SystemCommandExecutor(Arrays.asList("shutdown", "-s"));
      executor.executeCommand();
    }
    catch (Exception e) {
      LOG.error("Error executing shutdown: {}", e.getMessage(), e);
    }
  }

  public void reset() {
    idleMinutes = 0;
  }
}
