package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.restclient.doftester.ServerEventType;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.discord.DiscordOfflineChannelMessageFactory;
import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreChangeEvent;
import de.mephisto.vpin.server.highscores.HighscoreChangeListener;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.parsing.HighscoreParsingService;
import de.mephisto.vpin.server.notifications.NotificationService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Posts new highscores to Discord: to the channel of an active offline competition of the table, otherwise to the
 * default highscore channel. The messages are sent on an own thread (in order), so Discord latency or rate limits
 * don't block the highscore processing.
 * <p>
 * Only scores that have been made by playing are posted, not the ones found after uploads, restored backups etc. Scores that
 * are known already from another table with the same highscore file are only posted for the competitions of the table.
 */
@Service
public class HighscoreChangeListenerImpl implements InitializingBean, HighscoreChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(HighscoreChangeListenerImpl.class);

  @Autowired
  private ApplicationEventPublisher eventPublisher;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private DiscordService discordService;

  @Autowired
  private HighscoreParsingService highscoreParsingService;

  @Autowired
  private NotificationService notificationService;

  /**
   * Package visible for tests.
   */
  Executor executor = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "Discord Highscore Publisher");
    t.setDaemon(true);
    return t;
  });

  @Override
  public void highscoreUpdated(@NonNull Game game, @NonNull Highscore highscore) {
    //no used for diff calculation
  }

  @Override
  public void highscoreChanged(@NonNull HighscoreChangeEvent event) {
    if (!event.getEventOrigin().isPlayRelated()) {
      LOG.info("Skipped discord highscore emitting, the score was not found by playing a table ({}).", event.getEventOrigin());
      SLOG.info("Skipped discord highscore emitting, the score was not found by playing a table (" + event.getEventOrigin() + ").");
      return;
    }
    if (event.isInitialScore() && !event.isFirstPlayedScore()) {
      LOG.info("Skipped discord highscore emitting, initial scores are ignored.");
      SLOG.info("Skipped discord highscore emitting, initial scores are ignored.");
      return;
    }

    if (!discordService.isEnabled()) {
      return;
    }

    executor.execute(() -> {
      try {
        publish(event);
      }
      catch (Exception e) {
        LOG.error("Failed to publish highscore to Discord: {}", e.getMessage(), e);
      }
    });
  }

  private void publish(@NonNull HighscoreChangeEvent event) {
    Game game = event.getGame();
    boolean published = false;

    //active offline competitions with a Discord channel get the update with the competition standings
    for (Competition competition : competitionService.getCompetitionForGame(game.getId())) {
      if (competition.getDiscordChannelId() > 0 && competition.isActive()
          && CompetitionType.OFFLINE.name().equals(competition.getType())) {
        ScoreSummary standings = competitionService.getCompetitionScore(competition.getId());
        //everything else is only news if it counts for the competition
        if ((event.isInitialScore() || event.isEventReplay())
            && standings.getScores().stream().noneMatch(score -> score.matches(event.getNewScore()))) {
          continue;
        }
        String message = DiscordOfflineChannelMessageFactory.createCompetitionHighscoreCreatedMessage(competition, event, standings.getScores());
        if (discordService.sendMessage(competition.getDiscordServerId(), competition.getDiscordChannelId(), message) > 0) {
          published = true;
        }
      }
    }

    //send the default message only if no competition update was sent
    if (!published) {
      if (event.isEventReplay()) {
        LOG.info("Skipped discord highscore emitting for {}, the score is known already.", game.getGameDisplayName());
        SLOG.info("Skipped discord highscore emitting for " + game.getGameDisplayName() + ", the score is known already.");
        return;
      }

      String raw = event.getNewRaw();
      if (StringUtils.isEmpty(raw)) {
        LOG.warn("Skipped discord highscore emitting, raw score is empty.");
        SLOG.warn("Skipped discord highscore emitting, raw score is empty.");
        return;
      }

      LOG.info("Sending discord default notification for: {}", game.getGameDisplayName());
      SLOG.info("Sending discord default notification for: " + game.getGameDisplayName());
      String message = DiscordOfflineChannelMessageFactory.createHighscoreCreatedMessage(highscoreParsingService, event, raw);
      published = discordService.sendDefaultHighscoreMessage(message) > 0;
    }

    if (published) {
      eventPublisher.publishEvent(new ServerEvent(ServerEventType.DISCORD_SCORE_POSTED, game));
      notificationService.discordHighscorePublished(event);
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    highscoreService.addHighscoreChangeListener(this);
  }
}
