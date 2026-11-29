package de.mephisto.vpin.restclient.notifications;

/**
 * Outcome of the test notification.
 */
public enum NotificationTestResult {
  /** the notification has been shown */
  SHOWN,
  /** other notifications are still visible, the test notification follows */
  QUEUED,
  /** the display duration is 0, notifications are turned off */
  DISABLED,
  /** no notifications in standalone mode or without a display */
  NOT_SUPPORTED,
  /** the notification window could not be created, see the server log */
  FAILED
}
