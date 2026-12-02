package de.mephisto.vpin.commons.fx.notifications;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class NotificationStageServiceTest {

  private final List<FakeWindow> windows = new ArrayList<>();
  private final List<String> failing = new ArrayList<>();
  private NotificationStageService service;

  @BeforeEach
  void setUp() {
    service = new NotificationStageService(notification -> {
      if (failing.contains(notification.getTitle1())) {
        throw new IllegalStateException("broken");
      }
      FakeWindow window = new FakeWindow(notification);
      windows.add(window);
      return window;
    }, Runnable::run, () -> false);
  }

  @Test
  void showsOneNotificationAtATime_untilTheSlideInHasFinished() {
    service.queueNotification(notification("a"), true);
    service.queueNotification(notification("b"), true);

    assertEquals(1, windows.size());

    windows.get(0).finishSlideIn();

    assertEquals(2, windows.size());
    assertEquals(1, windows.get(0).moved);
  }

  @Test
  void showsAtMostThreeNotifications() {
    for (int i = 0; i < 5; i++) {
      service.queueNotification(notification("n" + i), true);
      if (!windows.isEmpty()) {
        windows.get(windows.size() - 1).finishSlideIn();
      }
    }

    assertEquals(NotificationStageService.MAX_NOTIFICATIONS, windows.size());
    assertEquals(2, service.getQueueSize());

    windows.get(0).hide();

    assertEquals(4, windows.size());
  }

  @Test
  void keepsNotificationsBack_untilPolled() {
    service.queueNotification(notification("a"), false);

    assertTrue(windows.isEmpty());

    service.pollNotifications();

    assertEquals(1, windows.size());
  }

  @Test
  void aBrokenNotificationDoesNotBlockTheQueue() {
    failing.add("broken");
    AtomicInteger hidden = new AtomicInteger();
    Notification broken = notification("broken");
    broken.setOnHidden(hidden::incrementAndGet);

    service.queueNotification(broken, true);
    service.queueNotification(notification("ok"), true);

    assertEquals(1, hidden.get());
    assertEquals(1, windows.size());
    assertEquals("ok", windows.get(0).notification.getTitle1());
  }

  @Test
  void aFailingShowReleasesTheLock() {
    service = new NotificationStageService(notification -> {
      FakeWindow window = new FakeWindow(notification);
      window.failOnShow = notification.getTitle1().equals("broken");
      windows.add(window);
      return window;
    }, Runnable::run, () -> false);

    service.queueNotification(notification("broken"), true);
    service.queueNotification(notification("ok"), true);

    assertEquals(2, windows.size());
    assertTrue(windows.get(0).closed);
    assertTrue(windows.get(1).shown);
  }

  @Test
  void firesTheCallbacks() {
    AtomicInteger shown = new AtomicInteger();
    AtomicInteger hidden = new AtomicInteger();
    Notification notification = notification("a");
    notification.setOnShown(shown::incrementAndGet);
    notification.setOnHidden(hidden::incrementAndGet);

    service.queueNotification(notification, true);
    windows.get(0).finishSlideIn();
    windows.get(0).hide();

    assertEquals(1, shown.get());
    assertEquals(1, hidden.get());
  }

  @Test
  void dropsTheQueue_whenHeadless() {
    service = new NotificationStageService(notification -> {
      throw new AssertionError("no window expected");
    }, Runnable::run, () -> true);
    AtomicInteger hidden = new AtomicInteger();
    Notification notification = notification("a");
    notification.setOnHidden(hidden::incrementAndGet);

    service.queueNotification(notification, false);
    service.pollNotifications();

    assertEquals(0, service.getQueueSize());
    assertEquals(1, hidden.get());
  }

  private static Notification notification(String title) {
    Notification notification = new Notification();
    notification.setTitle1(title);
    return notification;
  }

  private static class FakeWindow implements NotificationStageService.Window {
    private final Notification notification;
    private Runnable onSlideInFinished;
    private Runnable onHidden;
    private boolean failOnShow;
    private boolean shown;
    private boolean closed;
    private int moved;

    FakeWindow(Notification notification) {
      this.notification = notification;
    }

    @Override
    public void show(Runnable onSlideInFinished, Runnable onHidden) {
      if (failOnShow) {
        throw new IllegalStateException("show failed");
      }
      this.onSlideInFinished = onSlideInFinished;
      this.onHidden = onHidden;
      shown = true;
    }

    @Override
    public void move() {
      moved++;
    }

    @Override
    public void close() {
      closed = true;
    }

    void finishSlideIn() {
      onSlideInFinished.run();
      notification.fireShown();
    }

    void hide() {
      onHidden.run();
    }
  }
}
