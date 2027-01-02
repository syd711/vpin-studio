package de.mephisto.vpin.ui.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FxThreadWatchdogTest {
  private final List<String> logs = new ArrayList<>();
  private final List<Runnable> queue = new ArrayList<>();

  @Test
  public void testResponsive() {
    FxThreadWatchdog watchdog = new FxThreadWatchdog(Thread.currentThread(), Runnable::run, logs::add);
    checkUntil(watchdog, 0, 120_000);
    assertEquals(List.of(), logs);
  }

  @Test
  public void testBlocked() {
    FxThreadWatchdog watchdog = new FxThreadWatchdog(Thread.currentThread(), queue::add, logs::add);
    checkUntil(watchdog, 0, 8_000);
    assertEquals(List.of(), logs);

    checkUntil(watchdog, 10_000, 50_000);
    assertEquals(1, logs.size());
    assertTrue(logs.getFirst().contains("testBlocked"));

    checkUntil(watchdog, 52_000, 200_000);
    assertEquals(2, logs.size());
    // the blocked thread gets no further requests
    assertEquals(1, queue.size());

    queue.getFirst().run();
    watchdog.check(202_000);
    assertEquals(3, logs.size());
    assertTrue(logs.getLast().contains("202 seconds"));
  }

  @Test
  public void testStandby() {
    FxThreadWatchdog watchdog = new FxThreadWatchdog(Thread.currentThread(), queue::add, logs::add);
    watchdog.check(0);
    watchdog.check(3_600_000);
    assertEquals(List.of(), logs);
  }

  @Test
  public void testLockOwner() throws Exception {
    Object lock = new Object();
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread owner = new Thread(() -> {
      synchronized (lock) {
        locked.countDown();
        try {
          release.await();
        }
        catch (InterruptedException e) {
          //ignore
        }
      }
    }, "lock-owner");
    owner.start();
    locked.await();
    Thread blocked = new Thread(() -> {
      synchronized (lock) {
        lock.notifyAll();
      }
    }, "blocked");
    blocked.start();
    try {
      while (blocked.getState() != Thread.State.BLOCKED) {
        Thread.sleep(5);
      }
      FxThreadWatchdog watchdog = new FxThreadWatchdog(blocked, queue::add, logs::add);
      checkUntil(watchdog, 0, 10_000);
      assertEquals(1, logs.size());
      assertTrue(logs.getFirst().contains("\"blocked\" BLOCKED"));
      assertTrue(logs.getFirst().contains("\"lock-owner\""));
    }
    finally {
      release.countDown();
      owner.join();
      blocked.join();
    }
  }

  private static void checkUntil(FxThreadWatchdog watchdog, long from, long to) {
    for (long time = from; time <= to; time += 2_000) {
      watchdog.check(time);
    }
  }
}
