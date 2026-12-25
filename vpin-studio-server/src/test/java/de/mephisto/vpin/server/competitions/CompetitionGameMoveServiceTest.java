package de.mephisto.vpin.server.competitions;

import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreRepository;
import de.mephisto.vpin.server.highscores.HighscoreVersion;
import de.mephisto.vpin.server.highscores.HighscoreVersionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CompetitionGameMoveServiceTest {
  private static final String OFFLINE = "vps://competition/offline/local/1";
  private static final String ISCORED = "vps://competition/iscored/remote/2";
  private static final String WEEKLY = "vps://competition/weekly/remote/3";

  @Mock
  private CompetitionsRepository competitionsRepository;
  @Mock
  private CompetitionService competitionService;
  @Mock
  private HighscoreRepository highscoreRepository;
  @Mock
  private HighscoreVersionRepository highscoreVersionRepository;
  @Mock
  private FrontendStatusService frontendStatusService;

  @InjectMocks
  private CompetitionGameMoveService service;

  @Test
  void move_keepsAllIds() {
    assertEquals(WEEKLY + "," + OFFLINE + "," + ISCORED,
        CompetitionGameMoveService.resolveTourneyId(OFFLINE + "," + ISCORED + "," + WEEKLY, WEEKLY, true));
  }

  @Test
  void copy_keepsIScoredIdsOnly() {
    assertEquals(ISCORED, CompetitionGameMoveService.resolveTourneyId(OFFLINE + "," + ISCORED + "," + WEEKLY, null, false));
    assertEquals("", CompetitionGameMoveService.resolveTourneyId(OFFLINE, null, false));
    assertEquals(OFFLINE, CompetitionGameMoveService.resolveTourneyId(null, OFFLINE, false));
    assertNull(CompetitionGameMoveService.resolveTourneyId(null, null, true));
  }

  @Test
  void copy_keepsIdsOfOtherTools() {
    assertEquals("my-id", CompetitionGameMoveService.resolveTourneyId("my-id", null, false));
  }

  @Test
  void reassign_movesCompetitionsAndScores() {
    Competition competition = new Competition();
    competition.setGameId(1);
    when(competitionsRepository.findByGameId(1)).thenReturn(List.of(competition));
    Highscore old = new Highscore();
    old.setId(10L);
    old.setGameId(1);
    old.setFilename("old.nv");
    Highscore scanned = new Highscore();
    scanned.setId(20L);
    scanned.setGameId(2);
    scanned.setFilename("new.nv");
    when(highscoreRepository.findByGameId(1)).thenReturn(Optional.of(old));
    when(highscoreRepository.findByGameId(2)).thenReturn(Optional.of(scanned));
    HighscoreVersion version = new HighscoreVersion();
    version.setGameId(1);
    when(highscoreVersionRepository.findByGameIdOrderByCreatedAtDesc(2)).thenReturn(List.of());
    when(highscoreVersionRepository.findByGameIdOrderByCreatedAtDesc(1)).thenReturn(List.of(version));

    service.reassign(1, 2);

    assertEquals(2, competition.getGameId());
    assertEquals(2, old.getGameId());
    assertEquals("new.nv", old.getFilename());
    assertEquals(2, version.getGameId());
    verify(highscoreRepository).deleteById(20L);
    verify(competitionsRepository).saveAndFlush(competition);
  }

  @Test
  void reassign_keepsScannedScores_ifTheOriginalHasNone() {
    when(competitionsRepository.findByGameId(1)).thenReturn(List.of());
    when(highscoreRepository.findByGameId(1)).thenReturn(Optional.empty());

    service.reassign(1, 2);

    verify(highscoreRepository, never()).deleteById(any());
    verify(highscoreVersionRepository, never()).findByGameIdOrderByCreatedAtDesc(anyInt());
  }
}
