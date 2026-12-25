package de.mephisto.vpin.server.iscored;

import de.mephisto.vpin.connectors.iscored.GameRoom;
import de.mephisto.vpin.connectors.iscored.IScored;
import de.mephisto.vpin.connectors.iscored.IScoredGame;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.iscored.IScoredGameRoom;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.restclient.players.PlayerDomain;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreChangeEvent;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class IScoredHighscoreChangeListenerTest {

  @Mock
  private IScoredService iScoredService;
  @Mock
  private CompetitionService competitionService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private PreferencesService preferencesService;

  @InjectMocks
  private IScoredHighscoreChangeListener listener;

  // --- afterPropertiesSet ---

  @Test
  void afterPropertiesSet_registersListener_whenIScoredEnabled() throws Exception {
    listener.afterPropertiesSet();

    verify(highscoreService).addHighscoreChangeListener(listener);
  }

  // --- highscoreUpdated ---

  @Test
  void highscoreUpdated_isNoOp() {
    Game game = mock(Game.class);
    Highscore highscore = mock(Highscore.class);

    listener.highscoreUpdated(game, highscore);

    verifyNoInteractions(iScoredService, competitionService);
  }

  // --- highscoreChanged ---

  @Test
  void highscoreChanged_skips_whenIScoredDisabled() {
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(false);
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class))
        .thenReturn(settings);

    HighscoreChangeEvent event = buildEvent(false);

    listener.highscoreChanged(event);

    verifyNoInteractions(iScoredService, competitionService);
  }

  @Test
  void highscoreChanged_skips_whenInitialScore() {
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(true);
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class))
        .thenReturn(settings);

    HighscoreChangeEvent event = buildEvent(true);

    listener.highscoreChanged(event);

    verifyNoInteractions(iScoredService, competitionService);
  }

  @Test
  void highscoreChanged_skips_whenNoPlayerOnScore() {
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(true);
    settings.setGameRooms(Collections.emptyList());
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class))
        .thenReturn(settings);

    Game game = mock(Game.class);
    Score newScore = new Score(Instant.now(), 1, "AAA", null, "raw", 1000000L, 1);
    Score oldScore = new Score(Instant.now(), 1, "???", null, "raw", 0L, 2);
    HighscoreChangeEvent event = new HighscoreChangeEvent(game, oldScore, newScore, "raw", 1, false, EventOrigin.TABLE_EXIT_EVENT);

    listener.highscoreChanged(event);

    verifyNoInteractions(iScoredService);
  }

  @Test
  void highscoreChanged_skips_whenNoGameRooms() {
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(true);
    settings.setGameRooms(Collections.emptyList());
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class))
        .thenReturn(settings);

    Game game = mock(Game.class);
    de.mephisto.vpin.server.players.Player player = mock(de.mephisto.vpin.server.players.Player.class);
    Score newScore = new Score(Instant.now(), 1, "AAA", player, "raw", 1000000L, 1);
    Score oldScore = new Score(Instant.now(), 1, "???", null, "raw", 0L, 2);
    HighscoreChangeEvent event = new HighscoreChangeEvent(game, oldScore, newScore, "raw", 1, false, EventOrigin.TABLE_EXIT_EVENT);

    listener.highscoreChanged(event);

    verifyNoInteractions(iScoredService);
  }

  /**
   * @return how often the score has been submitted to the matching game of the game room
   */
  private int submit(boolean initialScore, boolean replay, Player player, EventOrigin origin) {
    IScoredGameRoom room = new IScoredGameRoom();
    room.setUrl("https://room");
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(true);
    settings.setGameRooms(List.of(room));
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class)).thenReturn(settings);

    IScoredGame iScoredGame = mock(IScoredGame.class);
    lenient().when(iScoredGame.isVpsTagged()).thenReturn(true);
    lenient().when(iScoredGame.matches(any(), any())).thenReturn(true);
    lenient().when(iScoredGame.getGameRoomUrl()).thenReturn("https://room");
    GameRoom gameRoom = mock(GameRoom.class);
    lenient().when(gameRoom.getGames()).thenReturn(List.of(iScoredGame));
    Competition competition = mock(Competition.class);
    lenient().when(competition.getUrl()).thenReturn("https://room");
    lenient().when(competitionService.getIScoredSubscriptions()).thenReturn(List.of(competition));

    Score newScore = new Score(Instant.now(), 1, "AAA", player, "raw", 1000000L, 1);
    Score oldScore = new Score(Instant.now(), 1, "???", null, "raw", 0L, 1);
    HighscoreChangeEvent event = new HighscoreChangeEvent(mock(Game.class), oldScore, newScore, "raw", 1, initialScore, origin);
    event.setEventReplay(replay);
    try (MockedStatic<IScored> iScored = mockStatic(IScored.class)) {
      iScored.when(() -> IScored.getGameRoom("https://room", false)).thenReturn(gameRoom);
      listener.highscoreChanged(event);
    }
    return mockingDetails(iScoredService).getInvocations().size();
  }

  @Test
  void highscoreChanged_submitsPlayedScore() {
    assertEquals(1, submit(false, false, new Player(), EventOrigin.TABLE_EXIT_EVENT));
  }

  @Test
  void highscoreChanged_skipsScoreThatWasNotPlayed() {
    assertEquals(0, submit(false, false, new Player(), EventOrigin.USER_INITIATED));
  }

  @Test
  void highscoreChanged_skipsKnownScore() {
    assertEquals(0, submit(false, true, new Player(), EventOrigin.TABLE_LAUNCH_EVENT));
  }

  @Test
  void highscoreChanged_submitsFirstScoreAfterGame() {
    assertEquals(1, submit(true, false, new Player(), EventOrigin.TABLE_EXIT_EVENT));
  }

  @Test
  void highscoreChanged_skipsInitialScoreOnLaunch() {
    assertEquals(0, submit(true, false, new Player(), EventOrigin.TABLE_LAUNCH_EVENT));
  }

  @Test
  void highscoreChanged_skipsFirstScoreOfDiscordMember() {
    Player member = new Player();
    member.setDomain(PlayerDomain.DISCORD.name());
    assertEquals(0, submit(true, false, member, EventOrigin.TABLE_EXIT_EVENT));
  }

  // --- helpers ---

  private HighscoreChangeEvent buildEvent(boolean initialScore) {
    Game game = mock(Game.class);
    Score newScore = new Score(Instant.now(), 1, "AAA", null, "raw", 1000000L, 1);
    Score oldScore = new Score(Instant.now(), 1, "???", null, "raw", 0L, 2);
    return new HighscoreChangeEvent(game, oldScore, newScore, "raw", 1, initialScore, EventOrigin.TABLE_EXIT_EVENT);
  }
}
