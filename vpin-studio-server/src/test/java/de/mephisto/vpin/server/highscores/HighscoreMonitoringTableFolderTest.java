package de.mephisto.vpin.server.highscores;

import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

class HighscoreMonitoringTableFolderTest {

  @Test
  void onlyHighscoreFilesOfTheTableFoldersAreRelevant() {
    File table = new File("tables/Twister (1996)");
    assertTrue(HighscoreMonitoringService.isTableFolderFile(new File(table, "pinmame/nvram/twst_405.nv")));
    assertTrue(HighscoreMonitoringService.isTableFolderFile(new File(table, "user/VPReg.ini")));
    assertTrue(HighscoreMonitoringService.isTableFolderFile(new File(table, "user/score.txt")));
    assertFalse(HighscoreMonitoringService.isTableFolderFile(new File(table, "readme.txt")));
    assertFalse(HighscoreMonitoringService.isTableFolderFile(new File(table, "pinmame/twst_405.nv")));
    assertFalse(HighscoreMonitoringService.isTableFolderFile(new File("a.nv")));
  }
}
