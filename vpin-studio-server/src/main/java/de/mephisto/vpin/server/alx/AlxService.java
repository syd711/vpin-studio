package de.mephisto.vpin.server.alx;

import de.mephisto.vpin.restclient.alx.AlxSummary;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.HighscoreVersion;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.Map;

@Service
public class AlxService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private HighscoreService highscoreService;

  @NonNull
  public AlxSummary getAlxSummary(int gameId) {
    AlxSummary summary = new AlxSummary();

    summary.setStartDate(frontendService.getStartDate());

    List<TableAlxEntry> alxData = gameId > 0 ? frontendService.getAlxData(gameId) : frontendService.getAlxData();

    // all games: one query instead of one per game
    Map<Integer, int[]> scoreCounts = gameId > 0 ? null : highscoreService.getScoreChangeCountsByGame();
    for (TableAlxEntry entry : alxData) {
      int[] counts = scoreCounts != null ? scoreCounts.getOrDefault(entry.getGameId(), new int[]{0, 0}) : countScoreChanges(entry.getGameId());
      entry.setScores(counts[0]);
      entry.setHighscores(counts[1]);
      summary.getEntries().add(entry);
    }
    return summary;
  }

  /**
   * @return [score changes, #1 scores] of a single game
   */
  private int[] countScoreChanges(int gameId) {
    List<HighscoreVersion> versions = highscoreService.getHighscoreVersionsByGame(gameId);
    int scores = (int) versions.stream().filter(score -> score.getChangedPosition() > 0).count();
    int highscores = (int) versions.stream().filter(score -> score.getChangedPosition() == 1).count();
    return new int[]{scores, highscores};
  }

  public AlxSummary getAlxSummary() {
    return getAlxSummary(-1);
  }

  public boolean deleteNumberPlaysForGame(int gameId) {
    return updateNumberOfPlaysForGame(gameId, 0);
  }

  public boolean deleteNumberOfPlaysForEmulator(int emulatorId) {
    if (emulatorId == -1) {
      List<GameEmulator> gameEmulators = emulatorService.getValidGameEmulators();
      for (GameEmulator gameEmulator : gameEmulators) {
        deleteNumberOfPlaysForEmu(gameEmulator.getId());
      }
    }
    else {
      deleteNumberOfPlaysForEmu(emulatorId);
    }
    return true;
  }

  public boolean deleteTimePlayedForGame(int gameId) {
    return updateSecondsPlayedForGame(gameId, 0);
  }

  public boolean deleteTimePlayedForEmulator(int emulatorId) {
    if (emulatorId == -1) {
      List<GameEmulator> gameEmulators = emulatorService.getValidGameEmulators();
      for (GameEmulator gameEmulator : gameEmulators) {
        deleteTimePlayedForEmu(gameEmulator.getId());
      }
    }
    else {
      deleteTimePlayedForEmu(emulatorId);
    }
    return true;
  }

  public boolean updateNumberOfPlaysForGame(int gameId, long value) {
    return frontendService.getFrontendConnector().updateNumberOfPlaysForGame(gameId, value);
  }

  public boolean updateSecondsPlayedForGame(int gameId, long seconds) {
    return frontendService.getFrontendConnector().updateSecondsPlayedForGame(gameId, seconds);
  }

  public void substractPlayTimeForGame(int gameId, long pauseDurationMs) {
    AlxSummary alxSummary = getAlxSummary(gameId);
    if (alxSummary != null && pauseDurationMs > 0 && !alxSummary.getEntries().isEmpty()) {
      long durationSec = pauseDurationMs / 1000;
      TableAlxEntry tableAlxEntry = alxSummary.getEntries().getFirst();
      if (tableAlxEntry.getTimePlayedSecs() > durationSec) {
        tableAlxEntry.setTimePlayedSecs((int) (tableAlxEntry.getTimePlayedSecs() - durationSec));
        updateSecondsPlayedForGame(gameId, tableAlxEntry.getTimePlayedSecs());
        LOG.info("Substracted {}ms of playtime from {}, new total playtime is {} seconds", pauseDurationMs, gameId, tableAlxEntry.getTimePlayedSecs());
      }
    }
  }

  //---------- Helper --------------------
  private void deleteNumberOfPlaysForEmu(int emulatorId) {
    List<Game> gamesByEmulator = frontendService.getGamesByEmulator(emulatorId);
    for (Game game : gamesByEmulator) {
      updateNumberOfPlaysForGame(game.getId(), 0);
    }
  }

  private void deleteTimePlayedForEmu(int emulatorId) {
    List<Game> gamesByEmulator = frontendService.getGamesByEmulator(emulatorId);
    for (Game game : gamesByEmulator) {
      updateSecondsPlayedForGame(game.getId(), 0);
    }
  }
}
