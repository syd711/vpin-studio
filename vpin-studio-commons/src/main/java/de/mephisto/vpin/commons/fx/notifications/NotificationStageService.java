package de.mephisto.vpin.commons.fx.notifications;

import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/**
 * Queue of the on-screen notifications: at most {@link #MAX_NOTIFICATIONS} are visible, a new one slides in only after
 * the previous slide-in has finished. All queue handling runs on the FX thread.
 */
public class NotificationStageService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  final static int MAX_NOTIFICATIONS = 3;
  /** a slide-in takes 300 ms, a lock older than this is considered stale and released */
  final static long LOCK_TIMEOUT_MS = 3000;

  private final static NotificationStageService INSTANCE = new NotificationStageService(
      NotificationStageService::createStage, Platform::runLater, GraphicsEnvironment::isHeadless);

  /**
   * A shown notification window.
   */
  interface Window {
    /**
     * @param onSlideInFinished invoked when the slide-in has finished
     * @param onHidden          invoked when the window has been closed
     */
    void show(Runnable onSlideInFinished, Runnable onHidden);

    void move();

    void close();
  }

  interface WindowFactory {
    Window create(Notification notification) throws Exception;
  }

  private final WindowFactory windowFactory;
  private final Executor fxExecutor;
  private final BooleanSupplier headless;

  private final Queue<Notification> queue = new ConcurrentLinkedQueue<>();
  // FX thread only
  private final List<Window> windows = new ArrayList<>();
  private long lockedSince = 0;

  NotificationStageService(WindowFactory windowFactory, Executor fxExecutor, BooleanSupplier headless) {
    this.windowFactory = windowFactory;
    this.fxExecutor = fxExecutor;
    this.headless = headless;
  }

  public static NotificationStageService getInstance() {
    return INSTANCE;
  }

  /**
   * @param poll true to show the notification right away, false to keep it until the next {@link #pollNotifications()}
   */
  public void queueNotification(Notification notification, boolean poll) {
    queue.offer(notification);
    LOG.info("Queued {} (queue size: {}, polling: {})", notification, queue.size(), poll);
    if (poll) {
      pollNotifications();
    }
    else {
      SLOG.info("Queued " + notification);
    }
  }

  /**
   * Shows the queued notifications.
   */
  public void pollNotifications() {
    LOG.info("Polling notifications (queue size: {})", queue.size());
    if (headless.getAsBoolean()) {
      drop("headless environment");
      return;
    }
    fxExecutor.execute(this::pollQueue);
  }

  public int getQueueSize() {
    return queue.size();
  }

  private void drop(String reason) {
    Notification notification;
    while ((notification = queue.poll()) != null) {
      LOG.info("Dropped {}: {}", notification, reason);
      notification.fireHidden();
    }
  }

  private void pollQueue() {
    if (lockedSince > 0) {
      if (System.currentTimeMillis() - lockedSince < LOCK_TIMEOUT_MS) {
        return;
      }
      LOG.warn("The previous notification did not finish its slide-in, releasing the notification lock.");
      lockedSince = 0;
    }

    // a dropped notification does not set the lock, so the next one is tried right away
    while (lockedSince == 0 && !queue.isEmpty() && windows.size() < MAX_NOTIFICATIONS) {
      show(queue.poll());
    }
  }

  private void show(Notification notification) {
    Window window;
    try {
      window = windowFactory.create(notification);
    }
    catch (Exception e) {
      LOG.error("Failed to create the window of {}, the notification is skipped: {}", notification, e.getMessage(), e);
      notification.fireHidden();
      return;
    }

    for (Window w : windows) {
      w.move();
    }
    windows.add(window);
    lockedSince = System.currentTimeMillis();
    LOG.info("Showing {} on screen {}", notification, notification.getScreen() != null ? notification.getScreen().getId() : "?");
    SLOG.info("Showing " + notification);
    try {
      window.show(() -> {
        lockedSince = 0;
        pollQueue();
      }, () -> {
        windows.remove(window);
        notification.fireHidden();
        pollQueue();
      });
    }
    catch (Exception e) {
      LOG.error("Failed to show {}: {}", notification, e.getMessage(), e);
      windows.remove(window);
      lockedSince = 0;
      notification.fireHidden();
      window.close();
    }
  }

  private static Window createStage(Notification notification) throws Exception {
    NotificationStage stage = new NotificationStage(notification);
    return new Window() {
      @Override
      public void show(Runnable onSlideInFinished, Runnable onHidden) {
        stage.getStage().setOnHidden(e -> onHidden.run());
        stage.show(onSlideInFinished);
      }

      @Override
      public void move() {
        stage.move();
      }

      @Override
      public void close() {
        stage.close();
      }
    };
  }
}
