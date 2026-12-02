package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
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

  @Test
  void exitDelayConstant_hasExpectedValue() {
    assertEquals(6000, DefaultTableAndFrontendStatusChangeListenerImpl.EXIT_DELAY);
  }
}
