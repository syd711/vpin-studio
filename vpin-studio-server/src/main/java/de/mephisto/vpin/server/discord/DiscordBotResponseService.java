package de.mephisto.vpin.server.discord;

import de.mephisto.vpin.connectors.discord.BotCommand;
import de.mephisto.vpin.connectors.discord.BotCommandResponse;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.competitions.RankedPlayer;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.HighscoreMetadata;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class DiscordBotResponseService implements DiscordBotCommandListener, InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(DiscordBotResponseService.class);
  private final static int MAX_FIND_RESULTS = 10;
  private final static int MAX_RANKS = 25;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private GameService gameService;

  @Autowired
  private PlayerService playerService;

  @Autowired
  private DiscordService discordService;


  @Override
  public BotCommandResponse onBotCommand(BotCommand cmd) {
    String name = cmd.getCommand();
    switch (name) {
      case BotCommand.CMD_COMMANDS: {
        return () -> DiscordBotCommandResponseFactory.COMMAND_SUMMARY;
      }
      case BotCommand.CMD_HELP: {
        return () -> DiscordBotCommandResponseFactory.COMMAND_SUMMARY;
      }
      case BotCommand.CMD_COMPETITIONS: {
        List<Competition> activeCompetitions = competitionService.getActiveCompetitions();
        StringBuilder builder = new StringBuilder();
        for (Competition activeCompetition : activeCompetitions) {
          if (!StringUtils.isEmpty(activeCompetition.getWinnerInitials()) || !activeCompetition.isStarted()) {
            continue;
          }

          Game game = gameService.getGame(activeCompetition.getGameId());
          if (game != null) {
            ScoreSummary standings = competitionService.getCompetitionScore(activeCompetition.getId());
            builder.append(DiscordBotCommandResponseFactory.createActiveCompetitionMessage(activeCompetition, game, standings));
          }
        }

        String result = builder.toString();
        if (StringUtils.isEmpty(result)) {
          return () -> "No active competitions found.";
        }
        return () -> result;
      }
      case BotCommand.CMD_RECENT: {
        ScoreSummary recentHighscores = gameService.getRecentHighscores(10);
        String msg = DiscordBotCommandResponseFactory.createRecentHighscoresMesssage(gameService, recentHighscores);
        return () -> msg;
      }
      case BotCommand.CMD_HS: {
        String term = normalize(cmd.getParameter());
        if (term.isEmpty()) {
          return () -> "Missing search parameter for \"hs\" command.";
        }

        List<Game> matches = findGames(term, 1);
        if (matches.isEmpty()) {
          return () -> "No matching table found for \"" + cmd.getParameter() + "\"";
        }

        Game game = matches.getFirst();
        HighscoreMetadata metadata = highscoreService.scanScore(game, EventOrigin.BOT_CMD);
        if (metadata == null) {
          return () -> "Highscore for '" + game.getGameDisplayName() + "' retrieval failed.";
        }
        if (StringUtils.isEmpty(metadata.getRaw()) && !StringUtils.isEmpty(metadata.getStatus())) {
          String status = metadata.getStatus();
          return () -> "Highscore for '" + game.getGameDisplayName() + "' retrieval failed: " + status;
        }
        ScoreSummary highscores = highscoreService.getScoreSummary(cmd.getServerId(), game);
        return () -> DiscordBotCommandResponseFactory.createHighscoreMessage(game, highscores);
      }
      case BotCommand.CMD_FIND: {
        String term = normalize(cmd.getParameter());
        if (term.isEmpty()) {
          return () -> "Missing search parameter for \"find\" command.";
        }

        List<Game> matches = findGames(term, MAX_FIND_RESULTS);
        if (matches.isEmpty()) {
          return () -> "No matching table found for \"" + cmd.getParameter() + "\"";
        }

        StringBuilder builder = new StringBuilder();
        matches.forEach(g -> builder.append(g.getGameDisplayName()).append(" [ID ").append(g.getId()).append("]\n"));
        return builder::toString;
      }
      case BotCommand.CMD_RANKS: {
        List<RankedPlayer> playersByRanks = highscoreService.getPlayersByRanks();
        List<RankedPlayer> top = playersByRanks.subList(0, Math.min(MAX_RANKS, playersByRanks.size()));
        return () -> DiscordBotCommandResponseFactory.createRanksMessage(top);
      }
      case BotCommand.CMD_PLAYER: {
        String initials = StringUtils.trimToEmpty(cmd.getParameter());
        if (initials.isEmpty()) {
          return () -> "Missing initials for \"player\" command.";
        }

        Player player = playerService.getPlayerForInitials(cmd.getServerId(), initials);
        if (player != null) {
          List<Competition> offlineCompetitions = competitionService.getWonCompetitions(CompetitionType.OFFLINE, player.getInitials());
          ScoreSummary highscores = highscoreService.getAllHighscoresForPlayer(cmd.getServerId(), initials);
          return () -> DiscordBotCommandResponseFactory.createRanksMessageFor(gameService, player, highscores, offlineCompetitions);
        }
        return () -> "No player found with initials '" + initials.toUpperCase() + "'";
      }
    }
    return () -> "Unknown bot command \"" + cmd.getContent() + "\"\n\n" + DiscordBotCommandResponseFactory.COMMAND_SUMMARY;
  }

  private static String normalize(String parameter) {
    return StringUtils.trimToEmpty(parameter).toLowerCase();
  }

  /**
   * Finds the tables for the given lowercase search term: an exact id match first, then the name matches.
   */
  private List<Game> findGames(String term, int limit) {
    List<Game> games = gameService.getKnownGames(-1);
    List<Game> matches = new ArrayList<>();
    for (Game game : games) {
      if (String.valueOf(game.getId()).equals(term)) {
        matches.add(game);
        break;
      }
    }

    for (Game game : games) {
      if (matches.size() >= limit) {
        break;
      }
      String name = game.getGameDisplayName();
      if (name != null && name.toLowerCase().contains(term) && !matches.contains(game)) {
        matches.add(game);
      }
    }
    return matches;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    discordService.setBotCommandListener(this);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
