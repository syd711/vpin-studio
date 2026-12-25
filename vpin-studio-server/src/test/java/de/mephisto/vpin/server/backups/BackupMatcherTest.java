package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class BackupMatcherTest {

  @Test
  void matchesByGameFileNameNotByDisplayName() {
    Game game = game("Medieval Madness", "mm_vpw.vpx", 1);

    assertThat(BackupMatcher.isBackupOf(manifest("MM_VPW.vpx", 0), game)).isTrue();
    assertThat(BackupMatcher.isBackupOf(manifest("mm_other.vpx", 0), game)).isFalse();
    assertThat(BackupMatcher.isBackupOf(null, game)).isFalse();
    assertThat(BackupMatcher.isBackupOf(new TableDetails(), game)).isFalse();
  }

  @Test
  void matchesFolderBasedTablesWithBothSeparators() {
    Game game = game("Medieval Madness", "MM\\mm.vpx", 1);

    assertThat(BackupMatcher.isBackupOf(manifest("MM/mm.vpx", 1), game)).isTrue();
  }

  @Test
  void comparesEmulatorsOnlyWhenKnown() {
    Game game = game("Medieval Madness", "mm.vpx", 1);

    assertThat(BackupMatcher.isBackupOf(manifest("mm.vpx", 1), game)).isTrue();
    assertThat(BackupMatcher.isBackupOf(manifest("mm.vpx", 0), game)).isTrue();
    assertThat(BackupMatcher.isBackupOf(manifest("mm.vpx", 2), game)).isFalse();
  }

  @Test
  void matchesTableMovedToAnotherEmulator() {
    // moved from the 10.8 emulator (id 1) into its own folder of the 10.9 emulator (id 2)
    Game moved = game("Medieval Madness", "Medieval Madness\\mm.vpx", 2);
    TableDetails backup = manifest("mm.vpx", 1);
    backup.setGameDisplayName("Medieval Madness");

    assertThat(BackupMatcher.isBackupOf(backup, moved)).isTrue();
    // another display name, e.g. a copy made by an older version
    assertThat(BackupMatcher.isBackupOf(backup, game("Medieval Madness (copy)", "Medieval Madness\\mm.vpx", 2))).isFalse();
    // another file, or the same emulator (another version of the table in another folder)
    assertThat(BackupMatcher.isBackupOf(backup, game("Medieval Madness", "Medieval Madness\\mm_v2.vpx", 2))).isFalse();
    assertThat(BackupMatcher.isBackupOf(backup, game("Medieval Madness", "Other\\mm.vpx", 1))).isFalse();
    // no display name in the manifest
    assertThat(BackupMatcher.isBackupOf(manifest("mm.vpx", 1), moved)).isFalse();
  }

  @Test
  void movedTableOnlyMatchesWhenTheSourceTableIsGone() {
    Game moved = game("Medieval Madness", "Medieval Madness\\mm.vpx", 2);
    TableDetails backup = manifest("mm.vpx", 1);
    backup.setGameDisplayName("Medieval Madness");

    // the table is installed on both emulators: each one keeps its own backups
    assertThat(BackupMatcher.isBackupOf(backup, moved, manifest -> true)).isFalse();
    assertThat(BackupMatcher.isBackupOf(backup, moved, manifest -> false)).isTrue();
    // the own backups are never affected
    assertThat(BackupMatcher.isBackupOf(manifest("mm.vpx", 1), game("Medieval Madness", "mm.vpx", 1), manifest -> true)).isTrue();
  }

  @Test
  void movedTableWithTheSamePath() {
    // moved without a folder of its own: the path stays, the emulator changes
    Game moved = game("Medieval Madness", "mm.vpx", 2);
    TableDetails backup = manifest("mm.vpx", 1);
    backup.setGameDisplayName("Medieval Madness");

    assertThat(BackupMatcher.isBackupOf(backup, moved, manifest -> false)).isTrue();
    // still installed on its own emulator: another table
    assertThat(BackupMatcher.isBackupOf(backup, moved, manifest -> true)).isFalse();
  }

  @Test
  void backupBaseNameKeepsTheWholeDisplayName() {
    assertThat(BackupMatcher.toBackupBaseName("AC/DC (Premium)", "acdc.vpx")).isEqualTo("AC-DC (Premium)");
    assertThat(BackupMatcher.toBackupBaseName("What? <Now>: \"Yes\"", "x.vpx")).isEqualTo("What- -Now-- -Yes-");
    assertThat(BackupMatcher.toBackupBaseName("Trailing.", "x.vpx")).isEqualTo("Trailing");
    assertThat(BackupMatcher.toBackupBaseName(null, "Folder\\table.vpx")).isEqualTo("table");
    assertThat(BackupMatcher.toBackupBaseName("  ", "table.vpx")).isEqualTo("table");
  }

  private static TableDetails manifest(String gameFileName, int emulatorId) {
    TableDetails details = new TableDetails();
    details.setGameFileName(gameFileName);
    details.setEmulatorId(emulatorId);
    return details;
  }

  private static Game game(String displayName, String gameFileName, int emulatorId) {
    Game game = mock(Game.class);
    when(game.getGameDisplayName()).thenReturn(displayName);
    when(game.getGameFileName()).thenReturn(gameFileName);
    when(game.getEmulatorId()).thenReturn(emulatorId);
    return game;
  }

  @Test
  void matchesTableRestoredIntoItsOwnFolderOfTheSameEmulator() {
    TableDetails backup = manifest("mm.vpx", 1);

    assertThat(BackupMatcher.isBackupOf(backup, game("Medieval Madness", "mm\\mm.vpx", 1), manifest -> false)).isTrue();
    assertThat(BackupMatcher.isBackupOf(backup, game("Medieval Madness", "mm (1)/mm.vpx", 1), manifest -> false)).isTrue();
    // the table of the tables folder is still installed
    assertThat(BackupMatcher.isBackupOf(backup, game("Medieval Madness", "mm/mm.vpx", 1), manifest -> true)).isFalse();
    assertThat(BackupMatcher.isBackupOf(backup, game("Medieval Madness", "mm v2/mm.vpx", 1), manifest -> false)).isFalse();
    assertThat(BackupMatcher.isBackupOf(manifest("Other/mm.vpx", 1), game("Medieval Madness", "mm/mm.vpx", 1), manifest -> false)).isFalse();
  }

  @Test
  void secondTableGetsItsOwnFolder(@org.junit.jupiter.api.io.TempDir java.io.File tables) throws Exception {
    de.mephisto.vpin.server.games.GameEmulator emulator = mock(de.mephisto.vpin.server.games.GameEmulator.class);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getGamesFolder()).thenReturn(tables);
    when(emulator.isPerTableFileStructureSupported()).thenReturn(true);
    assertThat(BackupInstallerJob.resolveSubfolder(emulator, "Williams\\MM\\mm.vpx")).isEqualTo("Williams/MM");

    java.io.File folder = new java.io.File(tables, "Williams/MM");
    assertThat(folder.mkdirs()).isTrue();
    assertThat(new java.io.File(folder, "mm.vpx").createNewFile()).isTrue();
    assertThat(BackupInstallerJob.resolveSubfolder(emulator, "Williams\\MM\\mm.vpx")).isEqualTo("Williams/MM (1)");

    when(emulator.isPerTableFileStructureSupported()).thenReturn(false);
    assertThat(BackupInstallerJob.resolveSubfolder(emulator, "Williams\\MM\\mm.vpx")).isEqualTo("Williams/MM");
  }
}
