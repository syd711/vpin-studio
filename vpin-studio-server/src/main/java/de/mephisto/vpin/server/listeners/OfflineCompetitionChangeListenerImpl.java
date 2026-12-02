package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.connectors.discord.DiscordMember;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.server.assets.AssetService;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionLifecycleService;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.discord.DiscordChannelMessageFactory;
import de.mephisto.vpin.server.discord.DiscordOfflineChannelMessageFactory;
import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.highscores.parsing.HighscoreParsingService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.preferences.PreferencesService;
import javafx.application.Platform;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.lang.invoke.MethodHandles;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

@Service
public class OfflineCompetitionChangeListenerImpl extends DefaultCompetitionChangeListener implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private CompetitionLifecycleService competitionLifecycleService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private DiscordService discordService;

  @Autowired
  private GameService gameService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private AssetService assetService;

  @Autowired
  private HighscoreBackupService highscoreBackupService;

  @Autowired
  private HighscoreParsingService highscoreParsingService;

  /**
   * Uploads the finished cards, so the network I/O doesn't run on the JavaFX thread. Package visible for tests.
   */
  Executor discordPublisher = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "Discord Competition Publisher");
    t.setDaemon(true);
    return t;
  });

  @Override
  public void competitionStarted(@NonNull Competition competition) {
    if (competition.getType().equals(CompetitionType.OFFLINE.name())) {
      try {
        Game game = gameService.getGame(competition.getGameId());
        if (game != null) {
          //a Discord problem must not prevent the highscore reset below
          try {
            postCompetitionStarted(competition, game);
          }
          catch (Exception e) {
            LOG.error("Failed to post the start of {} to Discord: {}", competition, e.getMessage(), e);
          }

          if (competition.isHighscoreReset()) {
            if (highscoreBackupService.backup(game) != null) {
              highscoreService.resetHighscore(game);
            }
          }
        }

        if (game != null && competition.getBadge() != null && competition.isActive()) {
          frontendStatusService.augmentWheel(game, competition.getBadge());
        }
      } catch (Exception e) {
        LOG.error("Error creating offline competition: {}", e.getMessage(), e);
      }
    }
  }

  private void postCompetitionStarted(@NonNull Competition competition, @NonNull Game game) {
    long serverId = competition.getDiscordServerId();
    long channelId = competition.getDiscordChannelId();
    DiscordMember bot = discordService.getBot();
    if (serverId <= 0 || channelId <= 0 || bot == null || !competition.isActive()) {
      return;
    }

    byte[] image = assetService.getCompetitionStartedCard(competition, game);
    String message = DiscordOfflineChannelMessageFactory.createOfflineCompetitionCreatedMessage(competition, game);
    String vPinName = (String) preferencesService.getPreferenceValue(PreferenceNames.SYSTEM_NAME, "My VPin");
    String subText = "This is an offline competition. Only players on \"" + vPinName + "\" can participate.";
    if (competition.isHighscoreReset()) {
      subText += "\nThe highscore of this table has been reset.";
    }
    else {
      subText += "\nThe highscore of this table has not been reset.";
      Optional<Highscore> hs = highscoreService.getHighscore(game, true, EventOrigin.USER_INITIATED);
      if (hs.isPresent() && !StringUtils.isEmpty(hs.get().getRaw())) {
        String raw = hs.get().getRaw();
        List<Score> scores = highscoreParsingService.parseScores(Instant.now(), raw, game, -1);
        String highscoreList = DiscordChannelMessageFactory.createHighscoreList(scores, -1);
        subText += "\nHere is the current highscore:\n\n" + highscoreList;
      }
    }
    discordService.sendMessage(serverId, channelId, message, image, competition.getName() + ".png", subText);
  }

  @Override
  public void competitionFinished(@NonNull Competition competition, @Nullable Player winner, @NonNull ScoreSummary scoreSummary) {
    if (competition.getType().equals(CompetitionType.OFFLINE.name())) {
      Game game = gameService.getGame(competition.getGameId());
      if (game != null) {
        runCheckedDeAugmentation(competitionService, gameService, frontendStatusService);

        long serverId = competition.getDiscordServerId();
        long channelId = competition.getDiscordChannelId();

        if (competition.getType().equals(CompetitionType.OFFLINE.name())) {
          DiscordMember bot = discordService.getBot();
          if (bot != null && serverId > 0 && channelId > 0) {
            boolean noWinner = scoreSummary.getScores().isEmpty();
            String message = DiscordOfflineChannelMessageFactory.createCompetitionFinishedMessage(competition, winner, game, scoreSummary);
            //check if a winner card should be generated
            if (noWinner) {
              discordService.sendMessage(serverId, channelId, message);
            }
            else {
              //the final results are the competition scores, not the raw highscore list which may contain older scores
              String highscoreList = DiscordChannelMessageFactory.createHighscoreList(scoreSummary.getScores(), -1);
              String imageMessage = "Here are the final results:\n" + highscoreList + "\nYou can duplicate the competition to continue it with another table or duration.";
              try {
                //the card is rendered on the JavaFX thread, the upload happens on the publisher thread
                Platform.runLater(() -> {
                  byte[] image = null;
                  try {
                    image = assetService.getCompetitionFinishedCard(competition, game, winner, scoreSummary);
                  }
                  catch (Exception e) {
                    LOG.warn("Failed to render the competition finished card, sending the results without it: {}", e.getMessage(), e);
                  }
                  byte[] card = image;
                  discordPublisher.execute(() -> {
                    if (card != null) {
                      discordService.sendMessage(serverId, channelId, message, card, competition.getName() + ".png", imageMessage);
                    }
                    else {
                      discordService.sendMessage(serverId, channelId, message + "\n\n" + imageMessage);
                    }
                  });
                });
              }
              catch (IllegalStateException e) {
                //the JavaFX toolkit is not running (e.g. on a headless server), send the results without the card
                LOG.warn("Failed to render the competition finished card, sending the results without it: {}", e.getMessage());
                discordPublisher.execute(() -> discordService.sendMessage(serverId, channelId, message + "\n\n" + imageMessage));
              }
            }
          }
          else {
            LOG.warn("Skipped finish notification for {}, invalid Discord configuration.", competition);
          }
        }
      }
    }
  }

  @Override
  public void competitionDeleted(@NonNull Competition competition) {
    if (competition.getType().equals(CompetitionType.OFFLINE.name())) {
      Game game = gameService.getGame(competition.getGameId());
      if (game != null) {
        runCheckedDeAugmentation(competitionService, gameService, frontendStatusService);

        long serverId = competition.getDiscordServerId();
        long channelId = competition.getDiscordChannelId();

        if (channelId > 0 && serverId > 0 && competition.isActive()) {
          String message = DiscordOfflineChannelMessageFactory.createCompetitionCancelledMessage(competition);
          discordService.sendMessage(serverId, channelId, message);
        }
      }
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    competitionLifecycleService.addCompetitionChangeListener(this);
  }
}
