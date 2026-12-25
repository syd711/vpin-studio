package de.mephisto.vpin.server.competitions.wovp;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.connectors.wovp.Wovp;
import de.mephisto.vpin.connectors.wovp.WovpRequestException;
import de.mephisto.vpin.connectors.wovp.models.*;
import de.mephisto.vpin.connectors.wovp.patcher.WovpPatchStatus;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.tagging.TaggingUtil;
import de.mephisto.vpin.restclient.wovp.WOVPSettings;
import de.mephisto.vpin.restclient.wovp.WovpPatchResult;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionHighscoreResetter;
import de.mephisto.vpin.server.competitions.CompetitionIdUpdater;
import de.mephisto.vpin.server.competitions.CompetitionLifecycleService;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.wovp.WovpPatchService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Synchronizes the WOVP challenges into competitions of type {@link CompetitionType#WEEKLY}.
 * The synchronization is triggered by the WovpService (startup, settings changes, periodic sync, UI).
 */
@Service
public class WOVPCompetitionSynchronizer implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(WOVPCompetitionSynchronizer.class);

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private CompetitionLifecycleService competitionLifecycleService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private CompetitionHighscoreResetter highscoreResetter;

  @Autowired
  private GameService gameService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private CompetitionIdUpdater competitionIdUpdater;

  @Autowired
  private WovpPatchService wovpPatchService;

  @Autowired
  private GameStatusService gameStatusService;

  /**
   * The error of the last synchronization, shown in the WOVP competitions view.
   */
  private volatile String lastSyncError;
  private volatile int lastSyncErrorStatusCode;
  private volatile Date lastSyncDate;

  @Nullable
  public String getLastSyncError() {
    return lastSyncError;
  }

  public int getLastSyncErrorStatusCode() {
    return lastSyncErrorStatusCode;
  }

  @Nullable
  public Date getLastSyncDate() {
    return lastSyncDate;
  }

  public synchronized boolean synchronizeWovp(String apiKey, boolean forceReload) {
    lastSyncDate = new Date();
    try {
      LOG.debug("------------------------------- WOVP SYNC -----------------------------------------------------------");
      WOVPSettings wovpSettings = preferencesService.getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
      if (!StringUtils.isEmpty(apiKey) && wovpSettings.isEnabled()) {
        Wovp wovp = Wovp.create(apiKey);
        Challenges challenges = wovp.getChallenges(forceReload);
        if (challenges != null) {
          List<Competition> weeklyCompetitions = competitionService.getWeeklyCompetitions();
          List<String> challengeIds = challenges.getItems().stream().map(Challenge::getId).toList();
          //every competition is assigned to one challenge only
          Set<Long> assignedCompetitionIds = new HashSet<>();
          for (Challenge challenge : challenges.getItems()) {
            LOG.debug("------------------------------> Sync of {}", challenge.getName());
            try {
              synchronizeChallenge(challenge, weeklyCompetitions, challengeIds, assignedCompetitionIds, wovpSettings, forceReload);
            }
            catch (Exception e) {
              LOG.error("Failed to synchronize WOVP challenge \"{}\": {}", challenge.getName(), e.getMessage(), e);
            }
          }

          runCompetitionCleanupCheck(challengeIds, weeklyCompetitions);
          runGameCleanupCheck();
          runTelemetryPatchCheck(wovpSettings);
          runTelemetryCleanupCheck(wovpSettings);
        }
        lastSyncError = null;
        lastSyncErrorStatusCode = 0;
        return true;
      }
      //nothing to synchronize, an old error does not apply anymore
      lastSyncError = null;
      lastSyncErrorStatusCode = 0;
    }
    catch (WovpRequestException e) {
      //already logged by the connector
      LOG.warn("Failed to synchronize with WOVP: {}", e.getMessage());
      lastSyncError = e.getMessage();
      lastSyncErrorStatusCode = e.getStatusCode();
    }
    catch (Exception e) {
      LOG.error("Failed to synchronize with WOVP: {}", e.getMessage(), e);
      lastSyncError = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
      lastSyncErrorStatusCode = e instanceof WovpRequestException ? ((WovpRequestException) e).getStatusCode() : 0;
    }
    finally {
      LOG.debug("------------------------------- /WOVP SYNC ----------------------------------------------------------");
    }
    return false;
  }

  private void runCompetitionCleanupCheck(List<String> challengesIds, List<Competition> weeklyCompetitions) {
    for (Competition weeklyCompetition : weeklyCompetitions) {
      String uuid = weeklyCompetition.getUuid();
      if (!challengesIds.contains(uuid)) {
        competitionService.delete(weeklyCompetition.getId());
      }
    }
  }

  private void runGameCleanupCheck() {
    //clean old competition ids
    List<Competition> weeklyCompetitions = competitionService.getWeeklyCompetitions();
    List<Integer> games = frontendService.getCompetedGamesIds(CompetitionType.WEEKLY);
    for (int gameId : games) {
      runGameCleanupCheck(weeklyCompetitions, gameId);
    }
  }

  private void runGameCleanupCheck(List<Competition> weeklyCompetitions, int gameId) {
    TableDetails tableDetails = frontendService.getTableDetails(gameId);
    if (tableDetails == null) {
      return;
    }
    LOG.debug("Running WOVP tournament id cleanup check for {}", tableDetails.getGameDisplayName());
    if (!competitionIdUpdater.isCompeted(tableDetails, weeklyCompetitions, false)) {
      competitionIdUpdater.unsetTourneyId(tableDetails, CompetitionType.WEEKLY, gameId);
      LOG.info("Cleared {} competition id from {}", CompetitionType.WEEKLY, tableDetails.getGameDisplayName());
      Game game = gameService.getGame(gameId);
      if (game != null && !competitionService.isWheelBadgeClaimed(game, (Long) null)) {
        frontendStatusService.deAugmentWheel(game);
      }
    }
  }

  /**
   * Ensures that the tables of all weekly competitions contain the WOVP telemetry.
   * This runs as a separate pass, so that it also applies to existing competitions, e.g. after the option has been enabled.
   */
  private void runTelemetryPatchCheck(WOVPSettings wovpSettings) {
    if (!wovpSettings.isAutoPatchTables()) {
      return;
    }
    for (Competition competition : competitionService.getWeeklyCompetitions()) {
      if (competition.getGameId() > 0) {
        for (Game game : getTelemetryGames(competition)) {
          applyTelemetryPatch(game, wovpSettings, true);
        }
      }
    }
  }

  /**
   * The matched table and its copies: the same table version may be installed for several emulators, a score can be
   * submitted for each of them.
   */
  private List<Game> getTelemetryGames(@NonNull Competition competition) {
    List<Game> result = new ArrayList<>();
    if (competition.getGameId() <= 0) {
      return result;
    }
    Game matched = gameService.getGame(competition.getGameId());
    if (matched != null) {
      result.add(matched);
    }
    if (!StringUtils.isEmpty(competition.getVpsTableId()) && !StringUtils.isEmpty(competition.getVpsTableVersionId())) {
      for (Game copy : gameService.getGamesByVpsTableId(competition.getVpsTableId(), competition.getVpsTableVersionId())) {
        if (copy.getId() != competition.getGameId() && copy.getGameFile() != null && copy.getGameFile().exists()) {
          result.add(copy);
        }
      }
    }
    return result;
  }

  /**
   * Removes the WOVP telemetry from tables that are not part of a weekly competition anymore.
   * <p>
   * Every table patched by the synchronizer has a "&lt;table&gt;.vpx.bak", which is deleted together with the telemetry.
   * So the backup marks the tables that still need a cleanup. Since this runs on every sync, a removal that has been
   * skipped, e.g. because the table was played at that moment, is retried on the next sync.
   */
  private void runTelemetryCleanupCheck(WOVPSettings wovpSettings) {
    if (!wovpSettings.isAutoPatchTables()) {
      return;
    }
    for (Game game : gameService.getGames()) {
      if (game.isVpxGame() && WovpPatchService.hasBackup(game)) {
        applyTelemetryPatch(game, wovpSettings, false);
      }
    }
  }

  /**
   * Adds or removes the WOVP telemetry of the given table.
   * A backup of the table is created before it is patched, which is deleted again when the telemetry is removed.
   * The telemetry is only removed when the table is not used by any other weekly competition.
   */
  private void applyTelemetryPatch(@Nullable Game game, @NonNull WOVPSettings wovpSettings, boolean add) {
    if (game == null || !wovpSettings.isAutoPatchTables() || !game.isVpxGame()) {
      return;
    }
    String action = add ? "patch" : "removal";
    try {
      if (!add && competitionService.getWeeklyCompetitions().stream().anyMatch(c -> getTelemetryGames(c).stream().anyMatch(g -> g.getId() == game.getId()))) {
        return;
      }
      //tables patched with an outdated telemetry script are updated
      boolean done = add ? wovpPatchService.isPatchUpToDate(game.getId()) : !wovpPatchService.isTelemetryPresent(game.getId());
      if (done) {
        return;
      }
      GameStatus status = gameStatusService.getStatus();
      if (status != null && status.getGameId() == game.getId()) {
        LOG.info("Skipped WOVP telemetry {} for \"{}\", the table is currently played.", action, game.getGameDisplayName());
        return;
      }

      WovpPatchResult result = add ? wovpPatchService.patch(game.getId(), true) : wovpPatchService.removeTelemetry(game.getId());
      if (result.getStatus() == WovpPatchStatus.FAILED) {
        LOG.warn("WOVP telemetry {} for \"{}\" failed: {}", action, game.getGameDisplayName(), result.getMessage());
      }
      else {
        LOG.info("WOVP telemetry {} for \"{}\" finished: {}", action, game.getGameDisplayName(), result.getStatus());
      }
    }
    catch (Exception e) {
      LOG.error("WOVP telemetry {} for \"{}\" failed: {}", action, game.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Resolves the competition of the challenge:
   * <ol>
   *   <li>the competition that has been created for the challenge</li>
   *   <li>an outdated competition of the same mode, whose challenge does not exist anymore (the challenge has been
   *   replaced by the next one)</li>
   *   <li>a new competition</li>
   * </ol>
   * Matching the challenge id first ensures that two simultaneous challenges of the same mode do not take turns on
   * the same competition.
   */
  private void synchronizeChallenge(@NonNull Challenge challenge, @NonNull List<Competition> weeklyCompetitions, @NonNull List<String> challengeIds,
                                    @NonNull Set<Long> assignedCompetitionIds, @NonNull WOVPSettings wovpSettings, boolean forceReload) {
    String challengeId = challenge.getId();
    String mode = challenge.getChallengeTypeCode().name();

    Competition competition = weeklyCompetitions.stream()
        .filter(c -> challengeId.equals(c.getUuid()) && !assignedCompetitionIds.contains(c.getId()))
        .findFirst().orElse(null);
    boolean outdated = false;
    if (competition == null) {
      competition = weeklyCompetitions.stream()
          .filter(c -> mode.equals(c.getMode()) && !challengeIds.contains(c.getUuid()) && !assignedCompetitionIds.contains(c.getId()))
          .findFirst().orElse(null);
      outdated = competition != null;
    }

    if (competition == null) {
      updateCompetition(new Competition(), challenge, wovpSettings, true);
      return;
    }

    assignedCompetitionIds.add(competition.getId());
    Game game = gameService.getGame(competition.getGameId());
    //winner initials are not used for weekly competitions, they are set by older versions which finished them locally
    boolean legacyFinished = !StringUtils.isEmpty(competition.getWinnerInitials());
    //a challenge without a matched game has nothing to clean up, it is only matched again (the table may have been
    //installed in the meantime) and only saved if that changes anything
    boolean rematch = outdated || forceReload || legacyFinished || (game == null && competition.getGameId() > 0);
    if (rematch) {
      //run de-augmentation and id cleanup, they are applied again when the competition is saved
      competitionLifecycleService.notifyCompetitionDeleted(competition);
      refreshTags(game, wovpSettings, false);
      updateCompetition(competition, challenge, wovpSettings, true);
    }
    else if (game == null) {
      updateCompetition(competition, challenge, wovpSettings, false);
      //the telemetry of the previous table is removed by runTelemetryCleanupCheck, unless it has been selected again
    }
  }

  /**
   * @param forceSave the competition is saved (and its change notified) even if nothing has changed
   */
  private void updateCompetition(@NonNull Competition competition, @NonNull Challenge challenge, @NonNull WOVPSettings wovpSettings, boolean forceSave) {
    List<Object> previousState = competition.persistedState();
    boolean newChallenge = competition.getId() == null || !challenge.getId().equals(competition.getUuid());
    int previousGameId = newChallenge ? -1 : competition.getGameId();
    if (newChallenge) {
      //the competition now belongs to another challenge, its state starts from scratch
      competition.setHighscoreResetDone(false);
      competition.setStarted(false);
    }
    competition.setWinnerInitials(null);
    competition.setScore(null);

    competition.setIssues(null);
    competition.setUrl("https://worldofvirtualpinball.com/en/challenge/ranking?tab=challenges");
    competition.setUuid(challenge.getId());
    competition.setName(challenge.getName());
    competition.setBadge(wovpSettings.isBadgeEnabled() ? getBadgeName(challenge) : null);
    competition.setOwner("World Of Virtual Pinball");
    competition.setVpsTableId(challenge.getPinballTable().getExternalId());

    PinballTableVersion pinballTableVersion = challenge.getPinballTableVersion();
    String vpsVersion = pinballTableVersion != null ? pinballTableVersion.getExternalId() : null;
    competition.setVpsTableVersionId(vpsVersion);
    if (vpsVersion == null) {
      LOG.warn("WOVP did not set a VPS version id for challenge {}", challenge.getName());
      addIssue(competition, "WOVP did not set a VPS version id for this challenge.");
    }
    competition.setType(CompetitionType.WEEKLY.name());

    competition.setStartDate(challenge.getStartDateUTC().toInstant());
    competition.setEndDate(challenge.getEndDateUTC().toInstant());

    competition.setMode(challenge.getChallengeTypeCode().name());
    competition.setHighscoreReset(wovpSettings.isResetHighscores());

    List<Game> gameMatches = findMatchingGame(challenge.getPinballTable(), vpsVersion);
    if (gameMatches.isEmpty()) {
      logChange(newChallenge || previousGameId != -1, "No matching game found for weekly challenge \"{}\"", challenge.getChallengeTypeCode());
      addIssue(competition, ServerMessages.msg("competition.issue.no_matching_weekly_game", getModeName(challenge)));
      addIssue(competition, ServerMessages.msg("competition.issue.check_vps_matching"));
      competition.setGameId(-1);
    }
    else {
      for (Game gameMatch : gameMatches) {
        LOG.debug("Found matching wovp game for {}: {} / {} / {} / {}", challenge.getName(), gameMatch.getGameDisplayName(), gameMatch.getExtTableId(), gameMatch.getExtTableVersionId(), gameMatch.getModified());
      }

      Game game = gameMatches.getFirst();
      List<String> scriptMatchKeywords = challenge.getScriptMatchKeywords();
      if (validateGameScript(game, scriptMatchKeywords)) {
        LOG.debug("WOVP game validation successful, found phrase \"{}\" in VPX file {}", scriptMatchKeywords, game.getGameFileName());
        if (!highscoreResetter.applyResetOnce(competition, game, previousGameId)) {
          //not saved, the next synchronization applies the challenge and its reset
          return;
        }
        competition.setGameId(game.getId());
        refreshTags(game, wovpSettings, true);
        logChange(previousGameId != game.getId(), "Applying game \"{}\" for weekly challenge \"{}\"", game.getGameDisplayName(), challenge.getChallengeTypeCode());
      }
      else {
        competition.setGameId(-1);
        LOG.warn("WOVP game validation failed, did not find phrase \"{}\" in {}", scriptMatchKeywords, game.getGameFileName());
        addIssue(competition, ServerMessages.msg("competition.issue.wovp_validation_failed", game.getGameFileName()));
        addIssue(competition, ServerMessages.msg("competition.issue.check_vps_matching_existing"));
      }
    }

    if (!forceSave && competition.getId() != null && previousState.equals(competition.persistedState())) {
      LOG.debug("WOVP challenge \"{}\" is unchanged.", challenge.getName());
      return;
    }
    competitionService.save(competition);
  }

  private static void logChange(boolean changed, String msg, Object... args) {
    if (changed) {
      LOG.info(msg, args);
    }
    else {
      LOG.debug(msg, args);
    }
  }

  private List<Game> findMatchingGame(PinballTable pinballTable, String vpsVersion) {
    List<Game> gameMatches = gameService.getGamesByVpsTableId(pinballTable.getExternalId(), vpsVersion);
    List<Game> filteredMatches = gameMatches.stream().filter(g -> {
      if (g.getGameFile() == null || !g.getGameFile().exists()) {
        LOG.warn("Skipping WOVP match candidate \"{}\", game file does not exist: {}", g.getGameDisplayName(), g.getGameFile());
        return false;
      }
      TableDetails tableDetails = frontendService.getTableDetails(g.getId());
      return tableDetails != null && tableDetails.getStatus() > 0;
    }).collect(Collectors.toList());

    filteredMatches.sort(Comparator.comparing(Game::getModified, Comparator.nullsLast(Comparator.reverseOrder())));
    return filteredMatches;
  }

  private static void addIssue(@NonNull Competition competition, @NonNull String msg) {
    String issue = competition.getIssues() != null ? competition.getIssues() : "";
    if (!issue.isEmpty()) {
      issue += "|";
    }
    issue += msg;
    competition.setIssues(issue);
  }

  private boolean validateGameScript(Game game, @Nullable List<String> terms) {
    if (terms != null) {
      //the .vbs file next to the table wins over the script of the table
      String s = WovpPatchService.readEffectiveScript(game);
      for (String term : terms) {
        if (s == null || !s.contains(term)) {
          return false;
        }
      }
    }

    return true;
  }

  private void refreshTags(@Nullable Game game, @NonNull WOVPSettings wovpSettings, boolean add) {
    if (game != null) {
      if (wovpSettings.isTaggingEnabled()) {
        TableDetails tableDetails = frontendService.getTableDetails(game.getId());
        if (tableDetails == null) {
          return;
        }
        String tags = tableDetails.getTags();
        List<String> tagList = TaggingUtil.getTags(tags);
        List<String> weeklyTags = wovpSettings.getTags();
        boolean dirty = false;
        for (String weeklyTag : weeklyTags) {
          if (add && !tagList.contains(weeklyTag)) {
            tagList.add(weeklyTag);
            dirty = true;
          }
          else if (!add) {
            if (tagList.remove(weeklyTag)) {
              dirty = true;
            }
          }
        }

        if (dirty) {
          tableDetails.setTags(TaggingUtil.join(tagList));
          frontendService.saveTableDetails(game.getId(), tableDetails);
        }
      }
    }
  }

  private String getBadgeName(Challenge challenge) {
    switch (challenge.getChallengeTypeCode()) {
      case tournament: {
        return "wovp-ko";
      }
      case monthly_contracts: {
        return "wovp-contracts";
      }
      case extra: {
        return "wovp-extra";
      }
      case season:
      default: {
        return "wovp-main";
      }
    }
  }

  private String getModeName(Challenge challenge) {
    if (challenge.getChallengeTypeCode().name().equals("tournament")) {
      return "KO";
    }
    if (challenge.getChallengeTypeCode().name().equals("monthly_contracts")) {
      return "Monthly Contracts";
    }
    return StringUtils.capitalize(challenge.getChallengeTypeCode().name());
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
