package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.iscored.IScoredResetState;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionHighscoreResetter;
import de.mephisto.vpin.server.competitions.CompetitionLifecycleService;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.competitions.iscored.IScoredTagService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import edu.umd.cs.findbugs.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Service;

import java.lang.invoke.MethodHandles;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ScheduledFuture;

@Service
public class IScoredCompetitionChangeListenerImpl extends DefaultCompetitionChangeListener implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static Duration PENDING_RESET_INTERVAL = Duration.ofMinutes(1);

  @Autowired
  private CompetitionLifecycleService competitionLifecycleService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private GameService gameService;

  @Autowired
  private HighscoreBackupService highscoreBackupService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private CompetitionHighscoreResetter highscoreResetter;

  @Autowired
  private IScoredTagService iScoredTagService;

  @Autowired
  private ThreadPoolTaskScheduler scheduler;

  private ScheduledFuture<?> pendingResetCheck;

  /**
   * The highscore reset is applied only once per game room game: the synchronization deletes and re-creates
   * subscriptions (e.g. when a game is hidden temporarily or the table does not match for a moment), this must not
   * wipe the scores again. All local tables matching the subscription are reset.
   * <p>
   * The reset is postponed while a table is played, see {@link #applyPendingResets()}.
   */
  @Override
  public synchronized void competitionCreated(@NonNull Competition competition) {
    if (!competition.getType().equals(CompetitionType.ISCORED.name()) || !competition.isHighscoreReset()) {
      return;
    }

    IScoredResetState resetState = preferencesService.getJsonPreference(PreferenceNames.ISCORED_RESET_STATE, IScoredResetState.class);
    String key = IScoredResetState.toKey(competition.getUrl(), competition.getVpsTableId(), competition.getVpsTableVersionId());
    if (resetState.getResetKeys().contains(key)) {
      LOG.info("Skipped highscore reset for {}, it has already been applied for this game room game.", competition);
      return;
    }

    //the reset would delete the scores that are played for the other game room, or have been reset for all versions already
    boolean allVersionsReset = resetState.getResetKeys().contains(IScoredResetState.toKey(competition.getUrl(), competition.getVpsTableId(), null));
    if (allVersionsReset || isSubscribedInOtherGameRoom(competition)) {
      LOG.info("Skipped highscore reset for {}, the table is part of a running iScored subscription.", competition);
      resetState.getResetKeys().add(key);
      save(resetState);
      return;
    }

    if (highscoreResetter.isResetBlocked()) {
      LOG.info("Postponed highscore reset for {}, a table is played.", competition);
      if (!resetState.getPendingKeys().contains(key)) {
        resetState.getPendingKeys().add(key);
        save(resetState);
      }
      schedulePendingResets();
      return;
    }
    applyReset(competition, resetState, key);
  }

  private boolean isSubscribedInOtherGameRoom(@NonNull Competition competition) {
    return competitionService.getIScoredSubscriptions().stream()
        .filter(c -> !Objects.equals(c.getUrl(), competition.getUrl()) && Objects.equals(c.getVpsTableId(), competition.getVpsTableId()))
        .anyMatch(c -> c.getVpsTableVersionId() == null || competition.getVpsTableVersionId() == null
            || c.getVpsTableVersionId().equals(competition.getVpsTableVersionId()));
  }

  /**
   * Removes the tags of the game room from all tables of the subscription, also if it has been deleted by the user.
   */
  @Override
  public void competitionDeleted(@NonNull Competition competition) {
    if (CompetitionType.ISCORED.name().equals(competition.getType()) && competition.getVpsTableId() != null) {
      for (Game game : gameService.getVpxAndFpGamesByVpsTableId(competition.getVpsTableId(), competition.getVpsTableVersionId())) {
        iScoredTagService.removeTags(competition, game);
      }
    }
  }

  private void applyReset(@NonNull Competition competition, @NonNull IScoredResetState resetState, @NonNull String key) {
    boolean pending = resetState.getPendingKeys().remove(key);
    List<Game> games = gameService.getVpxAndFpGamesByVpsTableId(competition.getVpsTableId(), competition.getVpsTableVersionId());
    if (games.isEmpty()) {
      if (pending) {
        save(resetState);
      }
      return;
    }

    for (Game game : games) {
      if (highscoreBackupService.backup(game) != null) {
        highscoreService.resetHighscore(game);
        LOG.info("Reset highscore of \"{}\" for {}", game.getGameDisplayName(), competition);
      }
    }

    resetState.getResetKeys().add(key);
    save(resetState);
  }

  private void save(@NonNull IScoredResetState resetState) {
    try {
      preferencesService.savePreference(resetState, true);
    }
    catch (Exception e) {
      LOG.error("Failed to store iScored reset state: {}", e.getMessage(), e);
    }
  }

  /**
   * Applies the postponed resets once no table is played anymore. Resets of deleted subscriptions are dropped.
   */
  synchronized void applyPendingResets() {
    try {
      IScoredResetState resetState = preferencesService.getJsonPreference(PreferenceNames.ISCORED_RESET_STATE, IScoredResetState.class);
      if (!resetState.getPendingKeys().isEmpty()) {
        if (highscoreResetter.isResetBlocked()) {
          return;
        }
        for (Competition subscription : competitionService.getIScoredSubscriptions()) {
          String key = IScoredResetState.toKey(subscription.getUrl(), subscription.getVpsTableId(), subscription.getVpsTableVersionId());
          if (subscription.isHighscoreReset() && resetState.getPendingKeys().contains(key)) {
            applyReset(subscription, resetState, key);
          }
        }
        if (!resetState.getPendingKeys().isEmpty()) {
          resetState.getPendingKeys().clear();
          save(resetState);
        }
      }
      if (pendingResetCheck != null) {
        pendingResetCheck.cancel(false);
        pendingResetCheck = null;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to apply postponed iScored highscore resets: {}", e.getMessage(), e);
    }
  }

  private void schedulePendingResets() {
    if (pendingResetCheck == null) {
      pendingResetCheck = scheduler.scheduleWithFixedDelay(this::applyPendingResets, Instant.now().plus(PENDING_RESET_INTERVAL), PENDING_RESET_INTERVAL);
    }
  }

  /**
   * Subscriptions that existed before the reset state was introduced have had their reset already,
   * they are remembered so that a re-creation does not reset them again.
   */
  public synchronized void rememberExistingResets(@NonNull List<Competition> iScoredSubscriptions) {
    IScoredResetState resetState = preferencesService.getJsonPreference(PreferenceNames.ISCORED_RESET_STATE, IScoredResetState.class);
    boolean dirty = false;
    for (Competition subscription : iScoredSubscriptions) {
      if (!subscription.isHighscoreReset()) {
        continue;
      }
      String key = IScoredResetState.toKey(subscription.getUrl(), subscription.getVpsTableId(), subscription.getVpsTableVersionId());
      if (!resetState.getResetKeys().contains(key) && !resetState.getPendingKeys().contains(key)) {
        resetState.getResetKeys().add(key);
        dirty = true;
      }
    }
    if (dirty) {
      save(resetState);
    }
    if (!resetState.getPendingKeys().isEmpty()) {
      schedulePendingResets();
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    competitionLifecycleService.addCompetitionChangeListener(this);
  }
}
