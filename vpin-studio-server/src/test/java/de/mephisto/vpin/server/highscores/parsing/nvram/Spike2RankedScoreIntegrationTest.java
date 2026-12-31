package de.mephisto.vpin.server.highscores.parsing.nvram;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.system.ScoringDB;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreRepository;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.highscores.parsing.HighscoreParsingService;
import de.mephisto.vpin.server.highscores.parsing.ScoreListFactory;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.system.SystemService;
import net.nvrams.mapping.NVRamScore;
import net.nvrams.mapping.spike.SpikeParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class Spike2RankedScoreIntegrationTest {
  private static final Path FIXTURES = Path.of("src/test/resources/nvrams");
  private static final Instant SCAN = Instant.parse("2026-12-29T12:00:00Z");

  @Mock
  private SystemService systemService;
  @Mock
  private PlayerService playerService;
  @Mock
  private ActivePlayerService activePlayerService;
  @Mock
  private HighscoreRepository highscoreRepository;
  @InjectMocks
  private HighscoreParsingService highscoreParsingService;

  @BeforeAll
  static void registerParsers() throws Exception {
    SystemService.RESOURCES = "../resources/";
    new NvRamParsingConfiguration().afterPropertiesSet();
  }

  private static Game game(String rom) {
    Game game = new Game();
    game.setRom(rom);
    game.setGameDisplayName("Synthetic " + rom);
    game.setHighscoreType(HighscoreType.NVRam);
    GameEmulator emulator = new GameEmulator();
    emulator.setType(EmulatorType.VisualPinball);
    game.setEmulator(emulator);
    return game;
  }

  @Test
  void existingRegistrationSupportsExactSpike2Roms() {
    for (String rom : List.of("aiq_112h", "beatles_129h", "bm66_114h", "ehoh_113h", "godzilla_117",
        "gotg_115", "iron_118h", "jpark_116h", "kkong_103h", "mando_145h", "mtlr_105h",
        "munsters_128", "rush_119h", "swars_131h")) {
      assertTrue(RamOutputToScoreTextConverter.isSupportedRom(rom), rom);
    }
    assertFalse(new SpikeParser().isSupportedRom("gotg_115h"));
    assertTrue(RamOutputToScoreTextConverter.isSupportedRom("gbust_117"));
  }

  @Test
  void normalStudioRawAndScoreListContainOnlyFiveRanks(@TempDir Path dir) throws Exception {
    Game game = game("aiq_112h");
    Path nv = Files.copy(FIXTURES.resolve("spike2-synthetic-aiq.nv"), dir.resolve("aiq_112h.nv"));
    String raw = RamOutputToScoreTextConverter.convertRamTextToMachineReadable(game, nv.toFile());
    assertNotNull(raw);
    assertTrue(raw.contains("GRAND CHAMPION"));
    assertTrue(raw.contains("HIGHEST SCORES"));
    List<Score> scores = ScoreListFactory.create(raw, SCAN, game, ScoringDB.load(), true);
    assertEquals(5, scores.size());
    assertEquals(5000002L, scores.getFirst().getScore());
    assertEquals("A B", scores.getFirst().getPlayerInitials());
  }

  @Test
  void resolvedGuardiansRomUsesActualFile(@TempDir Path dir) throws Exception {
    Game game = game("gotg_115");
    game.setScannedRom("gotg_115h");
    Path nv = Files.copy(FIXTURES.resolve("spike2-synthetic-guardians.nv"), dir.resolve("gotg_115.nv"));
    String raw = RamOutputToScoreTextConverter.convertRamTextToMachineReadable(game, nv.toFile());
    assertNotNull(raw);
    List<Score> scores = ScoreListFactory.create(raw, SCAN, game, ScoringDB.load(), true);
    assertEquals(5, scores.size());
    assertEquals(5000002L, scores.getFirst().getScore());
  }

  @Test
  void resetScoresAreEmptyRanksNotPlayerScores(@TempDir Path dir) throws Exception {
    Game game = game("aiq_112h");
    Path nv = Files.copy(FIXTURES.resolve("spike2-synthetic-aiq.zero.nv"), dir.resolve("aiq_112h.nv"));
    String raw = RamOutputToScoreTextConverter.convertRamTextToMachineReadable(game, nv.toFile());
    assertNotNull(raw);

    // The library still exposes the retained initials, as does the save file.
    List<NVRamScore> ranks = new SpikeParser().parseNvRam(game.getRom(), nv.toFile(), Locale.ROOT, false);
    assertEquals(5, ranks.size());
    assertEquals("A B", ranks.getFirst().getInitials());
    assertTrue(ranks.stream().allMatch(rank -> rank.getScore() == 0));

    // No player is resolved or credited for those zero values, even on a scan after a game.
    when(systemService.getScoringDatabase()).thenReturn(ScoringDB.load());
    List<Score> scores = highscoreParsingService.parseScores(SCAN, raw, game, -1);
    assertEquals(5, scores.size());
    for (int i = 0; i < scores.size(); i++) {
      Score score = scores.get(i);
      assertEquals(i + 1, score.getPosition());
      assertEquals(0L, score.getScore());
      assertEquals("???", score.getPlayerInitials());
      assertNull(score.getPlayer());
      assertTrue(score.isSkipped());
    }
    assertNull(highscoreParsingService.recordAnonymousScores(new Highscore(), nv.toString(), null, raw, game,
        EventOrigin.TABLE_EXIT_EVENT));
    verifyNoInteractions(playerService, activePlayerService, highscoreRepository);

    // Studio's initial history contains duplicate anonymous zero rows. They must remain five slots.
    String initialRaw = "HIGHEST SCORES\n#1 ???   0\n#2 ???   0\n#3 ???   0\n#4 ???   0\n#5 ???   0";
    ScoringDB scoringDB = ScoringDB.load();
    List<Score> initial = ScoreListFactory.create(initialRaw, SCAN, game, scoringDB);
    assertEquals(5, initial.size());
    HighscoreService service = new HighscoreService();
    assertTrue(service.calculateChangedPositions(game.getGameDisplayName(), initial, scores).isEmpty());

    // A subsequent real score, then another in rank two, still creates the correct changes.
    String firstRaw = "GRAND CHAMPION\nBRT   123456\n\nHIGHEST SCORES\n#1 ABC   0\n#2 ABC   0\n#3 ABC   0\n#4 ABC   0";
    Player player = new Player();
    player.setInitials("BRT");
    when(playerService.getPlayerForInitials(-1, "BRT")).thenReturn(player);
    List<Score> first = highscoreParsingService.parseScores(SCAN, firstRaw, game, -1);
    assertEquals(5, first.size());
    assertEquals("BRT", first.getFirst().getPlayerInitials());
    assertSame(player, first.getFirst().getPlayer());
    verify(playerService).getPlayerForInitials(-1, "BRT");
    assertEquals(List.of(1), service.calculateChangedPositions(game.getGameDisplayName(), scores, first));
    List<Score> second = ScoreListFactory.create(firstRaw.replace("#1 ABC   0", "#1 DEF   65432"),
        SCAN, game, scoringDB);
    assertEquals(5, second.size());
    assertEquals(List.of(2), service.calculateChangedPositions(game.getGameDisplayName(), first, second));

    // Existing non-SPIKE-2 duplicate filtering is not changed.
    Game other = game("unmapped_rom");
    assertEquals(1, ScoreListFactory.create(initialRaw, SCAN, other, scoringDB).size());
  }
}
