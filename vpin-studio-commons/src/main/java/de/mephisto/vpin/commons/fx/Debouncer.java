package de.mephisto.vpin.commons.fx;

import java.util.concurrent.*;

import javafx.application.Platform;

public class Debouncer {
  private final ScheduledExecutorService scheduler = createScheduler();
  private final ConcurrentHashMap<String, Future<?>> delayedMap = new ConcurrentHashMap<>();

  /**
   * The thread ends if nothing has been debounced for a while: most debouncers belong to dialogs that never shut them down.
   */
  private static ScheduledExecutorService createScheduler() {
    ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1);
    executor.setKeepAliveTime(10, TimeUnit.SECONDS);
    executor.allowCoreThreadTimeOut(true);
    executor.setRemoveOnCancelPolicy(true);
    return executor;
  }

  public void debounce(final String key, final Runnable runnable, int ms) {
    debounce(key, runnable, ms, false);
  }

   public void debounce(final String key, final Runnable runnable, int ms, boolean runLater) {
    if (delayedMap.containsKey(key)) {
      //mayInterruptIfRunning must be false: interrupting a task that is already executing (e.g. one
      //blocked on an external process via Process#waitFor()) would abort it mid-work instead of just
      //cancelling redundant *pending* runs, which defeats debouncing and corrupts in-flight work.
      delayedMap.get(key).cancel(false);
    }

    final Future<?> prev = delayedMap.put(key, scheduler.schedule(new Runnable() {
      @Override
      public void run() {
        try {
          if (runLater) {
            Platform.runLater(runnable);
          }
          else {
            runnable.run();
          }
        } finally {
          delayedMap.remove(key);
        }
      }
    }, ms, TimeUnit.MILLISECONDS));
  }

  public void shutdown() {
    scheduler.shutdownNow();
  }

  public void cancel(final String key) {
    final Future<?> job = delayedMap.remove(key);
    if (job != null) {
      job.cancel(true);
    }
  }
}