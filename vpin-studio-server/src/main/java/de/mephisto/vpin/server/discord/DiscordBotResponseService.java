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
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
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

        List<Game> matches = findGames(term, Integer.MAX_VALUE);
        if (matches.isEmpty()) {
          return () -> "No matching table found for \"" + cmd.getParameter() + "\"";
        }

        //the same table may be installed for several emulators, e.g. VPX 10.8 and 10.9: use the first one with a highscore
        List<Game> candidates = isId(matches.getFirst(), term) ? List.of(matches.getFirst()) : getSameTables(matches.getFirst(), matches);
        Game game = candidates.getFirst();
        HighscoreMetadata metadata = null;
        for (Game candidate : candidates) {
          HighscoreMetadata candidateMetadata = readHighscore(candidate);
          boolean hasScore = candidateMetadata != null && !StringUtils.isEmpty(candidateMetadata.getRaw());
          if (metadata == null || hasScore) {
            game = candidate;
            metadata = candidateMetadata;
          }
          if (hasScore) {
            break;
          }
        }

        String tableName = getTableName(game, matches);
        if (metadata == null) {
          return () -> "Highscore for '" + tableName + "' retrieval failed.";
        }
        if (StringUtils.isEmpty(metadata.getRaw())) {
          String status = metadata.getStatus();
          return () -> "Highscore for '" + tableName + "' retrieval failed" + (StringUtils.isEmpty(status) ? "." : ": " + status);
        }
        List<Score> scores = highscoreService.parseScores(Instant.now(), metadata.getRaw(), game, cmd.getServerId());
        String message = DiscordBotCommandResponseFactory.createHighscoreMessage(tableName, metadata.getRaw(), scores);
        return () -> message;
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
        matches.forEach(g -> builder.append(getTableName(g, matches)).append(" [ID ").append(g.getId()).append("]\n"));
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

  /**
   * Only reads the highscore file: a scan would save a score that has just been made before the scan after the game
   * can credit it to the active player.
   */
  @Nullable
  private HighscoreMetadata readHighscore(@NonNull Game game) {
    return game.isVpxGame() || game.isFpGame() ? highscoreService.readHighscore(game) : null;
  }

  private static boolean isId(@NonNull Game game, @NonNull String term) {
    return String.valueOf(game.getId()).equals(term);
  }

  @NonNull
  private static List<Game> getSameTables(@NonNull Game game, @NonNull List<Game> games) {
    return games.stream().filter(g -> Strings.CI.equals(g.getGameDisplayName(), game.getGameDisplayName())).toList();
  }

  /**
   * The name of the table, with its emulator if there are several tables with this name.
   */
  @NonNull
  private static String getTableName(@NonNull Game game, @NonNull List<Game> games) {
    if (getSameTables(game, games).size() > 1 && game.getEmulator() != null) {
      return game.getGameDisplayName() + " (" + game.getEmulator().getName() + ")";
    }
    return game.getGameDisplayName();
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
      if (isId(game, term)) {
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
