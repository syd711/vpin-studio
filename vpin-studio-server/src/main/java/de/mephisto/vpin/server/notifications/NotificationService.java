package de.mephisto.vpin.server.notifications;

import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.fx.ServerFXListener;
import de.mephisto.vpin.commons.fx.notifications.Notification;
import de.mephisto.vpin.commons.fx.notifications.NotificationFactory;
import de.mephisto.vpin.commons.fx.notifications.NotificationStageService;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.notifications.NotificationSettings;
import de.mephisto.vpin.restclient.notifications.NotificationTestResult;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusChangeListener;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreChangeEvent;
import de.mephisto.vpin.server.highscores.HighscoreChangeListener;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.awt.GraphicsEnvironment;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * Entry point for all on-screen notifications of the cabinet.
 * <p>
 * Producers check {@link #isEnabled(Predicate)} for their notification type and call {@link #showNotification(Notification)}.
 * While a table is played, these notifications are kept back and shown after the table has been exited.
 * {@link #showNotificationNow(Notification)} shows a notification on top of the running table.
 */
@Service
public class NotificationService implements InitializingBean, PreferenceChangedListener, HighscoreChangeListener,
    FrontendStatusChangeListener, TableStatusChangeListener, ServerFXListener {
  private final static Logger LOG = LoggerFactory.getLogger(NotificationService.class);

  /**
   * The emulator process is not visible right after the launch event. Until then, a launched table counts as played.
   */
  final static long LAUNCH_GRACE_MS = 60_000;

  /** how long the test request waits for the test notification to slide in */
  private final static long TEST_TIMEOUT_MS = 5_000;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private FrontendService frontendService;

  private volatile NotificationSettings notificationSettings = new NotificationSettings();
  private volatile boolean pinVolAutostart = false;
  private volatile long tableLaunchedAt = 0;

  //------------------------------------------- API -------------------------------------------------------------------

  /**
   * @return true if notifications can be shown at all: they are supported and a display duration is set
   */
  public boolean isEnabled() {
    return Features.NOTIFICATIONS_ENABLED && notificationSettings.getDurationSec() > 0;
  }

  /**
   * @param type the flag of the notification type, e.g. {@code NotificationSettings::isCompetitionNotification}
   * @return true if notifications are enabled and the given type is turned on
   */
  public boolean isEnabled(@NonNull Predicate<NotificationSettings> type) {
    return isEnabled() && type.test(notificationSettings);
  }

  /**
   * Shows the notification, kept back until the table has been exited if a table is played.
   *
   * @return true if the notification has been queued
   */
  public boolean showNotification(@NonNull Notification notification) {
    return showNotification(notification, !isTablePlayed());
  }

  /**
   * Shows the notification right away, also on top of a running table.
   *
   * @return true if the notification has been queued
   */
  public boolean showNotificationNow(@NonNull Notification notification) {
    return showNotification(notification, true);
  }

  private boolean showNotification(@NonNull Notification notification, boolean poll) {
    if (!isEnabled()) {
      LOG.info("Skipped {}, notifications are disabled or not supported.", notification);
      return false;
    }

    NotificationSettings settings = notificationSettings;
    if (notification.getDurationSec() <= 0) {
      notification.setDurationSec(settings.getDurationSec());
    }
    notification.setDesktopMode(settings.isDesktopMode());
    notification.setMargin(settings.getMargin());
    notification.setTextBoxMargin(settings.getTextboxMargin());
    notification.setRotation(settings.getRotation());
    notification.setScreen(resolveScreen(settings.getNotificationsScreenId()));
    notification.setWindowTitle(FrontendType.Popper.equals(frontendService.getFrontendType()) && pinVolAutostart ? "PinUP Popper" : "VPin Studio Notification");

    NotificationStageService.getInstance().queueNotification(notification, poll);
    return true;
  }

  @Nullable
  private MonitorInfo resolveScreen(int screenId) {
    List<MonitorInfo> monitors = systemService.getMonitorInfos();
    MonitorInfo primary = null;
    for (MonitorInfo monitor : monitors) {
      if (screenId != -1 && monitor.getId() == screenId) {
        return monitor;
      }
      if (monitor.isPrimary()) {
        primary = monitor;
      }
    }
    if (screenId != -1) {
      LOG.warn("The screen {} configured for notifications does not exist, using the primary screen.", screenId);
    }
    if (primary == null && !monitors.isEmpty()) {
      primary = monitors.get(0);
    }
    return primary;
  }

  /**
   * @return true while a table is played: the emulator runs or a table has been launched just now
   */
  private boolean isTablePlayed() {
    long launchedAt = tableLaunchedAt;
    if (launchedAt > 0 && System.currentTimeMillis() - launchedAt < LAUNCH_GRACE_MS) {
      return true;
    }
    return SystemService.isPinballEmulatorRunning();
  }

  public NotificationTestResult testNotification() {
    if (!Features.NOTIFICATIONS_ENABLED || GraphicsEnvironment.isHeadless()) {
      return NotificationTestResult.NOT_SUPPORTED;
    }
    if (notificationSettings.getDurationSec() <= 0) {
      return NotificationTestResult.DISABLED;
    }

    Locale locale = ServerMessages.resolveLocalLocale();
    Notification notification = NotificationFactory.createNotification(null,
        ServerMessages.get("notification.server.name", locale), ServerMessages.get("notification.test.message", locale),
        ServerMessages.get("notification.test.version", locale, systemService.getVersion()));

    CountDownLatch done = new CountDownLatch(1);
    AtomicBoolean shown = new AtomicBoolean(false);
    notification.setOnShown(() -> {
      shown.set(true);
      done.countDown();
    });
    notification.setOnHidden(done::countDown);
    if (!showNotificationNow(notification)) {
      return NotificationTestResult.FAILED;
    }

    try {
      if (!done.await(TEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
        return NotificationTestResult.QUEUED;
      }
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return NotificationTestResult.QUEUED;
    }
    return shown.get() ? NotificationTestResult.SHOWN : NotificationTestResult.FAILED;
  }

  //------------------------------------------- Highscores ------------------------------------------------------------

  @Override
  public void highscoreChanged(@NonNull HighscoreChangeEvent event) {
    if (!isEnabled(NotificationSettings::isHighscoreUpdatedNotification) || !isPlayEvent(event)) {
      return;
    }

    Game game = event.getGame();
    Notification notification = NotificationFactory.createNotification(frontendService.getNotificationIcon(game),
        game.getGameDisplayName(), ServerMessages.get("notification.highscore.new_title", ServerMessages.resolveLocalLocale()),
        event.getNewScore().getPosition() + ". " + event.getNewScore().getPlayerInitials() + "\t" + event.getNewScore().getFormattedScore());
    showNotification(notification);
  }

  /**
   * Called once the highscore of the given event has actually been posted to Discord.
   */
  public void discordHighscorePublished(@NonNull HighscoreChangeEvent event) {
    //only scores of played tables are posted, the ones of a scan during the game are not shown
    if (!isEnabled(NotificationSettings::isDiscordNotification) || EventOrigin.COMPETITION_UPDATE.equals(event.getEventOrigin())) {
      return;
    }

    Game game = event.getGame();
    Notification notification = NotificationFactory.createNotification(frontendService.getNotificationIcon(game), game.getGameDisplayName(), ServerMessages.get("notification.discord.published", ServerMessages.resolveLocalLocale()));
    showNotification(notification);
  }

  /**
   * Highscore notifications are only shown for scores made while playing, not e.g. for manual (bulk) scans or the
   * first scan of a table, which reports every position of the factory highscores as changed.
   */
  public static boolean isPlayEvent(@NonNull HighscoreChangeEvent event) {
    if (event.isInitialScore() || event.isEventReplay()) {
      return false;
    }
    EventOrigin origin = event.getEventOrigin();
    return EventOrigin.TABLE_EXIT_EVENT.equals(origin) ||
        EventOrigin.TABLE_LAUNCH_EVENT.equals(origin) ||
        EventOrigin.FRONTEND_LAUNCH_EVENT.equals(origin) ||
        EventOrigin.HIGHSCORE_FILE_CHANGE.equals(origin);
  }

  @Override
  public void highscoreUpdated(@NonNull Game game, @NonNull Highscore highscore) {
    //not used
  }

  //------------------------------------------- Table and frontend status ---------------------------------------------

  /**
   * Runs before the other listeners, so that the notifications of their launch scans are kept back.
   */
  @Override
  public int getPriority() {
    return 2000;
  }

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    tableLaunchedAt = System.currentTimeMillis();
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    tableLaunchedAt = 0;
    // show what has been kept back while the table was played
    NotificationStageService.getInstance().pollNotifications();
  }

  @Override
  public void frontendLaunched() {
    //not used
  }

  @Override
  public void frontendExited() {
    NotificationStageService.getInstance().pollNotifications();
  }

  @Override
  public void frontendRestarted() {
    NotificationStageService.getInstance().pollNotifications();
  }

  //------------------------------------------- Lifecycle -------------------------------------------------------------

  @Override
  public void fxInitialized() {
    if (isEnabled(NotificationSettings::isStartupNotification)) {
      Locale locale = ServerMessages.resolveLocalLocale();
      Notification notification = NotificationFactory.createNotification(null,
          ServerMessages.get("notification.server.name", locale), ServerMessages.get("notification.server.started", locale),
          ServerMessages.get("notification.server.version", locale, systemService.getVersion()));
      showNotification(notification);
    }
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (propertyName.equals(PreferenceNames.NOTIFICATION_SETTINGS)) {
      NotificationSettings settings = preferencesService.getJsonPreference(PreferenceNames.NOTIFICATION_SETTINGS, NotificationSettings.class);
      notificationSettings = settings != null ? settings : new NotificationSettings();
    }
    if (propertyName.equals(PreferenceNames.PINVOL_AUTOSTART_ENABLED)) {
      pinVolAutostart = preferencesService.getPreferences().getPinVolAutoStartEnabled();
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    try {
      if (Features.NOTIFICATIONS_ENABLED) {
        ServerFX.addListener(this);

        preferencesService.addChangeListener(this);
        highscoreService.addHighscoreChangeListener(this);
        frontendStatusService.addFrontendStatusChangeListener(this);
        frontendStatusService.addTableStatusChangeListener(this);
        preferenceChanged(PreferenceNames.NOTIFICATION_SETTINGS, null, null);
        preferenceChanged(PreferenceNames.PINVOL_AUTOSTART_ENABLED, null, null);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to initialize {}: {}", this, e.getMessage(), e);
    }
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
