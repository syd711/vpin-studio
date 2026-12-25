package de.mephisto.vpin.server.competitions;

import de.mephisto.vpin.connectors.vps.VPS;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.server.assets.AssetService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.highscores.ScoreList;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Service
public class CompetitionService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(CompetitionService.class);

  @Autowired
  private CompetitionsRepository competitionsRepository;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private PlayerService playerService;

  @Autowired
  private ThreadPoolTaskScheduler scheduler;

  @Autowired
  private GameService gameService;

  @Autowired
  private CompetitionValidator competitionValidator;

  @Autowired
  private AssetService assetService;

  @Autowired
  private CompetitionLifecycleService competitionLifecycleService;

  @Lazy
  @Autowired
  private CompetitionHighscoreResetter highscoreResetter;

  private ScheduledFuture<?> competitionCheck;

  public List<Competition> getOfflineCompetitions() {
    return competitionsRepository
        .findByTypeOrderByEndDateDesc(CompetitionType.OFFLINE.name())
        .stream().map(c -> competitionValidator.validate(c))
        .collect(Collectors.toList());
  }

  public List<Competition> getWeeklyCompetitions() {
    return competitionsRepository
        .findByTypeOrderByEndDateDesc(CompetitionType.WEEKLY.name())
        .stream().map(c -> competitionValidator.validate(c))
        .collect(Collectors.toList());
  }

  public List<Competition> getManiaChallengeCompetitions() {
    return competitionsRepository
        .findByTypeOrderByEndDateDesc(CompetitionType.MANIA_CHALLENGE.name())
        .stream().map(c -> competitionValidator.validate(c))
        .collect(Collectors.toList());
  }

  public List<Competition> getIScoredSubscriptions() {
    return competitionsRepository.findByTypeOrderByEndDateDesc(CompetitionType.ISCORED.name());
  }

  public Competition getCompetition(long id) {
    Optional<Competition> competition = competitionsRepository.findById(id);
    return competition.orElse(null);
  }

  public List<Competition> getFinishedCompetitions(int limit) {
    List<Competition> competitions = new ArrayList<>(competitionsRepository.findByWinnerInitialsIsNotNull());
    competitions.sort((o1, o2) -> {
      Instant e1 = o1.getEndDate() != null ? o1.getEndDate() : Instant.EPOCH;
      Instant e2 = o2.getEndDate() != null ? o2.getEndDate() : Instant.EPOCH;
      return e2.compareTo(e1);
    });
    if (competitions.size() > limit && limit > 0) {
      return competitions.subList(0, limit);
    }
    return competitions;
  }

  /**
   * Only offline competitions are finished locally: the results of the synchronized competitions (iScored, WOVP,
   * VPin Mania) are determined by their remote service, their competitions are updated or removed by the synchronizers.
   */
  public List<Competition> getCompetitionToBeFinished() {
    try {
      return competitionsRepository.findByTypeAndWinnerInitialsIsNullAndEndDateLessThanEqualOrderByEndDate(CompetitionType.OFFLINE.name(), Instant.now());
    }
    catch (Exception e) {
      LOG.error("Failed to read competitions: {}", e.getMessage());
      return Collections.emptyList();
    }
  }

  @Nullable
  public ScoreList getCompetitionScores(long id) {
    Competition competition = getCompetition(id);
    if (competition == null) {
      return null;
    }

    if (competition.getType().equals(CompetitionType.OFFLINE.name())) {
      Instant start = competition.getStartDate();
      Instant end = competition.getEndDate();
      Game game = gameService.getGame(competition.getGameId());
      if (game == null) {
        return null;
      }
      long serverId = competition.getDiscordServerId();
      return highscoreService.getScoresBetween(game, start, end, serverId);
    }

    return null;
  }

  /**
   * The current standings of the competition. For offline competitions these are the same scores the winner is
   * determined from when the competition is finished.
   */
  @NonNull
  public ScoreSummary getCompetitionScore(long competitionId) {
    Competition competition = getCompetition(competitionId);
    if (competition == null) {
      return new ScoreSummary();
    }
    return getCompetitionsFinalScore(competition);
  }


  public Competition save(Competition c) {
    boolean isNew = c.getId() == null;
    if (c.getType() == null) {
      c.setType(CompetitionType.OFFLINE.name());
    }
    Competition updated = competitionsRepository.saveAndFlush(c);
    // VPin Mania and WOVP challenges are saved by every periodic sync, only new ones are logged on info level
    boolean synced = CompetitionType.MANIA_CHALLENGE.name().equals(updated.getType()) || CompetitionType.WEEKLY.name().equals(updated.getType());
    if (isNew || !synced) {
      LOG.info("Saved {}", updated);
    }
    else {
      LOG.debug("Saved {}", updated);
    }
    if (isNew) {
      competitionLifecycleService.notifyCompetitionCreation(updated);
    }
    else {
      competitionLifecycleService.notifyCompetitionChanged(updated);
    }
    return getCompetition(updated.getId());
  }

  /**
   * As the name says: it checks for finished and to be started competitions:
   * Important: finish competitions first as we have to "release" the channel topic for the next one.
   * <p>
   * Synchronized, since it is run by the scheduler and after every save.
   */
  public synchronized void runCompetitionsFinishedAndStartedCheck() {
    //check all competitions for their finish state
    List<Competition> openCompetitions = getCompetitionToBeFinished();
    if (!openCompetitions.isEmpty()) {
      LOG.info("Running automated competition status check, found {} candidates.", openCompetitions.size());
    }
    for (Competition openCompetition : openCompetitions) {
      try {
        LOG.info("Finishing {}", openCompetition);
        finishCompetition(openCompetition);
      }
      catch (Exception e) {
        LOG.error("Failed to finish {}: {}", openCompetition, e.getMessage(), e);
      }
    }

    //check if competition have become active, initialize them
    List<Competition> activeCompetitions = getActiveCompetitions();
    for (Competition activeCompetition : activeCompetitions) {
      if (activeCompetition.isActive() && !activeCompetition.isStarted()) {
        if (activeCompetition.isHighscoreReset() && CompetitionType.OFFLINE.name().equals(activeCompetition.getType()) && highscoreResetter.isResetBlocked()) {
          LOG.info("Postponed the start of {}: its highscore reset is due, but a table is played.", activeCompetition);
          continue;
        }
        try {
          LOG.info("Starting {}", activeCompetition);
          //update state
          activeCompetition.setStarted(true);
          competitionsRepository.saveAndFlush(activeCompetition);

          competitionLifecycleService.notifyCompetitionStarted(activeCompetition);
        }
        catch (Exception e) {
          LOG.error("Failed to start {}: {}", activeCompetition, e.getMessage(), e);
        }
      }
    }
  }

  @Nullable
  public Competition finishCompetition(long id) {
    Competition competition = getCompetition(id);
    if (competition == null) {
      LOG.error("No competition exists for id {}", id);
      return null;
    }
    return finishCompetition(competition);
  }

  @NonNull
  public synchronized Competition finishCompetition(@NonNull Competition c) {
    //re-read the competition, it may have been finished by a concurrent call in the meantime
    Competition competition = c.getId() != null ? competitionsRepository.findById(c.getId()).orElse(c) : c;
    if (StringUtils.hasText(competition.getWinnerInitials())) {
      LOG.info("Skipped finishing {}, it has already been finished.", competition);
      return competition;
    }

    LOG.info("Running finishing process for {}", competition);
    ScoreSummary competitionScore = getCompetitionsFinalScore(competition);

    if (competitionScore.getScores().isEmpty()) {
      LOG.error("Failed to finished {} correctly, no score could be determined, using John Doe.", competition);
      competition.setWinnerInitials("???");
    }
    else {
      Score score = competitionScore.getScores().getFirst();
      String initials = StringUtils.hasText(score.getPlayerInitials()) ? score.getPlayerInitials() : "???";
      competition.setWinnerInitials(initials);
    }
    competition.setScore(competitionScore.getRaw()); //save the last raw score to the competition itself
    //no "changed" event here: it would re-apply the competition id that the "finished" event removes again
    Competition finishedCompetition = competitionsRepository.saveAndFlush(competition);
    LOG.info("Finished {}, winner: {}", finishedCompetition, finishedCompetition.getWinnerInitials());

    Player player = null;
    if (finishedCompetition.getType().equals(CompetitionType.OFFLINE.name())) {
      player = playerService.getPlayerForInitials(finishedCompetition.getDiscordServerId(), finishedCompetition.getWinnerInitials());
    }

    competitionLifecycleService.notifyCompetitionFinished(finishedCompetition, player, competitionScore);
    return finishedCompetition;
  }

  public List<Competition> getActiveCompetitions() {
    try {
      return competitionsRepository.findByStartDateLessThanEqualAndEndDateGreaterThanEqual(Instant.now(), Instant.now());
    }
    catch (Exception e) {
      LOG.error("Failed to read active competitions: {}", e.getMessage());
    }
    return Collections.emptyList();
  }

  public List<Competition> getFinishedByDateCompetitions() {
    try {
      return competitionsRepository.findByEndDateLessThanEqual(Instant.now());
    }
    catch (Exception e) {
      LOG.error("Failed to read active competitions: {}", e.getMessage());
    }
    return Collections.emptyList();
  }

  public Competition getActiveCompetition(CompetitionType competitionType) {
    List<Competition> result = competitionsRepository.findByAndWinnerInitialsIsNullAndStartDateLessThanEqualAndEndDateGreaterThanEqualAndType(Instant.now(), Instant.now(), competitionType.name());
    if (!result.isEmpty()) {
      return result.getFirst();
    }
    return null;
  }

  public boolean delete(long id) {
    Optional<Competition> c = competitionsRepository.findById(id);
    if (c.isPresent()) {
      int gameId = c.get().getGameId();
      //the background is stored per game, keep it as long as another competition uses it
      if (gameId > 0 && competitionsRepository.findByGameId(gameId).stream().allMatch(other -> other.getId() == id)) {
        assetService.deleteCompetitionBackground(gameId);
      }
      competitionsRepository.deleteById(id);
      competitionLifecycleService.notifyCompetitionDeleted(c.get());
      LOG.info("Deleted competition {}", c.get().getName());
      return true;
    }
    else {
      LOG.error("No competition exists for id {}", id);
    }
    return false;
  }

  public List<Competition> getCompetitionForGame(int id) {
    return competitionsRepository.findByGameId(id);
  }

  public Competition getCompetitionForUuid(String uuid) {
    Optional<Competition> competition = competitionsRepository.findByUuid(uuid);
    return competition.orElse(null);
  }

  public List<Competition> getWonCompetitions(CompetitionType cType, String initials) {
    return competitionsRepository.findByWinnerInitialsAndType(initials, cType.name());
  }

  /**
   * The wheel icon of a game has a single badge. This checks if another active competition with a badge still
   * references the game, so that the badge must be kept. iScored subscriptions are not bound to a game id, they are
   * matched by their VPS ids.
   *
   * @param excludeId the competition that is removed or re-matched, it does not count as owner
   */
  public boolean isWheelBadgeClaimed(@Nullable Game game, @Nullable Long excludeId) {
    return isWheelBadgeClaimed(game, c -> excludeId != null && excludeId.equals(c.getId()));
  }

  /**
   * @param excluded the competitions that do not count as owner
   */
  public boolean isWheelBadgeClaimed(@Nullable Game game, @NonNull Predicate<Competition> excluded) {
    return game != null && getWheelBadgeOwner(game, excluded).isPresent();
  }

  /**
   * @return an active competition of the game that has a badge
   */
  public Optional<Competition> getWheelBadgeOwner(@NonNull Game game, @NonNull Predicate<Competition> excluded) {
    for (Competition competition : competitionsRepository.findAll()) {
      if (excluded.test(competition)) {
        continue;
      }
      if (!StringUtils.hasText(competition.getBadge()) || competition.getType() == null || !competition.isActive()) {
        continue;
      }
      if (isCompetitionForGame(competition, game)) {
        return Optional.of(competition);
      }
    }
    return Optional.empty();
  }

  private static boolean isCompetitionForGame(@NonNull Competition competition, @NonNull Game game) {
    if (CompetitionType.ISCORED.name().equals(competition.getType())) {
      if (!StringUtils.hasText(competition.getVpsTableId()) || !competition.getVpsTableId().equals(game.getExtTableId())) {
        return false;
      }
      return !StringUtils.hasText(competition.getVpsTableVersionId()) || competition.getVpsTableVersionId().equals(game.getExtTableVersionId());
    }
    return competition.getGameId() == game.getId();
  }

  /**
   * For offline competitions, only the scores that have been made during the competition count:
   * the scores of the current highscore list are dated with the highscore version that introduced them,
   * scores without a date (e.g. default scores) or from outside the competition time frame are skipped.
   * So a table without highscore reset does not crown the player who was #1 before the competition started.
   */
  @NonNull
  private ScoreSummary getCompetitionsFinalScore(@NonNull Competition competition) {
    long serverId = competition.getDiscordServerId();
    Game game = gameService.getGame(competition.getGameId());
    if (game == null) {
      return new ScoreSummary();
    }

    if (!CompetitionType.OFFLINE.name().equals(competition.getType())) {
      return highscoreService.getScoreSummary(serverId, game);
    }

    ScoreSummary summary = highscoreService.getScoreSummaryWithDates(serverId, game, true);
    Instant start = competition.getStartDate();
    Instant end = competition.getEndDate();
    List<Score> scores = new ArrayList<>();
    for (Score score : summary.getScores()) {
      Instant createdAt = score.getCreatedAt();
      if (createdAt == null) {
        continue;
      }
      if (start != null && createdAt.isBefore(start)) {
        continue;
      }
      if (end != null && createdAt.isAfter(end)) {
        continue;
      }
      scores.add(score);
    }
    scores.sort((o1, o2) -> Long.compare(o2.getScore(), o1.getScore()));
    for (int i = 0; i < scores.size(); i++) {
      scores.get(i).setPosition(i + 1);
    }
    return new ScoreSummary(scores, summary.getCreatedAt(), summary.getRaw());
  }

  /**
   * The competition types "DISCORD" and "SUBSCRIPTION" have been removed.
   * Existing competitions of these types are deleted, since they can't be mapped onto a {@link CompetitionType} anymore.
   */
  private void deleteRemovedCompetitionTypes() {
    for (String removedType : List.of("DISCORD", "SUBSCRIPTION")) {
      try {
        List<Competition> competitions = competitionsRepository.findByTypeOrderByEndDateDesc(removedType);
        for (Competition competition : competitions) {
          assetService.deleteCompetitionBackground(competition.getGameId());
          competitionsRepository.deleteById(competition.getId());
          LOG.info("Deleted competition \"{}\" of removed type {}", competition.getName(), removedType);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to delete competitions of removed type {}: {}", removedType, e.getMessage(), e);
      }
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    deleteRemovedCompetitionTypes();
    try {
      List<Competition> iScoredSubscriptions = getIScoredSubscriptions();
      LOG.info("---------------------------------- iScored Competitions -----------------------------------------------");
      for (Competition s : iScoredSubscriptions) {
        LOG.info("{} [{}], [{}], ID: {}", s.toString(), s.getUrl(), VPS.getVpsTableUrl(s.getVpsTableId(), s.getVpsTableVersionId()), s.getGameId());
      }
      LOG.info("--------------------------------- /iScored Competitions -----------------------------------------------");
    }
    catch (Exception e) {
      LOG.error("iScored summary failed: {}", e.getMessage(), e);
    }
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }


  @EventListener(ApplicationReadyEvent.class)
  public void scheduleCompetitionCheck() {
    competitionCheck = scheduler.scheduleAtFixedRate(new CompetitionCheckRunnable(this), Duration.ofMinutes(2));
  }

  /**
   * Stops the periodic competition check. The scheduler is shared with other services and must not be shut down here.
   */
  public void shutdown() {
    if (competitionCheck != null) {
      competitionCheck.cancel(false);
      competitionCheck = null;
    }
    LOG.info("Competition check has been stopped.");
  }
}
