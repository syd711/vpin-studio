package de.mephisto.vpin.server.achievements;

import de.mephisto.vpin.server.achievements.model.AchievementUnlock;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.players.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Live unlocks must be shown on top of the running table, the normal notifications are kept back until its exit.
 */
@ExtendWith(MockitoExtension.class)
class AchievementsNotificationTest {

  @Mock
  private NotificationService notificationService;
  @Mock
  private ApplicationEventPublisher eventPublisher;
  @InjectMocks
  private AchievementsService achievementsService;

  @BeforeEach
  void setUp() {
    when(notificationService.isEnabled(any())).thenReturn(true);
  }

  @Test
  void showsLiveUnlocksDuringTheGame() {
    achievementsService.notifyPlayers(null, notices(), true);

    verify(notificationService).showNotificationNow(any());
    verify(notificationService, never()).showNotification(any());
  }

  @Test
  void keepsUnlocksOfTheTableExitBack() {
    achievementsService.notifyPlayers(null, notices(), false);

    verify(notificationService).showNotification(any());
    verify(notificationService, never()).showNotificationNow(any());
  }

  private static List<AchievementsService.PlayerNotice> notices() {
    Player player = new Player();
    player.setName("Live");
    AchievementUnlock unlock = new AchievementUnlock();
    unlock.setTitle("Test Achievement");
    return List.of(new AchievementsService.PlayerNotice(player, List.of(unlock), List.of(), null));
  }
}
