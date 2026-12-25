package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.server.competitions.iscored.IScoredTagService;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.iscored.IScoredResetState;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionHighscoreResetter;
import de.mephisto.vpin.server.competitions.CompetitionLifecycleService;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.io.File;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class IScoredCompetitionChangeListenerImplTest {
  private static final String KEY = IScoredResetState.toKey("room", "vps", "v1");

  @Mock
  private CompetitionLifecycleService competitionLifecycleService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private GameService gameService;
  @Mock
  private HighscoreBackupService highscoreBackupService;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private CompetitionService competitionService;
  @Mock
  private CompetitionHighscoreResetter highscoreResetter;
  @Mock
  private IScoredTagService iScoredTagService;
  @Mock
  private ThreadPoolTaskScheduler scheduler;

  @InjectMocks
  private IScoredCompetitionChangeListenerImpl listener;

  private final IScoredResetState state = new IScoredResetState();
  private final Game game = mock(Game.class);
  private Competition competition;

  @BeforeEach
  void setUp() {
    competition = new Competition();
    competition.setType(CompetitionType.ISCORED.name());
    competition.setHighscoreReset(true);
    competition.setUrl("room");
    competition.setVpsTableId("vps");
    competition.setVpsTableVersionId("v1");
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_RESET_STATE, IScoredResetState.class)).thenReturn(state);
    when(gameService.getVpxAndFpGamesByVpsTableId("vps", "v1")).thenReturn(List.of(game));
    when(highscoreBackupService.backup(game)).thenReturn(new File("backup"));
    doReturn(mock(java.util.concurrent.ScheduledFuture.class)).when(scheduler)
        .scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class));
  }

  @Test
  void resetsRightAway() {
    listener.competitionCreated(competition);

    verify(highscoreService).resetHighscore(game);
    assertEquals(List.of(KEY), state.getResetKeys());
  }

  @Test
  void postponesReset_whileTableIsPlayed() {
    when(highscoreResetter.isResetBlocked()).thenReturn(true);
    listener.competitionCreated(competition);
    listener.rememberExistingResets(List.of(competition));

    verify(highscoreService, never()).resetHighscore(any());
    verify(scheduler).scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class));
    assertEquals(List.of(KEY), state.getPendingKeys());
    assertTrue(state.getResetKeys().isEmpty());

    when(competitionService.getIScoredSubscriptions()).thenReturn(List.of(competition));
    listener.applyPendingResets();
    verify(highscoreService, never()).resetHighscore(any());

    when(highscoreResetter.isResetBlocked()).thenReturn(false);
    listener.applyPendingResets();
    listener.applyPendingResets();
    verify(highscoreService, times(1)).resetHighscore(game);
    assertTrue(state.getPendingKeys().isEmpty());
    assertEquals(List.of(KEY), state.getResetKeys());
  }

  @Test
  void dropsPostponedReset_ofDeletedSubscription() {
    state.getPendingKeys().add(KEY);
    when(competitionService.getIScoredSubscriptions()).thenReturn(List.of());

    listener.applyPendingResets();

    verify(highscoreService, never()).resetHighscore(any());
    assertTrue(state.getPendingKeys().isEmpty());
  }

  @Test
  void skipsReset_whileOtherGameRoomHasTheTable() {
    Competition other = new Competition();
    other.setUrl("room2");
    other.setVpsTableId("vps");
    when(competitionService.getIScoredSubscriptions()).thenReturn(List.of(competition, other));

    listener.competitionCreated(competition);

    verify(highscoreService, never()).resetHighscore(any());
    assertEquals(List.of(KEY), state.getResetKeys());
  }

  @Test
  void skipsReset_whenAllVersionsHaveBeenReset() {
    state.getResetKeys().add(IScoredResetState.toKey("room", "vps", null));

    listener.competitionCreated(competition);

    verify(highscoreService, never()).resetHighscore(any());
  }

  @Test
  void removesTagsOfAllCopies_onDelete() {
    Game copy = mock(Game.class);
    when(gameService.getVpxAndFpGamesByVpsTableId("vps", "v1")).thenReturn(List.of(game, copy));

    listener.competitionDeleted(competition);

    verify(iScoredTagService).removeTags(competition, game);
    verify(iScoredTagService).removeTags(competition, copy);
  }
}
