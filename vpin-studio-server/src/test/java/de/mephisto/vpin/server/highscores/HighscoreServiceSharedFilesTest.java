package de.mephisto.vpin.server.highscores;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tables that share their highscore file must not be counted twice.
 */
public class HighscoreServiceSharedFilesTest {

  private static Highscore highscore(int gameId, String filename, String raw, long modified) {
    Highscore highscore = new Highscore();
    highscore.setGameId(gameId);
    highscore.setFilename(filename);
    highscore.setRaw(raw);
    highscore.setLastModified(Instant.ofEpochSecond(modified));
    return highscore;
  }

  @Test
  void keepsTheLatestHighscoreOfAFile() {
    List<Highscore> result = HighscoreService.distinctHighscoreFiles(List.of(
        highscore(1, "C:/nvram/mm.nv", "old", 10),
        highscore(2, "C:/nvram/mm.nv", "new", 20),
        // the registry file contains the scores of several tables
        highscore(3, "C:/User/VPReg.stg", "a", 5),
        highscore(4, "C:/User/VPReg.stg", "b", 4),
        highscore(5, "C:/User/VPReg.stg", "b", 3),
        highscore(6, null, "b", 2),
        highscore(7, null, "b", 1)));

    assertEquals(List.of(2, 3, 4, 6, 7), result.stream().map(Highscore::getGameId).toList());
  }
}
