package de.mephisto.vpin.server.iscored;

import de.mephisto.vpin.connectors.iscored.GameRoom;
import de.mephisto.vpin.connectors.iscored.IScored;
import de.mephisto.vpin.connectors.iscored.IScoredGame;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.restclient.iscored.IScoredGameRoom;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.restclient.players.PlayerDomain;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.*;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * Submits new highscores to the iScored game rooms. The same rules as for the Discord posts apply: only scores that have been
 * made by playing the table are submitted, not the ones found after uploads, restored backups etc.
 */
@Service
public class IScoredHighscoreChangeListener implements HighscoreChangeListener, InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(IScoredHighscoreChangeListener.class);

  @Autowired
  private IScoredService iScoredService;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private PreferencesService preferencesService;

  @Override
  public void highscoreChanged(@NonNull HighscoreChangeEvent event) {
    IScoredSettings iScoredSettings = preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class);
    if (!iScoredSettings.isEnabled()) {
      LOG.info("Skipped iScored updates, it is not enabled.");
      SLOG.info("Skipped iScored updates, it is not enabled.");
      return;
    }

    Game game = event.getGame();
    Score newScore = event.getNewScore();

    if (!event.getEventOrigin().isPlayRelated()) {
      LOG.info("Ignored iScored highscore change, the score was not found by playing a table ({}).", event.getEventOrigin());
      SLOG.info("Ignored iScored highscore change, the score was not found by playing a table (" + event.getEventOrigin() + ").");
      return;
    }

    if (event.isEventReplay()) {
      LOG.info("Ignored iScored highscore change, the score {} is known already.", newScore.getFormattedScore());
      SLOG.info("Ignored iScored highscore change, the score " + newScore.getFormattedScore() + " is known already.");
      return;
    }

    //a default score of the table must not be submitted because a Discord member has the same initials
    if (event.isInitialScore() && (!event.isFirstPlayedScore() || PlayerDomain.DISCORD.name().equals(newScore.getPlayer().getDomain()))) {
      LOG.info("Ignored iScored highscore change, because the highscore {} was detected as initial (default) score.", newScore.getFormattedScore());
      SLOG.info("Ignored iScored highscore change, because the highscore " + newScore.getFormattedScore() + " was detected as initial (default) score.");
      return;
    }

    if (event.getNewScore().getPlayer() == null) {
      LOG.info("Ignored iScored highscore change, because no player set for this score.");
      SLOG.info("Ignored iScored highscore change, because no player set for this score.");
      return;
    }

    List<IScoredGame> gameRoomGamesForTable = new ArrayList<>();
    List<IScoredGameRoom> gameRooms = iScoredSettings.getGameRooms();
    for (IScoredGameRoom gameRoom : gameRooms) {
      //a reload is not required, since the synchronizer will take care of that
      GameRoom gr = IScored.getGameRoom(gameRoom.getUrl(), false);
      if (gr == null) {
        LOG.warn("Skipped iScored game room {}, it could not be loaded.", gameRoom.getUrl());
        SLOG.warn("Skipped iScored game room " + gameRoom.getUrl() + ", it could not be loaded.");
        continue;
      }
      List<IScoredGame> games = gr.getGames();
      for (IScoredGame iScoredGame : games) {
        if (!iScoredGame.isVpsTagged()) {
          continue;
        }

        if (iScoredGame.matches(game.getExtTableId(), game.getExtTableVersionId())) {
          if (iScoredGame.isGameLocked() || iScoredGame.isDisabled()) {
            LOG.info("Found matching game room game \"{}\", but it is disabled or locked.", iScoredGame.getName());
            SLOG.info("Found matching game room game \"" + iScoredGame.getName() + "\", but it is disabled or locked.");
            continue;
          }
          gameRoomGamesForTable.add(iScoredGame);
        }
        else if (iScoredGame.matchesTable(game.getExtTableId())) {
          String version = StringUtils.isEmpty(game.getExtTableVersionId()) ? "the table has no VPS version" : "the table has another VPS version";
          LOG.info("Skipped game room game \"{}\", it is restricted to a VPS version and {}.", iScoredGame.getName(), version);
          SLOG.info("Skipped game room game \"" + iScoredGame.getName() + "\", it is restricted to a VPS version and " + version + ".");
        }
      }
    }

    if (gameRoomGamesForTable.isEmpty()) {
      LOG.info("Ignored iScored highscore change, because no game room games found.");
      SLOG.info("Ignored iScored highscore change, because no game room games found.");
      return;
    }

    try {
      List<Competition> iScoredSubscriptions = competitionService.getIScoredSubscriptions();
      for (IScoredGame iScoredGame : gameRoomGamesForTable) {
        boolean isCompetitionAvailable = filterForMatchingCompetitions(iScoredSubscriptions, iScoredGame);
        if (!isCompetitionAvailable) {
          LOG.info("Found matching game room game \"{}\", but no matching iScored competition was created for them.", iScoredGame.getName());
          SLOG.info("Found matching game room game \"" + iScoredGame.getName() + "\", but no matching iScored competition was created for them.");
          continue;
        }

        iScoredService.submitScore(iScoredGame, newScore);
      }
    }
    catch (Exception e) {
      LOG.error("Failed emitting iScored highscore: {}", e.getMessage(), e);
      SLOG.error("Failed emitting iScored highscore: " + e.getMessage());
    }
  }

  /**
   * We have the list of eligible game room game. Check if there is a matching subscription of the same game room,
   * only post then. A subscription of another game room for the same table does not count.
   */
  private boolean filterForMatchingCompetitions(List<Competition> iScoredSubscriptions, IScoredGame iScoredGame) {
    for (Competition c : iScoredSubscriptions) {
      if (c.getUrl() != null && c.getUrl().equals(iScoredGame.getGameRoomUrl()) && iScoredGame.matches(c.getVpsTableId(), c.getVpsTableVersionId())) {
        return true;
      }
    }
    return false;
  }


  @Override
  public void highscoreUpdated(@NonNull Game game, @NonNull Highscore highscore) {

  }

  @Override
  public void afterPropertiesSet() throws Exception {
    if (Features.ISCORED_ENABLED) {
      highscoreService.addHighscoreChangeListener(this);
    }
  }
}
