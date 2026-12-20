package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.server.backups.adapters.TableBackupAdapterFactory;
import de.mephisto.vpin.server.backups.adapters.vpa.VpaService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.UniversalUploadService;
import de.mephisto.vpin.server.highscores.cards.CardService;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpauthenticators.VPAuthenticationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class BackupServiceTest {

  @Mock
  private SystemService systemService;
  @Mock
  private GameService gameService;
  @Mock
  private BackupSourceRepository backupSourceRepository;
  @Mock
  private JobService jobService;
  @Mock
  private TableBackupAdapterFactory tableBackupAdapterFactory;
  @Mock
  private EmulatorService emulatorService;
  @Mock
  private FrontendService frontendService;
  @Mock
  private CardService cardService;
  @Mock
  private UniversalUploadService universalUploadService;
  @Mock
  private VpaService vpaService;
  @Mock
  private VPAuthenticationService vpAuthenticationService;
  @Mock
  private PreferencesService preferencesService;

  @Mock
  private de.mephisto.vpin.server.vpx.VPXService vpxService;
  @Mock
  private de.mephisto.vpin.server.pinemhi.PINemHiService piNemHiService;

  @InjectMocks
  private BackupService service;

  @Test
  void checkRestore_hintsForAVpx109Target(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
    de.mephisto.vpin.server.games.GameEmulator emulator = org.mockito.Mockito.mock(de.mephisto.vpin.server.games.GameEmulator.class);
    org.mockito.Mockito.when(emulator.isVpxEmulator()).thenReturn(true);
    org.mockito.Mockito.when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7267");
    org.mockito.Mockito.when(emulatorService.getGameEmulator(2)).thenReturn(emulator);
    java.io.File ini = tempDir.resolve("VPinballX.ini").toFile();
    java.nio.file.Files.writeString(ini.toPath(), "[Plugin.PUP]\nEnable = 0\n[Plugin.B2S]\nEnable = 1\n[Plugin.PinMAME]\nEnable = 1\n");
    org.mockito.Mockito.when(vpxService.getVPXFile(emulator)).thenReturn(ini);

    de.mephisto.vpin.restclient.backups.BackupPackageInfo info = new de.mephisto.vpin.restclient.backups.BackupPackageInfo();
    de.mephisto.vpin.restclient.backups.BackupFileInfo b2s = new de.mephisto.vpin.restclient.backups.BackupFileInfo();
    b2s.setFileName("Twister.B2SPro");
    info.setDirectb2s(b2s);
    info.setPupPack(new de.mephisto.vpin.restclient.backups.BackupFileInfo());
    info.setRes(new de.mephisto.vpin.restclient.backups.BackupFileInfo());
    BackupDescriptor backup = org.mockito.Mockito.mock(BackupDescriptor.class);
    org.mockito.Mockito.when(backup.getPackageInfo()).thenReturn(info);
    org.mockito.Mockito.when(backup.getFilename()).thenReturn("Twister.vpa");
    BackupService spy = org.mockito.Mockito.spy(service);
    org.mockito.Mockito.doReturn(backup).when(spy).getBackupDescriptors(1L, "Twister.vpa");

    de.mephisto.vpin.restclient.games.descriptors.BackupRestoreCheckDescriptor descriptor = new de.mephisto.vpin.restclient.games.descriptors.BackupRestoreCheckDescriptor();
    descriptor.setEmulatorId(2);
    de.mephisto.vpin.restclient.games.descriptors.BackupRestoreDescriptor restore = new de.mephisto.vpin.restclient.games.descriptors.BackupRestoreDescriptor();
    restore.setArchiveSourceId(1L);
    restore.setFilename("Twister.vpa");
    descriptor.getBackups().add(restore);

    java.util.List<String> codes = spy.checkRestore(descriptor).getHints().stream()
        .map(de.mephisto.vpin.restclient.games.descriptors.MoveCopyHint::getCode).toList();
    org.assertj.core.api.Assertions.assertThat(codes).containsExactly("plugin_disabled", "pup_pack_setup", "b2spro_plugin", "res_file");

    // VPX 10.8 has no plugins to check
    org.mockito.Mockito.when(emulator.getEmulatorVersion()).thenReturn("10.8.0.1234");
    org.assertj.core.api.Assertions.assertThat(spy.checkRestore(descriptor).getHints()).isEmpty();
  }

  // ---- getBackupDescriptors ----

  @Test
  void getBackupDescriptors_emptyCacheReturnsEmptyList() {
    assertThat(service.getBackupDescriptors()).isEmpty();
  }

  @Test
  void getBackupDescriptors_bySourceId_notAuthenticated_returnsEmptyList() {
    when(vpAuthenticationService.isAuthenticated()).thenReturn(false);

    assertThat(service.getBackupDescriptors(1L)).isEmpty();
  }

  // ---- getBackupSources ----

  @Test
  void getBackupSources_emptyCacheReturnsEmptyList() {
    assertThat(service.getBackupSources()).isEmpty();
  }

  // ---- deleteBackupSource ----

  @Test
  void deleteBackupSource_unknownIdReturnsFalse() {
    assertThat(service.deleteBackupSource(999L)).isFalse();
  }

  // ---- getBackupSourceAdapter ----

  @Test
  void getBackupSourceAdapter_unknownIdReturnsNull() {
    assertThat(service.getBackupSourceAdapter(999L)).isNull();
  }
}
