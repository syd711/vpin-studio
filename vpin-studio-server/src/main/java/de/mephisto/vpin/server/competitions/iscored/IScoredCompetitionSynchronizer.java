package de.mephisto.vpin.server.competitions.iscored;

import de.mephisto.vpin.connectors.iscored.GameRoom;
import de.mephisto.vpin.connectors.iscored.IScored;
import de.mephisto.vpin.connectors.iscored.IScoredGame;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.competitions.IScoredSyncModel;
import de.mephisto.vpin.restclient.iscored.IScoredGameRoom;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionIdUpdater;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.listeners.IScoredCompetitionChangeListenerImpl;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class IScoredCompetitionSynchronizer implements InitializingBean, ApplicationListener<ApplicationReadyEvent>, TableStatusChangeListener, PreferenceChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(IScoredCompetitionSynchronizer.class);

  @Autowired
  private GameService gameService;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private IScoredTagService iScoredTagService;

  @Autowired
  private CompetitionIdUpdater competitionIdUpdater;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private IScoredCompetitionChangeListenerImpl iScoredCompetitionChangeListener;

  public boolean synchronizeGameRooms() {
    LOG.info("---------- Starting iScored Sync -----------------");
    IScoredSettings iScoredSettings = preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class);
    if (iScoredSettings.isEnabled()) {
      //the existing subscriptions are validated with the current state of the game rooms
      iScoredSettings.getGameRooms().stream().filter(IScoredGameRoom::isSynchronize).forEach(g -> IScored.getGameRoom(g.getUrl(), true));
    }

    List<Competition> iScoredSubscriptions = new ArrayList<>(competitionService.getIScoredSubscriptions());
    List<Game> knownGames = getAllKnownGames();

    releaseTables(knownGames, iScoredSubscriptions);
    synchronizeExistingCompetitions(iScoredSubscriptions, knownGames, iScoredSettings);

    if (iScoredSettings.isEnabled()) {
      List<IScoredGameRoom> gameRooms = iScoredSettings.getGameRooms();
      for (IScoredGameRoom gameRoom : gameRooms) {
        if (gameRoom.isSynchronize()) {
          IScoredSyncModel model = new IScoredSyncModel();
          model.setGameRoom(gameRoom);
          synchronize(model, knownGames);
        }
      }
    }
    return true;
  }

  public IScoredSyncModel synchronize(IScoredSyncModel syncModel) {
    List<Game> knownGames = getAllKnownGames();
    IScoredGameRoom gameRoom = syncModel.getGameRoom();
    if (syncModel.getGame() == null && gameRoom.isSynchronize()) {
      IScored.getGameRoom(gameRoom.getUrl(), syncModel.isInvalidate());
      syncModel.setInvalidate(false);
      releaseTables(knownGames, competitionService.getIScoredSubscriptions());
      synchronizeExistingCompetitions(gameRoom, knownGames, null);
    }
    return synchronize(syncModel, knownGames);
  }

  /**
   * Validates the existing subscriptions of a single game room, which must have been loaded already.
   *
   * @param vpsTableId only validates the subscriptions of this table, null for all
   */
  private void synchronizeExistingCompetitions(IScoredGameRoom gameRoom, List<Game> knownGames, @Nullable String vpsTableId) {
    IScoredSettings iScoredSettings = preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class);
    List<Competition> subscriptions = new ArrayList<>(competitionService.getIScoredSubscriptions());
    subscriptions.removeIf(c -> !gameRoom.getUrl().equals(c.getUrl()) || (vpsTableId != null && !vpsTableId.equals(c.getVpsTableId())));
    synchronizeExistingCompetitions(subscriptions, knownGames, iScoredSettings);
  }

  /**
   * Tables whose VPS version has been changed, e.g. by an upgrade to VPX 10.9, do not belong to their old subscriptions
   * anymore: removes the competition ids, tags and badges. Must be called before outdated subscriptions are deleted.
   */
  private void releaseTables(List<Game> games, List<Competition> iScoredSubscriptions) {
    for (Game game : games) {
      if (!game.getCompetitionTypes().contains(CompetitionType.ISCORED)) {
        continue;
      }
      List<Competition> released = competitionIdUpdater.removeOutdatedIScoredIds(game, iScoredSubscriptions);
      released.forEach(subscription -> iScoredTagService.removeTags(subscription, game));
      if (released.stream().anyMatch(c -> !StringUtils.isEmpty(c.getBadge()))
          && frontendStatusService.isWheelAugmented(game) && !competitionService.isWheelBadgeClaimed(game, (Long) null)) {
        frontendStatusService.deAugmentWheel(game);
      }
    }
  }

  /**
   * iScored game rooms are not restricted to a table format, so local lookups must include
   * both VPX and Future Pinball tables, not just gameService.getKnownGames(-1) (VPX only).
   */
  private List<Game> getAllKnownGames() {
    List<Game> knownGames = new ArrayList<>(gameService.getKnownGames(-1));
    knownGames.addAll(gameService.getKnownFpGames(-1));
    return knownGames;
  }

  private IScoredSyncModel synchronize(IScoredSyncModel syncModel, List<Game> knownGames) {
    if (syncModel.getGame() != null) {
      LOG.info("--- ------- iScored Sync ({})-----------------", syncModel.getGame().getName());
    }
    else {
      LOG.info("--- ------- iScored Sync ({})-----------------", syncModel.getGameRoom().getUrl());
    }

    GameRoom gameRoom = IScored.getGameRoom(syncModel.getGameRoom().getUrl(), syncModel.isInvalidate());
    if (gameRoom != null) {
      List<Competition> iScoredSubscriptions = competitionService.getIScoredSubscriptions();

      //clean up invalid competitions
      if (syncModel.getGameRoom().isSynchronize() || (syncModel.getGame() != null && syncModel.isManualSubscription())) {
        if (syncModel.getGame() != null) {
          synchronizeGame(syncModel, syncModel.getGame(), iScoredSubscriptions, knownGames);
          LOG.info("Synchronization finished: {} ({})", syncModel.getGame().getName(), gameRoom.getUrl());
        }
        else {
          List<IScoredGame> games = gameRoom.getGames();
          for (IScoredGame game : games) {
            synchronizeGame(syncModel, game, iScoredSubscriptions, knownGames);
            LOG.info("Synchronization finished: {} ({})", game.getName(), gameRoom.getUrl());
          }
        }
      }
    }
    else {
      LOG.info("Cancelled sync, game room could not be loaded.");
    }

    LOG.info("--- ------- /iScored Sync ({})-----------------", syncModel.getGameRoom().getUrl());
    return syncModel;
  }

  /**
   * Checks if the existing iScored subscriptions are still valid.
   * If no game is found, the subscription is deleted too.
   *
   * @param iScoredSubscriptions
   * @param knownGames
   * @param iScoredSettings
   */
  private void synchronizeExistingCompetitions(List<Competition> iScoredSubscriptions, List<Game> knownGames, IScoredSettings iScoredSettings) {
    long start = System.currentTimeMillis();
    List<Competition> subs = new ArrayList<>(iScoredSubscriptions);
    for (Competition iScoredSubscription : subs) {
      //the game room config (and therefore its tags) is kept independently of the global enabled flag
      Optional<IScoredGameRoom> anyGameRoomMatch = iScoredSettings.getGameRooms().stream().filter(g -> g.getUrl().equals(iScoredSubscription.getUrl())).findAny();

      if (!iScoredSettings.isEnabled()) {
        deleteSubscription(iScoredSubscriptions, iScoredSubscription);
        LOG.info("Deleted competition {} because iScored is not enabled.", iScoredSubscription);
        continue;
      }

      //delete if the game room does not exists anymore
      if (anyGameRoomMatch.isEmpty()) {
        deleteSubscription(iScoredSubscriptions, iScoredSubscription);
        LOG.info("Deleted competition {} because no matching iScored Game Room found for URL {}", iScoredSubscription, iScoredSubscription.getUrl());
        continue;
      }
      IScoredGameRoom iScoredGameRoom = anyGameRoomMatch.get();

      //skip validation if the game room could not be loaded (transient network failure, API error)
      GameRoom gameRoom = IScored.getGameRoom(iScoredSubscription.getUrl(), false);
      if (gameRoom == null) {
        LOG.warn("Skipped validation of competition '{}' because iScored Game Room could not be loaded for URL {} — keeping existing subscription", iScoredSubscription.getName(), iScoredSubscription.getUrl());
        continue;
      }

      IScoredGame iScoredGame = gameRoom.getGameByVps(iScoredSubscription.getVpsTableId(), iScoredSubscription.getVpsTableVersionId());

      //no matching game found in the game room, so it has been removed
      if (iScoredGame == null) {
        deleteSubscription(iScoredSubscriptions, iScoredSubscription);
        LOG.info("Deleted competition {} because no matching Game Room game found for VPS table/version: {}/{}", iScoredSubscription, iScoredSubscription.getVpsTableId(), iScoredSubscription.getVpsTableVersionId());
        continue;
      }

      if (iScoredGame.isGameHidden() && iScoredGameRoom.isIgnoreHidden()) {
        deleteSubscription(iScoredSubscriptions, iScoredSubscription);
        LOG.info("Deleted competition {} because the matching game is hidden", iScoredSubscription);
        continue;
      }

      if (iScoredGame.isAllVersionsEnabled() && !StringUtils.isEmpty(iScoredSubscription.getVpsTableVersionId())) {
        deleteSubscription(iScoredSubscriptions, iScoredSubscription);
        LOG.info("Deleted competition {} because the it has a VPS version id, but all versions are enabled.", iScoredSubscription);
        continue;
      }

      List<Game> matches = gameService.getGamesByVpsTableId(knownGames, iScoredSubscription.getVpsTableId(),
          iScoredGame.isAllVersionsEnabled() ? null : iScoredSubscription.getVpsTableVersionId());

      //no matching game exists anymore
      if (matches.isEmpty()) {
        deleteSubscription(iScoredSubscriptions, iScoredSubscription);
        LOG.info("Deleted competition {} because no matching table found for VPS table/version: {}/{}", iScoredSubscription, iScoredSubscription.getVpsTableId(), iScoredSubscription.getVpsTableVersionId());
      }
      else {
        for (Game match : matches) {
          synchronizeBadge(iScoredGameRoom, match);
          iScoredTagService.addTags(iScoredGameRoom, match);
          competitionIdUpdater.addIScoredId(iScoredSubscription, match);
        }
      }
    }
    LOG.info("Existing competitions sync took {}ms", (System.currentTimeMillis() - start));
  }

  private void synchronizeBadge(IScoredGameRoom iScoredGameRoom, Game game) {
    boolean wheelAugmented = frontendStatusService.isWheelAugmented(game);
    boolean setBadge = !StringUtils.isEmpty(iScoredGameRoom.getBadge());
    if (setBadge && !wheelAugmented) {
      frontendStatusService.augmentWheel(game, iScoredGameRoom.getBadge());
    }
    else if (!setBadge && wheelAugmented) {
      //the badge may belong to another competition of the table, e.g. an offline competition
      boolean claimed = competitionService.isWheelBadgeClaimed(game,
          c -> CompetitionType.ISCORED.name().equals(c.getType()) && iScoredGameRoom.getUrl().equals(c.getUrl()));
      if (!claimed) {
        frontendStatusService.deAugmentWheel(game);
      }
    }
  }

  private void deleteSubscription(List<Competition> iScoredSubscriptions, Competition iScoredSubscription) {
    competitionService.delete(iScoredSubscription.getId());
    iScoredSubscriptions.remove(iScoredSubscription);
  }

  /**
   * Resolves the local games matching the given iScored game's VPS settings and synchronizes
   * their badge and tags with the game room's configuration.
   */
  private List<Game> synchronizeMatchingGames(IScoredGameRoom iScoredGameRoom, IScoredGame game, List<Game> knownGames) {
    List<Game> matches;
    if (game.isAllVersionsEnabled()) {
      matches = gameService.getGamesByVpsTableId(knownGames, game.getVpsTableId(), null);
    }
    else {
      matches = gameService.getGamesByVpsTableId(knownGames, game.getVpsTableId(), game.getVpsTableVersionId());
    }

    for (Game match : matches) {
      synchronizeBadge(iScoredGameRoom, match);
      iScoredTagService.addTags(iScoredGameRoom, match);
    }
    return matches;
  }

  /**
   * Checks if a competition exists for the given game.
   * Invalid competitions have been cleaned up already at this point.
   *
   * @param syncModel
   * @param game
   * @param iScoredSubscriptions
   * @param knownGames
   */
  private void synchronizeGame(IScoredSyncModel syncModel, IScoredGame game, List<Competition> iScoredSubscriptions, List<Game> knownGames) {
    if (!game.isVpsTagged()) {
      LOG.info("Skipped synchronization of iScored game \"{}\": Game is not VPS tagged.", game.getName());
      return;
    }

    IScoredGameRoom iScoredGameRoom = syncModel.getGameRoom();
    if (game.isGameHidden() && iScoredGameRoom.isIgnoreHidden()) {
      LOG.info("Skipped synchronization of iScored game \"{}\": Game is hidden and ignored for synchronization.", game.getName());
      return;
    }

    //check if there is an existing competition
    for (Competition c : iScoredSubscriptions) {
      //another game room may have the same table
      if (iScoredGameRoom.getUrl().equals(c.getUrl()) && game.matches(c.getVpsTableId(), c.getVpsTableVersionId())) {
        for (Game match : synchronizeMatchingGames(iScoredGameRoom, game, knownGames)) {
          //tables that have been installed after the subscription was created
          competitionIdUpdater.addIScoredId(c, match);
        }
        return;
      }
    }

    List<Game> matches = synchronizeMatchingGames(iScoredGameRoom, game, knownGames);
    if (matches.isEmpty()) {
      LOG.info("Skipped synchronization of iScored game \"{}\": No local game found that matches this VPS settings (all versions enabled: {}).", game.getName(), game.isAllVersionsEnabled());
      return;
    }

    Competition competition = new Competition();
    competition.setType(CompetitionType.ISCORED.name());
    competition.setName("iScored Subscription for " + game.getName());
    competition.setHighscoreReset(iScoredGameRoom.isScoreReset());
    competition.setBadge(iScoredGameRoom.getBadge());
    competition.setVpsTableId(game.getVpsTableId());
    competition.setVpsTableVersionId(game.isAllVersionsEnabled() ? null : game.getVpsTableVersionId());
    competition.setUrl(syncModel.getGameRoom().getUrl());
    competition.setUuid(UUID.randomUUID().toString());
    competitionService.save(competition);

    LOG.info("Create new iScored subscription: {}", competition.getName());
  }


  @Override
  public void onApplicationEvent(ApplicationReadyEvent event) {
    if (!Features.ISCORED_ENABLED) {
      return;
    }
    IScoredSettings iScoredSettings = preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class);
    List<Competition> subscriptions = competitionService.getIScoredSubscriptions();
    iScoredCompetitionChangeListener.rememberExistingResets(subscriptions);

    //a disabled iScored still runs the sync once if there are subscriptions left, so that they are cleaned up
    if (iScoredSettings.isEnabled() || !subscriptions.isEmpty()) {
      new Thread(() -> {
        long start = System.currentTimeMillis();
        Thread.currentThread().setName("IScored Initial Sync");
        LOG.info("----------------------------- Initial iScored Sync --------------------------------------------------");
        synchronizeGameRooms();
        LOG.info("----------------------------- /Initial iScored Sync -------------------------------------------------");
        LOG.info("Initial sync finished, took {}ms", (System.currentTimeMillis() - start));
      }).start();
    }
  }


  // ----------------------------- Table Status Changes ----------------------------------------------------------------
  @Override
  public void tableLaunched(TableStatusChangedEvent event) {

  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    IScoredSettings iScoredSettings = preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class);
    if (!iScoredSettings.isEnabled()) {
      return;
    }

    Game game = event.getGame();
    LOG.info("Running iScored game room sync after table exit for '{}'.", game.getGameDisplayName());

    List<Game> knownGames = getAllKnownGames();
    releaseTables(knownGames.stream().filter(g -> g.getId() == game.getId()).toList(), competitionService.getIScoredSubscriptions());
    for (IScoredGameRoom gameRoom : iScoredSettings.getGameRooms()) {
      if (!gameRoom.isSynchronize()) {
        continue;
      }
      GameRoom gr = IScored.getGameRoom(gameRoom.getUrl(), true);
      if (gr == null) {
        continue;
      }
      //only the played table, the highscore scan waits for this
      if (!StringUtils.isEmpty(game.getExtTableId())) {
        synchronizeExistingCompetitions(gameRoom, knownGames, game.getExtTableId());
      }

      IScoredGame iScoredGame = gr.getGameByVps(game.getExtTableId(), game.getExtTableVersionId());
      if (iScoredGame == null) {
        continue;
      }
      IScoredSyncModel model = new IScoredSyncModel();
      model.setGameRoom(gameRoom);
      model.setGame(iScoredGame);
      synchronize(model, knownGames);
    }
  }

  /**
   *   The dependency chain:
   *
   *   1. FrontendStatusService fires tableExited on all listeners sorted by priority descending (o2.getPriority() - o1.getPriority(), line 67).
   *   2. IScoredCompetitionSynchronizer.tableExited() runs first (priority=100) → calls synchronizeGameRooms() → calls synchronizeGame() → creates the Competition record in the database for any game that exists in an iScored game room but doesn't have a local subscription yet.
   *   3. DefaultTableAndFrontendStatusChangeListenerImpl.tableExited() runs after (default priority=-1) → calls highscoreService.scanScore() → which detects a new highscore and fires HighscoreChangeEvent.
   *   4. IScoredHighscoreChangeListener.highscoreChanged() handles that event → calls competitionService.getIScoredSubscriptions() → calls filterForMatchingCompetitions() (line 99):
   *   boolean isCompetitionAvailable = filterForMatchingCompetitions(iScoredSubscriptions, iScoredGame);
   *   if (!isCompetitionAvailable) {
   *       LOG.info("Found matching game room game \"{}\", but no matching iScored competition was created for them.");
   *       continue;  // ← score submission is silently skipped
   *   }
   *   iScoredService.submitScore(iScoredGame, newScore);
   *
   *   If the order were reversed — i.e., highscoreChanged fires before synchronizeGameRooms() has run — filterForMatchingCompetitions() finds no Competition record in the DB yet and returns false,
   *   so the score is never submitted to iScored for that session. The IScoredHighscoreChangeListener even acknowledges this dependency explicitly in the comment at line 71: "a reload
   *   is not required, since the synchronizer will take care of that".
   *
   *   In short: the Competition record must exist before highscoreChanged fires, and tableExited with priority=100 is what guarantees that ordering.
   */
  /**
   * The game rooms are loaded from iScored.
   */
  @Override
  public boolean isTableExitSlow() {
    return true;
  }

  @Override
  public int getPriority() {
    //we need a higher priority here since we need to run the sync before the highscore change event firing.
    return 100;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    frontendStatusService.addTableStatusChangeListener(this);
    preferencesService.addChangeListener(this);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (PreferenceNames.ISCORED_SETTINGS.equals(propertyName) && Features.ISCORED_ENABLED) {
      //also run when iScored has been disabled: the sync removes the subscriptions, competition ids, badges and tags then
      synchronizeGameRooms();
    }
  }
}
