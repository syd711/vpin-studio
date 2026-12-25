package de.mephisto.vpin.server.competitions;

import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CompetitionHighscoreResetterTest {

  @Mock
  private HighscoreBackupService highscoreBackupService;
  @Mock
  private HighscoreService highscoreService;

  @Mock
  private de.mephisto.vpin.server.frontend.FrontendStatusService frontendStatusService;

  @InjectMocks
  private CompetitionHighscoreResetter resetter;

  private MockedStatic<SystemService> systemService;
  private Game game;

  @BeforeEach
  void setUp() {
    systemService = mockStatic(SystemService.class);
    systemService.when(SystemService::isPinballEmulatorRunning).thenReturn(false);
    game = mock(Game.class);
    lenient().when(game.getId()).thenReturn(42);
  }

  @AfterEach
  void tearDown() {
    systemService.close();
  }

  private Competition competition(boolean reset, boolean done) {
    Competition competition = new Competition();
    competition.setHighscoreReset(reset);
    competition.setHighscoreResetDone(done);
    return competition;
  }

  @Test
  void resetsNewlyMatchedTable() {
    when(highscoreBackupService.backup(game)).thenReturn(new File("backup"));
    Competition competition = competition(true, false);

    assertTrue(resetter.applyResetOnce(competition, game, -1));

    verify(highscoreService).resetHighscore(game);
    assertTrue(competition.isHighscoreResetDone());
  }

  @Test
  void resetsAllCopies() {
    Game copy = mock(Game.class);
    when(highscoreBackupService.backup(any())).thenReturn(new File("backup"));

    assertTrue(resetter.applyResetOnce(competition(true, false), game, java.util.List.of(game, copy), -1));

    verify(highscoreService).resetHighscore(game);
    verify(highscoreService).resetHighscore(copy);
  }

  @Test
  void postponesReset_whileTableExitIsProcessed() {
    when(frontendStatusService.isTableExitInProgress()).thenReturn(true);
    Competition competition = competition(true, false);

    assertFalse(resetter.applyResetOnce(competition, game, -1));

    verifyNoInteractions(highscoreService);
    assertFalse(competition.isHighscoreResetDone());
  }

  @Test
  void doesNotResetTwice() {
    Competition competition = competition(true, true);

    assertTrue(resetter.applyResetOnce(competition, game, -1));

    verifyNoInteractions(highscoreService, highscoreBackupService);
  }

  @Test
  void legacyCompetitionOnSameTableIsOnlyMarkedAsDone() {
    Competition competition = competition(true, false);

    assertTrue(resetter.applyResetOnce(competition, game, 42));

    verifyNoInteractions(highscoreService, highscoreBackupService);
    assertTrue(competition.isHighscoreResetDone());
  }

  @Test
  void doesNotResetWithoutBackup() {
    when(highscoreBackupService.backup(game)).thenReturn(null);
    Competition competition = competition(true, false);

    assertTrue(resetter.applyResetOnce(competition, game, -1));

    verify(highscoreService, never()).resetHighscore(any());
  }

  @Test
  void postponesResetWhileEmulatorIsRunning() {
    systemService.when(SystemService::isPinballEmulatorRunning).thenReturn(true);
    Competition competition = competition(true, false);

    assertFalse(resetter.applyResetOnce(competition, game, -1));

    verifyNoInteractions(highscoreService, highscoreBackupService);
    assertFalse(competition.isHighscoreResetDone());
  }

  @Test
  void competitionWithoutResetIsMarkedAsDone() {
    Competition competition = competition(false, false);

    assertTrue(resetter.applyResetOnce(competition, game, -1));

    verifyNoInteractions(highscoreService, highscoreBackupService);
    assertTrue(competition.isHighscoreResetDone());
  }
}
