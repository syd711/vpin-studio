package de.mephisto.vpin.server.competitions;

import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.system.SystemService;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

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
    if (competition.isHighscoreReset() && !competition.isHighscoreResetDone() && previousGameId != game.getId()) {
      if (SystemService.isPinballEmulatorRunning()) {
        LOG.info("Postponed highscore reset of \"{}\" for {}, an emulator is running.", game.getGameDisplayName(), competition);
        return false;
      }
      if (highscoreBackupService.backup(game) != null) {
        highscoreService.resetHighscore(game);
        LOG.info("Reset highscore of \"{}\" for {}", game.getGameDisplayName(), competition);
      }
    }
    competition.setHighscoreResetDone(true);
    return true;
  }
}
