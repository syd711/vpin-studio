package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.backups.VpaArchiveUtil;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.server.AbstractVPinServerTest;
import de.mephisto.vpin.server.backups.adapters.vpa.BackupSourceAdapterFolder;
import de.mephisto.vpin.server.backups.adapters.vpa.TableBackupAdapterVpa;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.UniversalUploadService;
import de.mephisto.vpin.server.highscores.cards.CardService;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.File;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A backup that is restored for a VPX 10.8.1+ emulator (the per table file layout is also used by VPX 10.9) gets the
 * table information file, even when the table was backed up from an older VPX version without one.
 */
@SpringBootTest
public class BackupRestoreTableInfoFileTest extends AbstractVPinServerTest {

  private static final String VPS_ID = "test-vps-id";

  @TempDir
  File backupFolder;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private UniversalUploadService universalUploadService;

  @Autowired
  private CardService cardService;

  private GameEmulator emulator;
  private boolean perTableSupported;
  private File tableFolder;

  @BeforeEach
  public void init() {
    setupSystem();
    VpaArchiveUtil.setPassword("test");
    emulator = emulatorService.getGameEmulator(1);
    perTableSupported = emulator.isPerTableFileStructureSupported();
    tableFolder = new File(emulator.getGamesFolder(), "Jaws");
  }

  @AfterEach
  public void cleanup() {
    emulator.setPerTableFileStructureSupported(perTableSupported);
    VpaArchiveUtil.setPassword(null);
    FileUtils.deleteQuietly(tableFolder);
    FileUtils.deleteQuietly(new File(emulator.getGamesFolder(), "Jaws.info"));
    FileUtils.deleteQuietly(emulator.getTableBackupsFolder());
  }

  @Test
  public void restoredAsNewTable() {
    BackupDescriptor backup = createBackup();
    emulator.setPerTableFileStructureSupported(true);

    restore(backup, false);

    assertInfoFile(new File(tableFolder, VPREG_TABLE_NAME));
  }

  @Test
  public void restoredOverExistingTable() {
    BackupDescriptor backup = createBackup();
    emulator.setPerTableFileStructureSupported(true);

    restore(backup, true);

    assertInfoFile(VPREG_TABLE);
  }

  private BackupDescriptor createBackup() {
    int gameId = gameService.getGameByFilename(1, VPREG_TABLE_NAME).getId();
    gameService.scanGame(gameId, true);
    gameService.vpsLink(gameId, VPS_ID, "test-version");
    Game game = gameService.getGame(gameId);
    BackupSource source = new BackupSource();
    source.setName("test");
    source.setLocation(backupFolder.getAbsolutePath());
    source.setEnabled(true);
    BackupSourceAdapterFolder sourceAdapter = new BackupSourceAdapterFolder(source);

    JobDescriptor job = new JobDescriptor();
    ((TableBackupAdapterVpa) tableBackupAdapterFactory.createAdapter(game, sourceAdapter, Locale.ENGLISH)).createBackup(job);
    assertThat(job.getError()).isNull();

    sourceAdapter.invalidate();
    return sourceAdapter.getBackupDescriptors().iterator().next();
  }

  private void restore(BackupDescriptor backup, boolean replaceExisting) {
    JobDescriptor job = new JobDescriptor();
    new BackupInstallerJob(backup, universalUploadService, gameService, emulator, cardService, Locale.ENGLISH, replaceExisting).execute(job);
    assertThat(job.getError()).isNull();
  }

  private void assertInfoFile(File tableFile) {
    assertThat(tableFile).isFile();
    VpxTableInfoFile info = VpxTableInfoFile.read(tableFile);
    assertThat(info).isNotNull();
    assertThat(info.getTitle()).isNotBlank();
    assertThat(info.getVpsId()).isEqualTo(VPS_ID);
  }
}
