package de.mephisto.vpin.ui.util;

import javafx.application.Platform;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Logs what the JavaFX thread is doing if it is blocked, so that the cause of a frozen UI can be found in the log file.
 */
public class FxThreadWatchdog {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static long CHECK_INTERVAL_MS = 2_000;
  /**
   * Logged twice: the same stack trace again means that the UI hangs and is not only slow.
   */
  private final static long[] REPORT_AFTER_MS = {10_000, 60_000};

  private final Thread fxThread;
  private final Executor fxExecutor;
  private final Consumer<String> log;

  private volatile boolean answered = true;
  private long requestTime;
  private long lastCheck = -1;
  private int reports = 0;

  FxThreadWatchdog(@NonNull Thread fxThread, @NonNull Executor fxExecutor, @NonNull Consumer<String> log) {
    this.fxThread = fxThread;
    this.fxExecutor = fxExecutor;
    this.log = log;
  }

  /**
   * Must be called on the FX thread.
   */
  public static void start() {
    FxThreadWatchdog watchdog = new FxThreadWatchdog(Thread.currentThread(), Platform::runLater, LOG::warn);
    Thread thread = new Thread(watchdog::run, "FX Thread Watchdog");
    thread.setDaemon(true);
    thread.start();
  }

  private void run() {
    try {
      while (true) {
        check(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
        Thread.sleep(CHECK_INTERVAL_MS);
      }
    }
    catch (InterruptedException e) {
      //ignore
    }
    catch (Exception e) {
      LOG.error("FX thread watchdog failed: {}", e.getMessage(), e);
    }
  }

  void check(long now) {
    // the computer was in standby, this is not the fault of the FX thread
    boolean suspended = lastCheck >= 0 && now - lastCheck > CHECK_INTERVAL_MS * 3;
    lastCheck = now;

    if (answered) {
      if (reports > 0) {
        log.accept("The UI is responding again after about " + (now - requestTime) / 1000 + " seconds.");
      }
      reports = 0;
      requestTime = now;
      answered = false;
      fxExecutor.execute(() -> answered = true);
      return;
    }

    if (suspended && reports == 0) {
      requestTime = now;
      return;
    }

    long blocked = now - requestTime;
    if (reports < REPORT_AFTER_MS.length && blocked >= REPORT_AFTER_MS[reports]) {
      reports++;
      log.accept("The UI has not been responding for " + blocked / 1000 + " seconds:" + dump());
    }
  }

  /**
   * The stack trace of the FX thread and of the threads it is waiting for.
   */
  private String dump() {
    StringBuilder builder = new StringBuilder();
    long id = fxThread.threadId();
    for (int i = 0; i < 5 && id > 0; i++) {
      ThreadInfo info = ManagementFactory.getThreadMXBean().getThreadInfo(id, Integer.MAX_VALUE);
      if (info == null) {
        break;
      }
      builder.append("\n\"").append(info.getThreadName()).append("\" ").append(info.getThreadState());
      if (info.getLockName() != null) {
        builder.append(" on ").append(info.getLockName());
      }
      for (StackTraceElement element : info.getStackTrace()) {
        builder.append("\n\tat ").append(element);
      }
      id = info.getLockOwnerId();
    }
    return builder.toString();
  }
}
