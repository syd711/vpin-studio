package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreChangeEvent;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.highscores.parsing.HighscoreParsingService;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.players.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.springframework.context.ApplicationEventPublisher;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class HighscoreChangeListenerImplTest {

  @Mock
  private HighscoreService highscoreService;
  @Mock
  private CompetitionService competitionService;
  @Mock
  private DiscordService discordService;
  @Mock
  private HighscoreParsingService highscoreParsingService;
  @Mock
  private NotificationService notificationService;

  @Mock
  private ApplicationEventPublisher eventPublisher;

  @InjectMocks
  private HighscoreChangeListenerImpl listener;

  @BeforeEach
  void setUp() {
    // publish synchronously
    listener.executor = Runnable::run;
  }

  // --- afterPropertiesSet ---

  @Test
  void afterPropertiesSet_registersListenerWithHighscoreService() throws Exception {
    listener.afterPropertiesSet();

    verify(highscoreService).addHighscoreChangeListener(listener);
  }

  // --- highscoreUpdated ---

  @Test
  void highscoreUpdated_isNoOp() {
    Game game = mock(Game.class);
    Highscore highscore = mock(Highscore.class);

    listener.highscoreUpdated(game, highscore);

    verifyNoInteractions(competitionService, discordService);
  }

  // --- highscoreChanged ---

  @Test
  void highscoreChanged_postsNothing_whenInitialScore() {
    listener.highscoreChanged(buildEvent(true, false, "SCORES"));

    verifyNoInteractions(discordService, competitionService);
  }

  @Test
  void highscoreChanged_postsNothing_whenEventReplay() {
    when(discordService.isEnabled()).thenReturn(true);

    listener.highscoreChanged(buildEvent(false, true, "SCORES"));

    verify(discordService, never()).sendDefaultHighscoreMessage(any());
    verifyNoInteractions(notificationService);
  }

  @Test
  void highscoreChanged_postsNothing_whenDiscordIsDisabled() {
    when(discordService.isEnabled()).thenReturn(false);

    listener.highscoreChanged(buildEvent(false, false, "SCORES"));

    verify(discordService, never()).sendDefaultHighscoreMessage(any());
    verifyNoInteractions(competitionService);
  }

  @Test
  void highscoreChanged_skipsDefaultMessage_whenRawIsEmpty() {
    when(discordService.isEnabled()).thenReturn(true);
    when(competitionService.getCompetitionForGame(anyInt())).thenReturn(Collections.emptyList());

    listener.highscoreChanged(buildEvent(false, false, ""));

    verify(discordService, never()).sendDefaultHighscoreMessage(any());
    verifyNoInteractions(notificationService);
  }

  @Test
  void highscoreChanged_sendsDefaultMessageAndNotification_whenNoCompetition() {
    when(discordService.isEnabled()).thenReturn(true);
    when(competitionService.getCompetitionForGame(anyInt())).thenReturn(Collections.emptyList());
    when(discordService.sendDefaultHighscoreMessage(anyString())).thenReturn(1L);
    HighscoreChangeEvent event = buildEvent(false, false, "SCORES");

    listener.highscoreChanged(event);

    verify(discordService).sendDefaultHighscoreMessage(anyString());
    verify(notificationService).discordHighscorePublished(event);
  }

  @Test
  void highscoreChanged_showsNoNotification_whenSendingFailed() {
    when(discordService.isEnabled()).thenReturn(true);
    when(competitionService.getCompetitionForGame(anyInt())).thenReturn(Collections.emptyList());
    when(discordService.sendDefaultHighscoreMessage(anyString())).thenReturn(-1L);

    listener.highscoreChanged(buildEvent(false, false, "SCORES"));

    verifyNoInteractions(notificationService);
  }

  @Test
  void highscoreChanged_postsCompetitionStandingsOnly_forActiveOfflineCompetition() {
    when(discordService.isEnabled()).thenReturn(true);
    Competition competition = mock(Competition.class);
    when(competition.getId()).thenReturn(7L);
    when(competition.getType()).thenReturn(CompetitionType.OFFLINE.name());
    when(competition.isActive()).thenReturn(true);
    when(competition.getDiscordServerId()).thenReturn(10L);
    when(competition.getDiscordChannelId()).thenReturn(20L);
    when(competition.getName()).thenReturn("Weekly");
    when(competitionService.getCompetitionForGame(anyInt())).thenReturn(List.of(competition));
    ScoreSummary standings = mock(ScoreSummary.class);
    when(standings.getScores()).thenReturn(List.of());
    when(competitionService.getCompetitionScore(7L)).thenReturn(standings);
    when(discordService.sendMessage(eq(10L), eq(20L), anyString())).thenReturn(5L);

    listener.highscoreChanged(buildEvent(false, false, "SCORES"));

    verify(discordService).sendMessage(eq(10L), eq(20L), contains("Competition: \"Weekly\""));
    verify(discordService, never()).sendDefaultHighscoreMessage(any());
  }

  @Test
  void highscoreChanged_postsNothing_whenScoreWasNotPlayed() {
    listener.highscoreChanged(buildEvent(false, false, "SCORES", null, EventOrigin.USER_INITIATED));

    verifyNoInteractions(discordService, competitionService);
  }

  @Test
  void highscoreChanged_postsFirstScoreOfKnownPlayer_afterGame() {
    when(discordService.isEnabled()).thenReturn(true);
    when(discordService.sendDefaultHighscoreMessage(anyString())).thenReturn(1L);

    listener.highscoreChanged(buildEvent(true, false, "SCORES", new Player(), EventOrigin.TABLE_EXIT_EVENT));
    listener.highscoreChanged(buildEvent(true, false, "SCORES", new Player(), EventOrigin.TABLE_LAUNCH_EVENT));

    verify(discordService, times(1)).sendDefaultHighscoreMessage(anyString());
  }

  @Test
  void highscoreChanged_postsKnownScoreOnlyForCompetition_ifItCounts() {
    when(discordService.isEnabled()).thenReturn(true);
    Competition competition = mock(Competition.class);
    when(competition.getId()).thenReturn(7L);
    when(competition.getType()).thenReturn(CompetitionType.OFFLINE.name());
    when(competition.isActive()).thenReturn(true);
    when(competition.getDiscordServerId()).thenReturn(10L);
    when(competition.getDiscordChannelId()).thenReturn(20L);
    when(competitionService.getCompetitionForGame(anyInt())).thenReturn(List.of(competition));
    HighscoreChangeEvent event = buildEvent(false, true, "SCORES");
    when(competitionService.getCompetitionScore(7L)).thenReturn(
        new ScoreSummary(List.of(), null, null), new ScoreSummary(List.of(event.getNewScore()), null, null));

    listener.highscoreChanged(event);
    verify(discordService, never()).sendMessage(anyLong(), anyLong(), anyString());

    listener.highscoreChanged(event);
    verify(discordService).sendMessage(eq(10L), eq(20L), anyString());
    verify(discordService, never()).sendDefaultHighscoreMessage(any());
  }

  // --- helpers ---

  private HighscoreChangeEvent buildEvent(boolean initialScore, boolean eventReplay, String raw) {
    return buildEvent(initialScore, eventReplay, raw, null, EventOrigin.TABLE_EXIT_EVENT);
  }

  private HighscoreChangeEvent buildEvent(boolean initialScore, boolean eventReplay, String raw, Player player, EventOrigin origin) {
    Game game = mock(Game.class);
    lenient().when(game.getId()).thenReturn(1);
    lenient().when(game.getGameDisplayName()).thenReturn("Table");
    Score newScore = new Score(Instant.now(), 1, "AAA", player, "raw", 1000000L, 1);
    Score oldScore = new Score(Instant.now(), 1, "???", null, "raw", 0L, 2);
    HighscoreChangeEvent event = new HighscoreChangeEvent(game, oldScore, newScore, raw, 1, initialScore, origin);
    event.setEventReplay(eventReplay);
    return event;
  }
}
