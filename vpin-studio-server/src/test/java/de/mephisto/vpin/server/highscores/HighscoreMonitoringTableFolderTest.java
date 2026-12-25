package de.mephisto.vpin.server.highscores;

import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

class HighscoreMonitoringTableFolderTest {

  @Test
  void toGamesFolderPath_keepsForeignFolders(@org.junit.jupiter.api.io.TempDir File tempDir) throws Exception {
    File gamesFolder = new File(tempDir, "Tables");
    File table = new File(gamesFolder, "Twister").getCanonicalFile();
    // the same folder, but written differently
    File otherPath = new File(tempDir, "x/../Tables");
    new File(tempDir, "x").mkdirs();
    assertEquals(new File(otherPath, "Twister"), HighscoreMonitoringService.toGamesFolderPath(table, otherPath));
    File foreign = new File(tempDir, "Other/Twister").getCanonicalFile();
    assertEquals(foreign, HighscoreMonitoringService.toGamesFolderPath(foreign, gamesFolder));
    assertEquals(foreign, HighscoreMonitoringService.toGamesFolderPath(foreign, null));
  }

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
