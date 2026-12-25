package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.games.TableStatusChangedOrigin;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class DefaultTableAndFrontendStatusChangeListenerImplTest {

  @Mock
  private FrontendStatusService frontendStatusService;
  @Mock
  private FrontendService frontendService;
  @Mock
  private VPinScreenService vpinScreenService;
  @Mock
  private DiscordService discordService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private GameService gameService;
  @Mock
  private PupPacksService pupPacksService;
  @Mock
  private NotificationService notificationService;

  @InjectMocks
  private DefaultTableAndFrontendStatusChangeListenerImpl listener;

  @Test
  void afterPropertiesSet_registersListeners() throws Exception {
    listener.afterPropertiesSet();

    verify(frontendStatusService).addTableStatusChangeListener(listener);
    verify(frontendStatusService).addFrontendStatusChangeListener(listener);
    verifyNoInteractions(preferencesService);
  }

  private static TableStatusChangedEvent event(long ageMs) {
    Game game = mock(Game.class);
    when(game.getGameDisplayName()).thenReturn("Table");
    TableStatusChangedEvent event = mock(TableStatusChangedEvent.class);
    when(event.getGame()).thenReturn(game);
    when(event.getOrigin()).thenReturn(TableStatusChangedOrigin.ORIGIN_EXTERNAL);
    when(event.getEventAgeMs()).thenReturn(ageMs);
    return event;
  }

  @Test
  void tableExited_keepsTheActivityOfTheNextTable() {
    listener.tableLaunched(event(0));
    listener.tableExited(event(10_000));
    verify(discordService, never()).setActivity(null);

    listener.tableLaunched(event(60_000));
    listener.tableExited(event(10_000));
    verify(discordService).setActivity(null);
  }

  @Test
  void exitDelayConstant_hasExpectedValue() {
    assertEquals(6000, DefaultTableAndFrontendStatusChangeListenerImpl.EXIT_DELAY);
  }
}
