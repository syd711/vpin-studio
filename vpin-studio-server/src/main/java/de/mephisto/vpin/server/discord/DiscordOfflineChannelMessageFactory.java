package de.mephisto.vpin.server.discord;

import de.mephisto.vpin.restclient.players.PlayerDomain;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.HighscoreChangeEvent;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.highscores.parsing.HighscoreParsingService;
import de.mephisto.vpin.server.players.Player;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public class DiscordOfflineChannelMessageFactory {
  private static final String COMPETITION_FINISHED_TEMPLATE =
      "The competition \"%s\" has been finished!\n";

  private static final String COMPETITION_FINISHED_INCOMPLETE = "The competition \"%s\" has been " + DiscordChannelMessageFactory.FINISHED_INDICATOR + ", " +
      "but no winner could be determined:\n" +
      "No scores have been found.";

  private static final String COMPETITION_CANCELLED_TEMPLATE = "The competition \"%s\" has been cancelled.";

  public static String createCompetitionCancelledMessage(Competition competition) {
    return String.format(COMPETITION_CANCELLED_TEMPLATE, competition.getName());
  }


  public static String createHighscoreCreatedMessage(@NonNull HighscoreParsingService highscoreParsingService, @NonNull HighscoreChangeEvent event, @Nullable String raw) {
    Game game = event.getGame();
    Score newScore = event.getNewScore();
    Score oldScore = event.getOldScore();

    String newName = newScore.getPlayerInitials();
    if (newScore.getPlayer() != null) {
      Player player = newScore.getPlayer();
      newName = newScore.getPlayer().getName();
      if (PlayerDomain.DISCORD.name().equals(player.getDomain())) {
        newName = "<@" + player.getId() + ">";
      }
    }

    String template = "**%s created a new highscore for \"%s\"**.\n" +
        "```%s\n" +
        "```\n";
    String msg = String.format(template, newName, game.getGameDisplayName(), newScore);
    msg = msg + getBeatenMessage(oldScore, newScore);

    if (!StringUtils.isEmpty(raw)) {
      List<Score> scores = highscoreParsingService.parseScores(Instant.now(), raw, game, -1);
      String highscoreList = DiscordChannelMessageFactory.createHighscoreList(scores, -1);
      msg = msg + "\nHere is the current highscore:\n" + highscoreList;
    }

    return msg;
  }

  /**
   * The message for a new highscore of a competition table, with the current competition standings
   * (only the scores made during the competition, the same ones the winner is determined from).
   */
  public static String createCompetitionHighscoreCreatedMessage(@NonNull Competition competition, @NonNull HighscoreChangeEvent event, @NonNull List<Score> standings) {
    Game game = event.getGame();
    Score newScore = event.getNewScore();
    Score oldScore = event.getOldScore();

    String template = "**%s created a new highscore for \"%s\"**.\nCompetition: \"%s\"\n```%s```\n";
    String msg = String.format(template, getPlayerName(newScore), game.getGameDisplayName(), competition.getName(), newScore);
    msg = msg + getBeatenMessage(oldScore, newScore);

    if (!standings.isEmpty()) {
      msg = msg + "\nHere are the current competition standings:\n" + DiscordChannelMessageFactory.createHighscoreList(standings, -1);
    }
    return msg;
  }

  private static String getPlayerName(@NonNull Score score) {
    String name = score.getPlayerInitials();
    Player player = score.getPlayer();
    if (player != null) {
      name = player.getName();
      if (PlayerDomain.DISCORD.name().equals(player.getDomain())) {
        name = "<@" + player.getId() + ">";
      }
    }
    return name;
  }


  public static String createOfflineCompetitionCreatedMessage(Competition competition, Game game) {
    return "A new competition has been started!\n";
  }

  public static String createCompetitionFinishedMessage(@NonNull Competition competition, @Nullable Player winner, Game game, ScoreSummary summary) {
    if (summary.getScores().isEmpty()) {
      return String.format(COMPETITION_FINISHED_INCOMPLETE, competition.getName());
    }

    String competitionName = competition.getName();
    return String.format(COMPETITION_FINISHED_TEMPLATE, competitionName);
  }

  public static String getBeatenMessage(Score oldScore, Score newScore) {
    if (oldScore.isSkipped()) {
      return "";
    }

    String oldName = getPlayerName(oldScore);
    if (StringUtils.isEmpty(oldName)) {
      return "The previous highscore of " + oldScore.getFormattedScore() + " has been beaten.";
    }

    if (isSamePlayer(oldScore, newScore)) {
      return "The player has beaten their own highscore.";
    }

    String beatenMessageTemplate = "%s, your highscore of %s points has been beaten.";
    return String.format(beatenMessageTemplate, oldName, oldScore.getFormattedScore());
  }

  /**
   * Placeholder initials like "???" or "" don't identify a player.
   */
  private static boolean isSamePlayer(Score oldScore, Score newScore) {
    if (oldScore.getPlayer() != null && newScore.getPlayer() != null) {
      return Objects.equals(oldScore.getPlayer().getId(), newScore.getPlayer().getId())
          && StringUtils.equals(oldScore.getPlayer().getDomain(), newScore.getPlayer().getDomain());
    }
    String initials = StringUtils.trimToEmpty(newScore.getPlayerInitials());
    return StringUtils.isAlphanumeric(initials) && initials.equalsIgnoreCase(StringUtils.trimToEmpty(oldScore.getPlayerInitials()));
  }
}
