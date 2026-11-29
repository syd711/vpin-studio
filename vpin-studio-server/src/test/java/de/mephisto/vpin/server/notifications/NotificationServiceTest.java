package de.mephisto.vpin.server.notifications;

import de.mephisto.vpin.commons.fx.notifications.Notification;
import de.mephisto.vpin.commons.fx.notifications.NotificationStageService;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.notifications.NotificationSettings;
import de.mephisto.vpin.restclient.notifications.NotificationTestResult;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.HighscoreChangeEvent;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class NotificationServiceTest {

  @Mock
  private PreferencesService preferencesService;

  @Mock
  private HighscoreService highscoreService;

  @Mock
  private SystemService systemService;

  @Mock
  private FrontendStatusService frontendStatusService;

  @Mock
  private FrontendService frontendService;

  @InjectMocks
  private NotificationService notificationService;

  private NotificationSettings notificationSettings;

  @BeforeEach
  void setUp() throws Exception {
    notificationSettings = new NotificationSettings(); // durationSec defaults to 5
    when(preferencesService.getJsonPreference(eq(PreferenceNames.NOTIFICATION_SETTINGS), eq(NotificationSettings.class)))
        .thenReturn(notificationSettings);
    notificationService.preferenceChanged(PreferenceNames.NOTIFICATION_SETTINGS, null, null);
  }

  // ---- settings ----

  @Test
  void preferenceChanged_doesNotLoadSettings_forUnrelatedKey() throws Exception {
    notificationService.preferenceChanged("some.other.key", null, null);

    verify(preferencesService, times(1))
        .getJsonPreference(eq(PreferenceNames.NOTIFICATION_SETTINGS), eq(NotificationSettings.class));
  }

  @Test
  void preferenceChanged_fallsBackToDefaults_whenNoSettingsAreStored() throws Exception {
    when(preferencesService.getJsonPreference(eq(PreferenceNames.NOTIFICATION_SETTINGS), eq(NotificationSettings.class))).thenReturn(null);

    notificationService.preferenceChanged(PreferenceNames.NOTIFICATION_SETTINGS, null, null);

    assertThat(notificationService.isEnabled()).isTrue();
  }

  @Test
  void isEnabled_isFalse_whenDurationIsZero() {
    notificationSettings.setDurationSec(0);

    assertThat(notificationService.isEnabled()).isFalse();
    assertThat(notificationService.isEnabled(NotificationSettings::isCompetitionNotification)).isFalse();
  }

  @Test
  void isEnabled_checksTheTypeFlag() {
    notificationSettings.setCompetitionNotification(false);

    assertThat(notificationService.isEnabled(NotificationSettings::isCompetitionNotification)).isFalse();
    assertThat(notificationService.isEnabled(NotificationSettings::isAchievementsNotification)).isTrue();
  }

  // ---- highscore events ----

  @Test
  void isPlayEvent_acceptsPlayOrigins() {
    assertThat(NotificationService.isPlayEvent(buildEvent(EventOrigin.TABLE_EXIT_EVENT, false))).isTrue();
    assertThat(NotificationService.isPlayEvent(buildEvent(EventOrigin.TABLE_LAUNCH_EVENT, false))).isTrue();
    assertThat(NotificationService.isPlayEvent(buildEvent(EventOrigin.FRONTEND_LAUNCH_EVENT, false))).isTrue();
    assertThat(NotificationService.isPlayEvent(buildEvent(EventOrigin.HIGHSCORE_FILE_CHANGE, false))).isTrue();
  }

  @Test
  void isPlayEvent_rejectsScans() {
    assertThat(NotificationService.isPlayEvent(buildEvent(EventOrigin.INITIAL_SCAN, false))).isFalse();
    assertThat(NotificationService.isPlayEvent(buildEvent(EventOrigin.USER_INITIATED, false))).isFalse();
    assertThat(NotificationService.isPlayEvent(buildEvent(EventOrigin.TABLE_SCAN, false))).isFalse();
  }

  @Test
  void isPlayEvent_rejectsTheFirstScanOfATable() {
    assertThat(NotificationService.isPlayEvent(buildEvent(EventOrigin.TABLE_EXIT_EVENT, true))).isFalse();
  }

  @Test
  void isPlayEvent_rejectsReplays() {
    HighscoreChangeEvent event = buildEvent(EventOrigin.TABLE_EXIT_EVENT, false);
    event.setEventReplay(true);

    assertThat(NotificationService.isPlayEvent(event)).isFalse();
  }

  @Test
  void highscoreChanged_skipped_whenDurationIsZero() {
    notificationSettings.setDurationSec(0);

    notificationService.highscoreChanged(buildEvent(EventOrigin.TABLE_EXIT_EVENT, false));

    verifyNoInteractions(frontendService);
  }

  @Test
  void highscoreChanged_skipped_whenTypeIsOff() {
    notificationSettings.setHighscoreUpdatedNotification(false);

    notificationService.highscoreChanged(buildEvent(EventOrigin.TABLE_EXIT_EVENT, false));

    verifyNoInteractions(frontendService);
  }

  @Test
  void highscoreChanged_skipped_forInitialScore() {
    notificationService.highscoreChanged(buildEvent(EventOrigin.TABLE_EXIT_EVENT, true));

    verifyNoInteractions(frontendService);
  }

  // ---- dispatch ----

  @Test
  void showNotification_isKeptBack_whileATableIsPlayed() {
    MonitorInfo monitor = mock(MonitorInfo.class);
    when(monitor.isPrimary()).thenReturn(true);
    when(systemService.getMonitorInfos()).thenReturn(List.of(monitor));
    notificationService.tableLaunched(mock(TableStatusChangedEvent.class));

    int before = NotificationStageService.getInstance().getQueueSize();
    Notification notification = new Notification();
    boolean queued = notificationService.showNotification(notification);

    assertThat(queued).isTrue();
    assertThat(NotificationStageService.getInstance().getQueueSize()).isEqualTo(before + 1);
    assertThat(notification.getScreen()).isSameAs(monitor);
    assertThat(notification.getDurationSec()).isEqualTo(5);
  }

  @Test
  void showNotification_keepsAnExplicitDuration() {
    notificationService.tableLaunched(mock(TableStatusChangedEvent.class));
    Notification notification = new Notification();
    notification.setDurationSec(2);

    notificationService.showNotification(notification);

    assertThat(notification.getDurationSec()).isEqualTo(2);
  }

  @Test
  void showNotification_usesTheConfiguredScreen() {
    MonitorInfo primary = mock(MonitorInfo.class);
    when(primary.isPrimary()).thenReturn(true);
    when(primary.getId()).thenReturn(0);
    MonitorInfo second = mock(MonitorInfo.class);
    when(second.getId()).thenReturn(1);
    when(systemService.getMonitorInfos()).thenReturn(List.of(primary, second));
    notificationSettings.setNotificationsScreenId(1);
    notificationService.tableLaunched(mock(TableStatusChangedEvent.class));
    Notification notification = new Notification();

    notificationService.showNotification(notification);

    assertThat(notification.getScreen()).isSameAs(second);
  }

  @Test
  void showNotification_returnsFalse_whenDisabled() {
    notificationSettings.setDurationSec(0);

    assertThat(notificationService.showNotification(new Notification())).isFalse();
    assertThat(notificationService.showNotificationNow(new Notification())).isFalse();
  }

  @Test
  void testNotification_reportsDisabled_whenDurationIsZero() {
    notificationSettings.setDurationSec(0);

    NotificationTestResult result = notificationService.testNotification();

    assertThat(result).isIn(NotificationTestResult.DISABLED, NotificationTestResult.NOT_SUPPORTED);
  }

  @Test
  void runsBeforeTheOtherTableListeners() {
    assertThat(notificationService.getPriority()).isGreaterThan(1000);
  }

  // ---- helper ----

  private HighscoreChangeEvent buildEvent(EventOrigin origin, boolean initialScore) {
    Game game = mock(Game.class);
    Score oldScore = mock(Score.class);
    Score newScore = mock(Score.class);
    return new HighscoreChangeEvent(game, oldScore, newScore, "rawScore", 1, initialScore, origin);
  }
}
