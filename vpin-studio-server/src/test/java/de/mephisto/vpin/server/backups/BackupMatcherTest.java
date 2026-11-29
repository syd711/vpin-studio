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
}
