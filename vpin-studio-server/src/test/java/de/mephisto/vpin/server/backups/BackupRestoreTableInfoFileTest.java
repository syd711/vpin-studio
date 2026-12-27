package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.backups.VpaArchiveUtil;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.server.AbstractVPinServerTest;
import de.mephisto.vpin.server.backups.adapters.vpa.BackupSourceAdapterFolder;
import de.mephisto.vpin.server.backups.adapters.vpa.TableBackupAdapterVpa;
import de.mephisto.vpin.server.directb2s.BackglassService;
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
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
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

  /**
   * The emulator's tables folder during the test, so that nothing is restored into the test system.
   */
  @TempDir
  File tempFolder;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private UniversalUploadService universalUploadService;

  @Autowired
  private CardService cardService;

  @Autowired
  private BackglassService backglassService;

  private GameEmulator emulator;
  private String gamesDirectory;
  private File tableFolder;
  private File b2sSettingsXml;
  private byte[] b2sSettings;

  @BeforeEach
  public void init() throws IOException {
    setupSystem();
    VpaArchiveUtil.setLegacyPasswords(List.of("test"));

    // the restore adds the table to the B2S server settings, which are shared and stay in the test system
    b2sSettingsXml = backglassService.getB2STableSettingsXml();
    b2sSettings = Files.readAllBytes(b2sSettingsXml.toPath());

    // the restored table goes to the emulator's tables folder, which is redirected into a temp folder
    // (a subfolder, the table backups folder is created next to it)
    File tablesFolder = new File(tempFolder, "Tables");
    FileUtils.copyFileToDirectory(VPREG_TABLE, tablesFolder);
    FileUtils.copyFileToDirectory(new File(VPREG_TABLE.getParentFile(), VPREG_B2S_NAME), tablesFolder);

    GameEmulator testEmulator = emulatorService.getGameEmulator(1);
    gamesDirectory = testEmulator.getGamesDirectory();
    testEmulator.setGamesDirectory(tablesFolder.getAbsolutePath());
    emulator = emulatorService.save(testEmulator);
    emulator.setPerTableFileStructureSupported(true);
    tableFolder = new File(tablesFolder, "Jaws");
  }

  @AfterEach
  public void cleanup() throws IOException {
    VpaArchiveUtil.setLegacyPasswords(List.of());
    GameEmulator testEmulator = emulatorService.getGameEmulator(1);
    testEmulator.setGamesDirectory(gamesDirectory);
    emulatorService.save(testEmulator);

    Files.write(b2sSettingsXml.toPath(), b2sSettings);
    backglassService.clearCache();
  }

  @Test
  public void restoredAsNewTable() {
    BackupDescriptor backup = createBackup();

    restore(backup, false);

    assertInfoFile(new File(tableFolder, VPREG_TABLE_NAME));
  }

  @Test
  public void restoredOverExistingTable() {
    BackupDescriptor backup = createBackup();

    restore(backup, true);

    assertInfoFile(new File(emulator.getGamesFolder(), VPREG_TABLE_NAME));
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
    new BackupInstallerJob(backup, universalUploadService, gameService, emulator, cardService, Locale.ENGLISH, replaceExisting,
        org.mockito.Mockito.mock(de.mephisto.vpin.server.vpx.VpxSettingsService.class), List.of()).execute(job);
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
