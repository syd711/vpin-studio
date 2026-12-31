package de.mephisto.vpin.server.highscores;

import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.highscores.NVRamList;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.parsing.HighscoreParsingService;
import de.mephisto.vpin.server.highscores.parsing.PlayerLookup;
import de.mephisto.vpin.server.nvrams.NVRamService;
import de.mephisto.vpin.server.players.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HighscoreServiceResetTest {
  private static final Instant SCAN = Instant.parse("2026-12-25T10:00:00Z");

  @TempDir
  File folder;

  @Mock
  private HighscoreRepository highscoreRepository;
  @Mock
  private HighscoreVersionRepository highscoreVersionRepository;
  @Mock
  private HighscoreParsingService highscoreParser;
  @Mock
  private HighscoreResolver highscoreResolver;
  @Mock
  private NVRamService nvRamService;
  @Mock
  private GameService gameService;

  @InjectMocks
  private HighscoreService highscoreService;

  private Game game(int id, HighscoreType type) {
    Game game = mock(Game.class);
    when(game.getId()).thenReturn(id);
    when(game.getRom()).thenReturn("rom");
    when(game.getHighscoreType()).thenReturn(type);
    return game;
  }

  private File file(String name) throws IOException {
    File file = new File(folder, name);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), name);
    return file;
  }

  @Test
  void reset_removesBothNvRamFiles() throws IOException {
    when(nvRamService.getResettedNVRams()).thenReturn(new NVRamList());
    Game game = game(1, HighscoreType.NVRam);
    File table = file("table/rom.nv");
    File shared = file("shared/rom.nv");
    when(highscoreResolver.getNvRamFile(game)).thenReturn(table);
    when(highscoreResolver.getNvRamFiles(game)).thenReturn(List.of(shared));

    highscoreService.resetHighscore(game);

    assertFalse(table.exists());
    assertFalse(shared.exists());
    assertTrue(new File(folder, "shared/rom.nv.bak").exists());
  }

  @Test
  void reset_keepsNvRamFileOfOtherTable() throws IOException {
    highscoreService.setGameService(gameService);
    when(nvRamService.getResettedNVRams()).thenReturn(new NVRamList());
    Game game = game(1, HighscoreType.NVRam);
    Game other = game(2, HighscoreType.NVRam);
    File table = file("table/rom.nv");
    File shared = file("shared/rom.nv");
    when(highscoreResolver.getNvRamFile(game)).thenReturn(table);
    when(highscoreResolver.getNvRamFile(other)).thenReturn(shared);
    when(highscoreResolver.getNvRamFiles(game)).thenReturn(List.of(shared));
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, other));

    highscoreService.resetHighscore(game);

    assertFalse(table.exists());
    assertTrue(shared.exists());
  }

  @Test
  void reset_deletesFpRam() throws IOException {
    when(nvRamService.getResettedNVRams()).thenReturn(new NVRamList());
    Game game = game(1, HighscoreType.FPRam);
    File fpRam = file("table.fpRAM");
    when(highscoreResolver.getFpRamFile(game)).thenReturn(fpRam);

    highscoreService.resetHighscore(game);

    assertFalse(fpRam.exists());
  }

  @Test
  void resetScoresOnly_keepsNvRamFilesAndDeletesHistory() throws IOException {
    Game game = game(1, HighscoreType.NVRam);
    File nvRam = file("table/rom.nv");
    when(highscoreResolver.getNvRamFile(game)).thenReturn(nvRam);
    when(nvRamService.isScoresOnlyResetSupported(nvRam)).thenReturn(true);
    when(nvRamService.resetScoresOnly(nvRam)).thenReturn(true);
    Highscore highscore = mock(Highscore.class);
    when(highscore.getId()).thenReturn(5L);
    when(highscoreRepository.findByGameId(1)).thenReturn(Optional.of(highscore));

    assertTrue(highscoreService.resetScoresOnly(game));

    assertTrue(nvRam.exists());
    verify(highscoreRepository).deleteById(5L);
    verify(nvRamService, never()).copyResettedNvRam(any());
  }

  @Test
  void resetScoresOnly_keepsHistory_whenResetFails() throws IOException {
    Game game = game(1, HighscoreType.NVRam);
    File nvRam = file("table/rom.nv");
    when(highscoreResolver.getNvRamFile(game)).thenReturn(nvRam);
    when(nvRamService.isScoresOnlyResetSupported(nvRam)).thenReturn(true);

    assertFalse(highscoreService.resetScoresOnly(game));

    verify(highscoreRepository, never()).deleteById(any());
  }

  @Test
  void resetScoresOnly_isOnlySupportedForNvRams() {
    assertFalse(highscoreService.isScoresOnlyResetSupported(game(1, HighscoreType.EM)));
    assertFalse(highscoreService.resetScoresOnly(game(1, HighscoreType.VPReg)));
  }

  private static HighscoreVersion version(int position, String oldRaw, String newRaw) {
    HighscoreVersion version = new HighscoreVersion();
    version.setChangedPosition(position);
    version.setOldRaw(oldRaw);
    version.setNewRaw(newRaw);
    version.setCreatedAt(SCAN);
    return version;
  }

  private List<Score> datedScores(int initialPosition, boolean skipInitialScores) {
    Game game = game(1, HighscoreType.NVRam);
    Highscore highscore = new Highscore();
    highscore.setGameId(1);
    highscore.setRaw("raw");
    highscore.setCreatedAt(SCAN);
    when(highscoreRepository.findByGameId(1)).thenReturn(Optional.of(highscore));
    when(highscoreVersionRepository.findByGameIdOrderByCreatedAtDesc(1)).thenReturn(List.of(
        version(2, "empty", "raw"), version(1, "empty", "raw"), version(initialPosition, null, "empty")));
    when(highscoreParser.parseScores(any(), eq("raw"), any(), any(PlayerLookup.class))).thenAnswer(i -> new ArrayList<>(List.of(
        new Score(SCAN, 1, "BRE", null, "", 5000, 1), new Score(SCAN, 1, "MFA", mock(Player.class), "", 4000, 2))));
    ScoreSummary summary = highscoreService.getScoreSummaryWithDates(-1, game, skipInitialScores);
    assertEquals(2, summary.getScores().size());
    return summary.getScores();
  }

  @Test
  void initialScan_afterGame_onlyDatesKnownPlayers() {
    List<Score> scores = datedScores(HighscoreVersion.INITIAL_VERSION, true);
    assertNull(scores.get(0).getCreatedAt());
    assertEquals(SCAN, scores.get(1).getCreatedAt());
  }

  @Test
  void initialScan_ofExistingScores_hasNoDates() {
    List<Score> scores = datedScores(HighscoreVersion.INITIAL_VERSION_EXISTING_SCORES, true);
    assertNull(scores.get(0).getCreatedAt());
    assertNull(scores.get(1).getCreatedAt());
  }

  @Test
  void initialScan_keepsDatesForCards() {
    List<Score> scores = datedScores(HighscoreVersion.INITIAL_VERSION_EXISTING_SCORES, false);
    assertEquals(SCAN, scores.get(0).getCreatedAt());
    assertEquals(SCAN, scores.get(1).getCreatedAt());
  }

  private static final Instant GAME = SCAN.plusSeconds(365 * 24 * 3600L);

  /**
   * The table was scanned a year before the game, the file has the best score at the second position.
   */
  private Game unsortedScores(boolean versionOfGame) {
    Game game = game(1, HighscoreType.NVRam);
    Highscore highscore = new Highscore();
    highscore.setGameId(1);
    highscore.setRaw("new");
    highscore.setCreatedAt(SCAN);
    highscore.setLastModified(GAME);
    when(highscoreRepository.findByGameId(1)).thenReturn(Optional.of(highscore));
    HighscoreVersion gameVersion = version(2, "old", "new");
    gameVersion.setCreatedAt(GAME);
    List<HighscoreVersion> versions = new ArrayList<>(List.of(version(1, "empty", "old"), version(HighscoreVersion.INITIAL_VERSION, null, "empty")));
    if (versionOfGame) {
      versions.addFirst(gameVersion);
    }
    when(highscoreVersionRepository.findByGameIdOrderByCreatedAtDesc(1)).thenReturn(versions);
    when(highscoreParser.parseScores(any(), eq("old"), any(), any(PlayerLookup.class))).thenAnswer(i -> new ArrayList<>(List.of(
        new Score(SCAN, 1, "MFA", mock(Player.class), "", 4000, 1))));
    when(highscoreParser.parseScores(any(), eq("new"), any(), any(PlayerLookup.class))).thenAnswer(i -> new ArrayList<>(List.of(
        new Score(SCAN, 1, "MFA", mock(Player.class), "", 4000, 1), new Score(SCAN, 1, "MFA", mock(Player.class), "", 5000, 2))));
    return game;
  }

  @Test
  void unsortedScores_haveTheDateOfTheirGame() {
    List<Score> scores = highscoreService.getScoreSummaryWithDates(-1, unsortedScores(true), true).getScores();
    assertEquals(5000, scores.get(0).getScore());
    assertEquals(GAME, scores.get(0).getCreatedAt());
    assertEquals(4000, scores.get(1).getScore());
    assertEquals(SCAN, scores.get(1).getCreatedAt());
  }

  @Test
  void estimatedDate_ofScoreWithoutVersion_isNotTheFirstScan() {
    Game game = unsortedScores(false);
    Score score = highscoreService.getScoreSummaryWithDates(-1, game, true).getScores().getFirst();
    assertEquals(5000, score.getScore());
    assertNull(score.getCreatedAt());
    assertEquals(GAME, highscoreService.getEstimatedScoreDate(-1, game, score));
  }

  @Test
  void estimatedDate_ofExistingScore_isTheFirstScan() {
    Game game = unsortedScores(true);
    assertEquals(SCAN, highscoreService.getEstimatedScoreDate(-1, game, new Score(null, 1, "MFA", null, "", 4000, 1)));
  }
}
