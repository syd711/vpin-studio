package de.mephisto.vpin.server.notifications;

import de.mephisto.vpin.restclient.notifications.NotificationTestResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

@RestController
@RequestMapping(API_SEGMENT + "notifications")
public class NotificationsResource {

  @Autowired
  private NotificationService notificationService;

  @GetMapping("test")
  public NotificationTestResult test() {
    return notificationService.testNotification();
  }
}
