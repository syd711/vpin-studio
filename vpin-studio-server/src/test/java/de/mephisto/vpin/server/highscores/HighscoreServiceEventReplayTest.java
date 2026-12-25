package de.mephisto.vpin.server.highscores;

import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.parsing.HighscoreParsingService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Which highscore changes are no news: scores of another table with the same file and scores of another file.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HighscoreServiceEventReplayTest {
  private static final String SHARED = "C:/vPinball/VPinMAME/nvram/rom.nv";

  @Mock
  private HighscoreRepository highscoreRepository;
  @Mock
  private HighscoreVersionRepository highscoreVersionRepository;
  @Mock
  private HighscoreParsingService highscoreParser;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private ScoreFilter scoreFilter;
  @Mock
  private GameService gameService;
  @Mock
  private HighscoreChangeListener listener;

  @InjectMocks
  private HighscoreService highscoreService;

  private final Game game = game(1);
  private final Game other = game(2);

  private static Game game(int id) {
    Game game = mock(Game.class);
    when(game.getId()).thenReturn(id);
    when(game.getGameDisplayName()).thenReturn("Table");
    return game;
  }

  @BeforeEach
  void setUp() {
    highscoreService.setGameService(gameService);
    highscoreService.addHighscoreChangeListener(listener);
    when(gameService.getGame(2)).thenReturn(other);
    when(highscoreRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    when(highscoreRepository.findByGameId(1)).thenReturn(Optional.of(highscore(1, "old", SHARED)));
    scores("old", "AAA", 1_000_000, null);
  }

  private void scores(String raw, String initials, long score, Player player) {
    when(highscoreParser.parseScores(any(), eq(raw), any(), anyLong()))
        .thenAnswer(i -> new ArrayList<>(List.of(new Score(Instant.now(), 1, initials, player, null, score, 1))));
  }

  private static Highscore highscore(int gameId, String raw, String filename) {
    Highscore highscore = new Highscore();
    highscore.setGameId(gameId);
    highscore.setRaw(raw);
    highscore.setFilename(filename);
    highscore.setLastModified(Instant.now());
    return highscore;
  }

  private boolean scanAndGetReplay(String filename, EventOrigin origin) {
    HighscoreMetadata metadata = new HighscoreMetadata();
    metadata.setRaw("new");
    metadata.setFilename(filename);
    highscoreService.updateHighscore(game, metadata, origin);

    ArgumentCaptor<HighscoreChangeEvent> captor = ArgumentCaptor.forClass(HighscoreChangeEvent.class);
    verify(listener).highscoreChanged(captor.capture());
    assertEquals(2_000_000, captor.getValue().getNewScore().getScore());
    return captor.getValue().isEventReplay();
  }

  @Test
  void newScoreIsNews() {
    scores("new", "MFA", 2_000_000, new Player());
    when(highscoreRepository.findByFilename(SHARED)).thenReturn(List.of(highscore(1, "old", SHARED), highscore(2, "old", SHARED)));

    assertEquals(false, scanAndGetReplay(SHARED, EventOrigin.TABLE_EXIT_EVENT));
  }

  @Test
  void scoreOfOtherTableWithSameFileIsReplay() {
    scores("new", "MFA", 2_000_000, new Player());
    when(highscoreRepository.findByFilename(SHARED)).thenReturn(List.of(highscore(1, "old", SHARED), highscore(2, "new", SHARED)));

    assertEquals(true, scanAndGetReplay(SHARED, EventOrigin.TABLE_LAUNCH_EVENT));
  }

  @Test
  void scoreOfOtherFileIsReplay_onLaunch() {
    scores("new", "MFA", 2_000_000, new Player());

    assertEquals(true, scanAndGetReplay("C:/Tables/Table/pinmame/nvram/rom.nv", EventOrigin.TABLE_LAUNCH_EVENT));
  }

  @Test
  void scoreOfKnownPlayerInOtherFileIsNews_afterGame() {
    scores("new", "MFA", 2_000_000, new Player());

    assertEquals(false, scanAndGetReplay("C:/Tables/Table/pinmame/nvram/rom.nv", EventOrigin.TABLE_EXIT_EVENT));
  }

  @Test
  void defaultScoreInOtherFileIsReplay_afterGame() {
    scores("new", "BRE", 2_000_000, null);

    assertEquals(true, scanAndGetReplay("C:/Tables/Table/pinmame/nvram/rom.nv", EventOrigin.TABLE_EXIT_EVENT));
  }
}
