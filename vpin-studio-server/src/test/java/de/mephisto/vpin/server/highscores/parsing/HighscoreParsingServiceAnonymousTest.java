package de.mephisto.vpin.server.highscores.parsing;

import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.highscores.AnonymousScores;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreRepository;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.restclient.system.ScoringDB;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Anonymous ("???") scores are credited to the player who was active when they appeared, not to the player who
 * is active when the highscore is parsed again later.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class HighscoreParsingServiceAnonymousTest {

  private static final String OLD_RAW = "HIGHEST SCORES\n#1 ABC   9.000.000\n#2 ???   5.000.000\n#3 DEF   1.000.000\n";
  private static final String NEW_RAW = "HIGHEST SCORES\n#1 ABC   9.000.000\n#2 ???   7.000.000\n#3 ???   5.000.000\n";

  private static final String FILE = "C:/nvram/rom.nv";

  @Mock
  private PlayerService playerService;
  @Mock
  private ActivePlayerService activePlayerService;
  @Mock
  private HighscoreRepository highscoreRepository;
  @Mock
  private SystemService systemService;

  @InjectMocks
  private HighscoreParsingService parsingService;

  private Player admin;
  private Player bert;
  private Game game;
  private Highscore highscore;

  @BeforeEach
  void setUp() {
    admin = player(1, "ADM", true);
    bert = player(2, "BRT", false);
    when(systemService.getScoringDatabase()).thenReturn(new ScoringDB());
    when(playerService.getAdminPlayer()).thenReturn(admin);
    when(playerService.getBuildInPlayer(anyLong())).thenAnswer(inv -> {
      long id = inv.getArgument(0);
      return id == 1 ? admin : id == 2 ? bert : null;
    });
    game = mock(Game.class);
    when(game.getId()).thenReturn(5);
    highscore = new Highscore();
    highscore.setGameId(5);
    when(highscoreRepository.findByGameId(5)).thenReturn(Optional.of(highscore));
  }

  private static Player player(long id, String initials, boolean admin) {
    Player p = new Player();
    p.setId(id);
    p.setName(initials);
    p.setInitials(initials);
    p.setAdministrative(admin);
    return p;
  }

  @Test
  void newAnonymousScoreIsCreditedToTheActivePlayer() {
    when(activePlayerService.getPlayerOfGame(5)).thenReturn(bert);

    String mapping = parsingService.recordAnonymousScores(highscore, FILE, OLD_RAW, NEW_RAW, game, EventOrigin.TABLE_EXIT_EVENT);

    // only the new 7.000.000, the 5.000.000 existed before
    assertEquals(Map.of(7_000_000L, 2L), AnonymousScores.parse(mapping));
    highscore.setAnonymousPlayers(mapping);

    // the active player changes later: the parsed scores keep their owners
    when(activePlayerService.getPlayerOfGame(5)).thenReturn(admin);
    List<Score> scores = parsingService.parseScores(Instant.now(), NEW_RAW, game, -1);
    assertEquals("BRT", scores.get(1).getPlayerInitials());
    assertSame(bert, scores.get(1).getPlayer());
    // unknown anonymous score (from before): the default player
    assertEquals("ADM", scores.get(2).getPlayerInitials());
  }

  @Test
  void knownAnonymousScoresAreNotRecordedAgain() {
    when(activePlayerService.getPlayerOfGame(5)).thenReturn(bert);
    highscore.setAnonymousPlayers("7000000:1");

    assertNull(parsingService.recordAnonymousScores(highscore, FILE, OLD_RAW, NEW_RAW, game, EventOrigin.TABLE_EXIT_EVENT));
  }

  @Test
  void deletedPlayerFallsBackToTheDefaultPlayer() {
    highscore.setAnonymousPlayers("7000000:99");

    List<Score> scores = parsingService.parseScores(Instant.now(), NEW_RAW, game, -1);
    assertEquals("ADM", scores.get(1).getPlayerInitials());
  }

  @Test
  void scansWithoutAGameCreditNobody() {
    when(activePlayerService.getPlayerOfGame(5)).thenReturn(bert);
    when(activePlayerService.getPlayerOfLastGame()).thenReturn(bert);

    for (EventOrigin origin : new EventOrigin[]{EventOrigin.INITIAL_SCAN, EventOrigin.USER_INITIATED, EventOrigin.TABLE_LAUNCH_EVENT}) {
      assertNull(parsingService.recordAnonymousScores(highscore, FILE, null, NEW_RAW, game, origin));
    }
    assertNotNull(parsingService.recordAnonymousScores(highscore, FILE, OLD_RAW, NEW_RAW, game, EventOrigin.HIGHSCORE_FILE_CHANGE));
  }

  @Test
  void scoresOfASharedFileKeepTheirPlayer() {
    // the same table of another emulator, played by bert before
    Highscore other = new Highscore();
    other.setGameId(6);
    other.setAnonymousPlayers("7000000:2");
    when(highscoreRepository.findByFilename(FILE)).thenReturn(java.util.List.of(highscore, other));
    when(activePlayerService.getPlayerOfGame(5)).thenReturn(admin);

    String mapping = parsingService.recordAnonymousScores(highscore, FILE, OLD_RAW, NEW_RAW, game, EventOrigin.TABLE_LAUNCH_EVENT);
    assertEquals(Map.of(7_000_000L, 2L), AnonymousScores.parse(mapping));
  }

  @Test
  void deletedPlayerIsRemovedFromTheScores() {
    highscore.setAnonymousPlayers("7000000:2|5000000:1");
    when(highscoreRepository.findByAnonymousPlayersIsNotNull()).thenReturn(java.util.List.of(highscore));

    parsingService.playerDeleted(bert);
    assertEquals("5000000:1", highscore.getAnonymousPlayers());
  }

  /**
   * Every query returns new player objects incl. the avatar image: the scores of all tables must not keep their own ones.
   */
  @Test
  void scoresOfAQueryShareTheirPlayers() {
    when(playerService.getPlayerForInitials(anyLong(), eq("ABC"))).thenAnswer(inv -> player(3, "ABC", false));
    when(playerService.getBuildInPlayer(2)).thenAnswer(inv -> player(2, "BRT", false));
    when(playerService.getAdminPlayer()).thenAnswer(inv -> player(1, "ADM", true));
    highscore.setAnonymousPlayers("7000000:2");

    PlayerLookup players = new PlayerLookup(-1);
    List<Score> first = parsingService.parseScores(Instant.now(), NEW_RAW, game, players);
    List<Score> second = parsingService.parseScores(Instant.now(), NEW_RAW, game, players);
    parsingService.parseScores(Instant.now(), OLD_RAW, game, players);

    assertEquals(List.of("ABC", "BRT", "ADM"), first.stream().map(Score::getPlayerInitials).toList());
    for (int i = 0; i < first.size(); i++) {
      assertNotNull(first.get(i).getPlayer());
      assertSame(first.get(i).getPlayer(), second.get(i).getPlayer());
    }
    verify(playerService, times(1)).getPlayerForInitials(-1, "ABC");
    // unknown initials are not searched again
    parsingService.parseScores(Instant.now(), OLD_RAW, game, players);
    verify(playerService, times(1)).getPlayerForInitials(-1, "DEF");

    // the next query sees changed players
    Score next = parsingService.parseScores(Instant.now(), NEW_RAW, game, new PlayerLookup(-1)).getFirst();
    assertNotSame(first.getFirst().getPlayer(), next.getPlayer());
  }
}
