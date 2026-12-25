package de.mephisto.vpin.server.competitions;

import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.system.SystemService;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Applies the highscore reset of synchronized competitions (WOVP, VPin Mania) once per competition.
 */
@Component
public class CompetitionHighscoreResetter {
  private final static Logger LOG = LoggerFactory.getLogger(CompetitionHighscoreResetter.class);

  @Autowired
  private HighscoreBackupService highscoreBackupService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  /**
   * An emulator that is running would write its highscores again when it is closed. The scores of a table that has just
   * been closed must be scanned first.
   */
  public boolean isResetBlocked() {
    return SystemService.isPinballEmulatorRunning()
        || frontendStatusService.isStudioLaunchDetected()
        || frontendStatusService.isTableExitInProgress();
  }

  /**
   * Resets the highscore of the given game if the competition requires it and it has not been done yet.
   * The reset is only applied when a table is matched for the first time, so a table that drops out of the matching
   * and comes back keeps its scores. Competitions matched before {@link Competition#isHighscoreResetDone()} existed
   * have previousGameId == game id and are only marked as done.
   * <p>
   * The reset is never applied while a table is played: the caller must not save the competition then,
   * so that the reset is applied by the next synchronization.
   *
   * @param previousGameId the game id the competition had before, -1 for new competitions or a new challenge
   * @return false if the reset is due, but has been postponed because an emulator is running
   */
  public boolean applyResetOnce(@NonNull Competition competition, @NonNull Game game, int previousGameId) {
    return applyResetOnce(competition, game, List.of(game), previousGameId);
  }

  /**
   * Same as {@link #applyResetOnce(Competition, Game, int)}, but resets all given copies of the table, e.g. the same table
   * installed for two emulators. The scores of all of them count for VPin Mania.
   */
  public boolean applyResetOnce(@NonNull Competition competition, @NonNull Game game, @NonNull List<Game> copies, int previousGameId) {
    if (competition.isHighscoreReset() && !competition.isHighscoreResetDone() && previousGameId != game.getId()) {
      if (isResetBlocked()) {
        LOG.info("Postponed highscore reset of \"{}\" for {}, a table is played.", game.getGameDisplayName(), competition);
        return false;
      }
      for (Game copy : copies) {
        if (highscoreBackupService.backup(copy) != null) {
          highscoreService.resetHighscore(copy);
          LOG.info("Reset highscore of \"{}\" for {}", copy.getGameDisplayName(), competition);
        }
      }
    }
    competition.setHighscoreResetDone(true);
    return true;
  }
}
