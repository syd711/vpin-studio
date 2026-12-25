package de.mephisto.vpin.server.games;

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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GameServiceScoreResetTest {
  @Mock
  private GameCachingService gameCachingService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private HighscoreBackupService highscoreBackupService;

  @InjectMocks
  private GameService gameService;

  private MockedStatic<SystemService> systemService;
  private Game game;

  @BeforeEach
  void setUp() {
    systemService = mockStatic(SystemService.class);
    game = mock(Game.class);
    when(gameCachingService.getGame(1)).thenReturn(game);
    when(highscoreService.isScoresOnlyResetSupported(game)).thenReturn(true);
    when(highscoreService.resetScoresOnly(game)).thenReturn(true);
    when(highscoreBackupService.backup(game)).thenReturn(new File("backup"));
  }

  @AfterEach
  void tearDown() {
    systemService.close();
  }

  @Test
  void resetsScoresAfterBackup() {
    assertTrue(gameService.resetScoresOnly(1));

    verify(highscoreBackupService).backup(game);
    verify(highscoreService).resetScoresOnly(game);
  }

  @Test
  void doesNotReset_whileEmulatorIsRunning() {
    systemService.when(SystemService::isPinballEmulatorRunning).thenReturn(true);

    assertFalse(gameService.resetScoresOnly(1));

    verify(highscoreService, never()).resetScoresOnly(any());
  }

  @Test
  void doesNotReset_withoutBackup() {
    when(highscoreBackupService.backup(game)).thenReturn(null);

    assertFalse(gameService.resetScoresOnly(1));

    verify(highscoreService, never()).resetScoresOnly(any());
  }

  @Test
  void doesNotReset_unsupportedOrUnknownGames() {
    when(highscoreService.isScoresOnlyResetSupported(game)).thenReturn(false);

    assertFalse(gameService.resetScoresOnly(1));
    assertFalse(gameService.resetScoresOnly(2));

    verifyNoInteractions(highscoreBackupService);
  }
}
