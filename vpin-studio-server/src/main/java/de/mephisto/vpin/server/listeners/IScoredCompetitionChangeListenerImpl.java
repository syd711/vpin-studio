package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.iscored.IScoredResetState;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionLifecycleService;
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
import org.springframework.stereotype.Service;

import java.lang.invoke.MethodHandles;
import java.util.List;

@Service
public class IScoredCompetitionChangeListenerImpl extends DefaultCompetitionChangeListener implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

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

  /**
   * The highscore reset is applied only once per game room game: the synchronization deletes and re-creates
   * subscriptions (e.g. when a game is hidden temporarily or the table does not match for a moment), this must not
   * wipe the scores again. All local tables matching the subscription are reset.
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

    List<Game> games = gameService.getGamesByVpsTableId(competition.getVpsTableId(), competition.getVpsTableVersionId());
    if (games.isEmpty()) {
      return;
    }

    for (Game game : games) {
      if (highscoreBackupService.backup(game) != null) {
        highscoreService.resetHighscore(game);
        LOG.info("Reset highscore of \"{}\" for {}", game.getGameDisplayName(), competition);
      }
    }

    try {
      resetState.getResetKeys().add(key);
      preferencesService.savePreference(resetState, true);
    }
    catch (Exception e) {
      LOG.error("Failed to store iScored reset state: {}", e.getMessage(), e);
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
      if (!resetState.getResetKeys().contains(key)) {
        resetState.getResetKeys().add(key);
        dirty = true;
      }
    }
    if (dirty) {
      try {
        preferencesService.savePreference(resetState, true);
      }
      catch (Exception e) {
        LOG.error("Failed to store iScored reset state: {}", e.getMessage(), e);
      }
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    competitionLifecycleService.addCompetitionChangeListener(this);
  }
}
