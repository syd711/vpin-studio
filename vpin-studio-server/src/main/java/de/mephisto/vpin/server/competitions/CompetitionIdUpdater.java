package de.mephisto.vpin.server.competitions;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameMediaService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.apache.commons.lang3.StringUtils;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class CompetitionIdUpdater implements CompetitionChangeListener, InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(CompetitionIdUpdater.class);

  private final static String ISCORED_ID_PREFIX = "vps://competition/" + CompetitionType.ISCORED.name().toLowerCase() + "/";

  @Autowired
  private CompetitionLifecycleService competitionLifecycleService;

  @Autowired
  private DiscordService discordService;

  @Autowired
  private GameMediaService gameMediaService;

  @Autowired
  private GameService gameService;

  @Autowired
  private PreferencesService preferencesService;

  @Override
  public void competitionStarted(@NonNull Competition competition) {
    setGamesTournamentId(competition);
  }

  @Override
  public void competitionCreated(@NonNull Competition competition) {
    CompetitionType type = CompetitionType.valueOf(competition.getType());
    switch (type) {
      case ISCORED: {
        IScoredSettings iScoredSettings = preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class);
        if (Features.ISCORED_ENABLED && iScoredSettings.isEnabled()) {
          setGamesTournamentId(competition);
        }
        break;
      }
      case MANIA_CHALLENGE: {
        // write the id right away, so the table is part of the challenge playlist without waiting for the started check
        setGamesTournamentId(competition);
        break;
      }
    }
  }

  @Override
  public void competitionFinished(@NonNull Competition competition, @Nullable Player winner, @NonNull ScoreSummary scoreSummary) {
    unsetGamesTournamentId(competition);
  }

  @Override
  public void competitionDeleted(@NonNull Competition competition) {
    unsetGamesTournamentId(competition);
  }

  @Override
  public void competitionChanged(@NonNull Competition competition) {
    //finished competitions must not get their id back, iScored subscriptions are not bound to a single game id
    if (!StringUtils.isEmpty(competition.getWinnerInitials()) || competition.getGameId() <= 0
        || CompetitionType.ISCORED.name().equals(competition.getType())) {
      return;
    }
    TableDetails tableDetails = gameMediaService.getTableDetails(competition.getGameId());
    if (tableDetails != null) {
      setTourneyId(competition, tableDetails, competition.getGameId());
    }
  }

  private void setGamesTournamentId(@NonNull Competition competition) {
    CompetitionType competitionType = CompetitionType.valueOf(competition.getType().toUpperCase());
    if (competitionType.equals(CompetitionType.ISCORED)) {
      for (Game game : gameService.getVpxAndFpGamesByVpsTableId(competition.getVpsTableId(), competition.getVpsTableVersionId())) {
        TableDetails tableDetails = gameMediaService.getTableDetails(game.getId());
        setTourneyId(competition, tableDetails, game.getId());
      }
    }
    else {
      TableDetails tableDetails = gameMediaService.getTableDetails(competition.getGameId());
      setTourneyId(competition, tableDetails, competition.getGameId());
    }
  }

  private void unsetGamesTournamentId(@NonNull Competition competition) {
    CompetitionType competitionType = CompetitionType.valueOf(competition.getType().toUpperCase());
    if (competitionType.equals(CompetitionType.ISCORED)) {
      List<Game> matches = gameService.getVpxAndFpGamesByVpsTableId(competition.getVpsTableId(), competition.getVpsTableVersionId());
      for (Game game : matches) {
        TableDetails tableDetails = gameMediaService.getTableDetails(game.getId());
        unsetTourneyId(competition, tableDetails, game.getId());
      }
    }
    else {
      TableDetails tableDetails = gameMediaService.getTableDetails(competition.getGameId());
      unsetTourneyId(competition, tableDetails, competition.getGameId());
    }
  }

  public void unsetTourneyId(@Nullable TableDetails tableDetails, @NonNull CompetitionType competitionType, int gameId) {
    if (tableDetails == null || tableDetails.getTourneyId() == null) {
      return;
    }
    String tournamentId = tableDetails.getTourneyId();
    String[] split = tournamentId.split(",");
    List<String> updated = new ArrayList<>();
    for (String s : split) {
      if (StringUtils.isEmpty(s)) {
        continue;
      }
      if (s.toLowerCase().contains(competitionType.name().toLowerCase())) {
        continue;
      }
      updated.add(s);
    }
    tableDetails.setTourneyId(String.join(",", updated));
    gameMediaService.saveTableDetails(tableDetails, gameId, false);
  }

  private void unsetTourneyId(@NonNull Competition competition, @Nullable TableDetails tableDetails, int gameId) {
    if (tableDetails != null) {
      boolean isOwner = competition.getOwner() == null || competition.getOwner().equals(String.valueOf(discordService.getBotId()));
      String competitionId = CompetitionIdFactory.createId(competition, isOwner);
      String tournamentId = tableDetails.getTourneyId();
      if (tournamentId != null) {
        List<String> updated = new ArrayList<>();
        String[] split = tournamentId.split(",");
        for (String s : split) {
          if (StringUtils.isEmpty(s)) {
            continue;
          }
          if (s.equalsIgnoreCase(competitionId)) {
            continue;
          }
          updated.add(s);
        }
        tableDetails.setTourneyId(String.join(",", updated));
        gameMediaService.saveTableDetails(tableDetails, gameId, false);
        LOG.info("Removed competition id from game {}, updated TourneyId to \"{}\"", tableDetails.getGameFileName(), tableDetails.getTourneyId());
      }
    }
  }

  private void setTourneyId(@NonNull Competition competition, @Nullable TableDetails tableDetails, int gameId) {
    if (tableDetails != null) {
      boolean isOwner = competition.getOwner() == null || competition.getOwner().equals(String.valueOf(discordService.getBotId()));
      String competitionId = CompetitionIdFactory.createId(competition, isOwner);
      List<String> updated = new ArrayList<>();
      String tournamentId = tableDetails.getTourneyId();
      if (tournamentId != null && Arrays.stream(tournamentId.split(",")).anyMatch(s -> s.equalsIgnoreCase(competitionId))) {
        // already set, avoid saving the table details on every competition update
        return;
      }

      if (tournamentId == null) {
        tableDetails.setTourneyId(competitionId);
      }
      else {
        String[] split = tournamentId.split(",");
        for (String s : split) {
          if (StringUtils.isEmpty(s) || s.equalsIgnoreCase(competitionId)) {
            continue;
          }
          updated.add(s);
        }
        updated.add(competitionId);
        tableDetails.setTourneyId(String.join(",", updated));
      }

      gameMediaService.saveTableDetails(tableDetails, gameId, false);
      LOG.info("Written competition id of game {}, updated TourneyId to \"{}\"", tableDetails.getGameFileName(), tableDetails.getTourneyId());
    }
  }

  /**
   * Writes the id of an existing iScored subscription, e.g. for a table that has been installed after the subscription
   * was created.
   */
  public void addIScoredId(@NonNull Competition subscription, @NonNull Game game) {
    setTourneyId(subscription, gameMediaService.getTableDetails(game.getId()), game.getId());
  }

  /**
   * Removes the ids of iScored subscriptions the table does not belong to (anymore), e.g. after its VPS version was changed.
   *
   * @return the existing subscriptions whose id has been removed
   */
  @NonNull
  public List<Competition> removeOutdatedIScoredIds(@NonNull Game game, @NonNull List<Competition> subscriptions) {
    List<Competition> removed = new ArrayList<>();
    TableDetails tableDetails = gameMediaService.getTableDetails(game.getId());
    if (tableDetails == null || StringUtils.isEmpty(tableDetails.getTourneyId())) {
      return removed;
    }

    List<String> updated = new ArrayList<>();
    boolean dirty = false;
    for (String id : tableDetails.getTourneyId().split(",")) {
      if (!id.trim().toLowerCase().startsWith(ISCORED_ID_PREFIX)) {
        updated.add(id);
        continue;
      }
      Competition subscription = subscriptions.stream()
          .filter(c -> id.trim().equalsIgnoreCase(CompetitionIdFactory.createId(c, true)) || id.trim().equalsIgnoreCase(CompetitionIdFactory.createId(c, false)))
          .findFirst().orElse(null);
      if (subscription != null && CompetitionService.isCompetitionForGame(subscription, game)) {
        updated.add(id);
        continue;
      }
      dirty = true;
      if (subscription != null) {
        removed.add(subscription);
      }
    }

    if (dirty) {
      tableDetails.setTourneyId(String.join(",", updated));
      gameMediaService.saveTableDetails(tableDetails, game.getId(), false);
      LOG.info("Removed outdated iScored ids from game {}, updated TourneyId to \"{}\"", tableDetails.getGameFileName(), tableDetails.getTourneyId());
    }
    return removed;
  }

  public boolean isCompeted(@Nullable TableDetails tableDetails, List<Competition> weeklyCompetitions, boolean isOwner) {
    if (tableDetails == null) {
      return false;
    }
    String tournamentId = tableDetails.getTourneyId();
    if (!StringUtils.isEmpty(tournamentId)) {
      for (Competition competition : weeklyCompetitions) {
        String competitionId = CompetitionIdFactory.createId(competition, isOwner);
        String[] split = tournamentId.split(",");
        for (String s : split) {
          if (s.equals(competitionId)) {
            return true;
          }
        }
      }
    }
    return false;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    this.competitionLifecycleService.addCompetitionChangeListener(this);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
