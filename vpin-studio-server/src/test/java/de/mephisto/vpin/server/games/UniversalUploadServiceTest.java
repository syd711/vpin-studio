package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.backups.adapters.vpa.VpaService;
import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.dmd.DMDService;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.fp.FuturePinballService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.mame.MameService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class UniversalUploadServiceTest {

  @Mock private GameService gameService;
  @Mock private DMDService dmdService;
  @Mock private VPinMameService vPinMameService;
  @Mock private MameService mameService;
  @Mock private FuturePinballService futurePinballService;
  @Mock private AltColorService altColorService;
  @Mock private AltSoundService altSoundService;
  @Mock private MusicService musicService;
  @Mock private GameMediaService gameMediaService;
  @Mock private MediasFolderService mediasFolderService;
  @Mock private PupPacksService pupPacksService;
  @Mock private VpsService vpsService;
  @Mock private DiscordService discordService;
  @Mock private VPinMameRomAliasService VPinMameRomAliasService;
  @Mock private PreferencesService preferencesService;
  @Mock private EmulatorService emulatorService;
  @Mock private GameLifecycleService gameLifecycleService;
  @Mock private HighscoreBackupService highscoreBackupService;
  @Mock private DOFLinxService dofLinxService;
  @Mock private VpaService vpaService;
  @Mock private FrontendService frontendService;

  @Mock
  private de.mephisto.vpin.server.vr.VRService vrService;
  @Mock
  private de.mephisto.vpin.server.vpx.VpxSettingsService vpxSettingsService;

  @InjectMocks
  private UniversalUploadService universalUploadService;

  @Test
  void create_returnsEmptyDescriptor() {
    UploadDescriptor descriptor = universalUploadService.create();

    assertThat(descriptor).isNotNull();
    assertThat(descriptor.getGameId()).isEqualTo(0);
  }

  @Test
  void error_setsErrorMessage() {
    UploadDescriptor descriptor = universalUploadService.error("something went wrong");

    assertThat(descriptor).isNotNull();
    assertThat(descriptor.getError()).isEqualTo("something went wrong");
  }

  @Test
  void create_withMultipartFile_setsGameIdToZero() {
    var multipart = mock(org.springframework.web.multipart.MultipartFile.class);
    when(multipart.getOriginalFilename()).thenReturn("table.vpx");

    UploadDescriptor descriptor = universalUploadService.create(multipart);

    assertThat(descriptor.getGameId()).isEqualTo(0);
    assertThat(descriptor.getOriginalUploadFileName()).isEqualTo("table.vpx");
  }

  @Test
  void create_withMultipartFileAndGameId_setsGameId() {
    var multipart = mock(org.springframework.web.multipart.MultipartFile.class);
    when(multipart.getOriginalFilename()).thenReturn("table.vpx");

    UploadDescriptor descriptor = universalUploadService.create(multipart, 42);

    assertThat(descriptor.getGameId()).isEqualTo(42);
  }

  @Test
  void importFileBasedAssets_vrIniFile_isCopiedToVrIni(@TempDir Path tempDir) throws Exception {
    Game game = game(tempDir);
    Files.writeString(game.getIniFile().toPath(), "desktop");
    File upload = tempDir.resolve("upload.tmp").toFile();
    Files.writeString(upload.toPath(), "vr");

    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setGameId(1);
    descriptor.setOriginalUploadFileName("Table.vr.ini");
    descriptor.setTempFilename(upload.getAbsolutePath());

    universalUploadService.importFileBasedAssets(descriptor, AssetType.INI);

    assertThat(Files.readString(game.getIniFile().toPath())).isEqualTo("desktop");
    assertThat(Files.readString(game.getVRIniFile().toPath())).isEqualTo("vr");
  }

  @Test
  void importFileBasedAssets_iniOfTableWithFolderIni_createsTableIni(@TempDir Path tempDir) throws Exception {
    Game game = game(tempDir);
    Path folderIni = tempDir.resolve(tempDir.getFileName() + ".ini");
    Files.writeString(folderIni, "folder");
    assertThat(game.isIniShared()).isTrue();

    universalUploadService.importFileBasedAssets(iniUpload(tempDir), AssetType.INI);

    assertThat(Files.readString(folderIni)).isEqualTo("folder");
    assertThat(Files.readString(game.getIniFile().toPath())).isEqualTo("uploaded");
    assertThat(game.isIniShared()).isFalse();
  }

  @Test
  void importFileBasedAssets_iniOfTableWithProfileIni_replacesProfileIni(@TempDir Path tempDir) throws Exception {
    Game game = game(tempDir);
    game.setEmulator(mock(GameEmulator.class));
    Path profileIni = tempDir.resolve("Table_cab.ini");
    Files.writeString(profileIni, "profile");
    Files.writeString(game.getIniFile().toPath(), "default");
    Game.setProfileNameResolver(emulator -> "_cab");
    try {
      assertThat(game.isIniShared()).isFalse();
      universalUploadService.importFileBasedAssets(iniUpload(tempDir), AssetType.INI);
    }
    finally {
      Game.setProfileNameResolver(null);
    }

    assertThat(Files.readString(profileIni)).isEqualTo("uploaded");
    assertThat(Files.readString(game.getIniFile().toPath())).isEqualTo("default");
  }

  private static UploadDescriptor iniUpload(Path tempDir) throws IOException {
    Path upload = tempDir.resolve("upload.tmp");
    Files.writeString(upload, "uploaded");
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setGameId(1);
    descriptor.setOriginalUploadFileName("Some Table.ini");
    descriptor.setTempFilename(upload.toFile().getAbsolutePath());
    return descriptor;
  }

  @Test
  void importFileBasedAssets_archiveWithIniAndVrIni_restoresBoth(@TempDir Path tempDir) throws Exception {
    Game game = game(tempDir);
    File archive = tempDir.resolve("backup.zip").toFile();
    try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
      zip.putNextEntry(new ZipEntry("Table.vr.ini"));
      zip.write("vr".getBytes(StandardCharsets.UTF_8));
      zip.closeEntry();
      zip.putNextEntry(new ZipEntry("Table.ini"));
      zip.write("desktop".getBytes(StandardCharsets.UTF_8));
      zip.closeEntry();
    }

    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setGameId(1);
    descriptor.setOriginalUploadFileName("backup.zip");
    descriptor.setTempFilename(archive.getAbsolutePath());

    universalUploadService.importFileBasedAssets(descriptor, AssetType.INI);

    assertThat(Files.readString(game.getIniFile().toPath())).isEqualTo("desktop");
    assertThat(Files.readString(game.getVRIniFile().toPath())).isEqualTo("vr");
  }

  @Test
  void tablePupVideosFolder_vpx109WithoutPupFolder(@TempDir Path tempDir) {
    File tables = tempDir.resolve("Tables").toFile();
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7267");
    when(emulator.getGamesFolder()).thenReturn(tables);
    Game game = mock(Game.class);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getGameFile()).thenReturn(new File(tables, "Twister/Twister.vpx"));
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(de.mephisto.vpin.server.vpx.VpxPluginFolders.NONE);

    assertThat(universalUploadService.getTablePupVideosFolder(game)).isEqualTo(new File(tables, "Twister/pupvideos"));

    // a table in the tables folder itself shares it with all other tables
    when(game.getGameFile()).thenReturn(new File(tables, "Twister.vpx"));
    assertThat(universalUploadService.getTablePupVideosFolder(game)).isNull();
  }

  @Test
  void tablePupVideosFolder_notWithPupFolderOrOlderVpx(@TempDir Path tempDir) {
    File tables = tempDir.resolve("Tables").toFile();
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7267");
    when(emulator.getGamesFolder()).thenReturn(tables);
    Game game = mock(Game.class);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getGameFile()).thenReturn(new File(tables, "Twister/Twister.vpx"));
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(
        new de.mephisto.vpin.server.vpx.VpxPluginFolders(null, null, null, null, tempDir.resolve("PinUPSystem").toFile(), null, java.util.List.of()));
    assertThat(universalUploadService.getTablePupVideosFolder(game)).isNull();

    when(emulator.getEmulatorVersion()).thenReturn("10.8.1.3788");
    assertThat(universalUploadService.getTablePupVideosFolder(game)).isNull();
  }

  @Test
  void installTableFolderFiles_classicLayoutAtTheArchiveRoot(@TempDir Path tempDir) throws Exception {
    File zip = tempDir.resolve("Foo.zip").toFile();
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
      for (String name : new String[]{"Foo.vpx", "Foo.info", "Foo.pdf", "VPinMAME/roms/foo.zip", "PUPVideos/foo/screens.pup"}) {
        out.putNextEntry(new ZipEntry(name));
        out.write(name.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
      }
    }
    de.mephisto.vpin.restclient.util.UploaderAnalysis analysis = new de.mephisto.vpin.restclient.util.UploaderAnalysis(true, zip);
    analysis.analyze();
    analysis.setExclusions(new java.util.ArrayList<>(), new java.util.ArrayList<>());

    File tables = tempDir.resolve("Tables").toFile();
    File table = new File(tables, "Foo");
    Files.createDirectories(table.toPath());
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.isPerTableFileStructureSupported()).thenReturn(true);
    when(emulator.getGamesFolder()).thenReturn(tables);
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.8.1.3788");
    Game game = mock(Game.class);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getGameFile()).thenReturn(new File(table, "Foo.vpx"));
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setTempFilename(zip.getAbsolutePath());

    universalUploadService.installTableFolderFiles(descriptor, analysis, game);

    assertThat(new File(table, "Foo.pdf")).exists();
    assertThat(new File(table, "VPinMAME")).doesNotExist();
    assertThat(new File(table, "PUPVideos")).doesNotExist();
  }

  @Test
  void installTableFolderFiles_extractsWhatNoAssetInstallationTakes(@TempDir Path tempDir) throws Exception {
    File zip = tempDir.resolve("Twister (Sega 1996).zip").toFile();
    String folder = "Twister (Sega 1996)/";
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
      for (String name : new String[]{"Twister.vpx", "Twister (Sega 1996).ini", "Twister.directb2s", "Twister (Sega 1996).info",
          "Twister (Sega 1996).pdf", "Twister VR.ini", "user/VPReg.ini", "scripts/helper.vbs", "pinmame/roms/twst_404.zip",
          "pinmame/roms/twst_405.zip", "pinmame/alias.txt", "pinmame/samples/twst_405.zip", "medias/(Wheel) Twister (Sega 1996).png",
          "cache/Twister/used_textures.xml"}) {
        out.putNextEntry(new ZipEntry(folder + name));
        out.write(name.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
      }
    }
    de.mephisto.vpin.restclient.util.UploaderAnalysis analysis = new de.mephisto.vpin.restclient.util.UploaderAnalysis(true, zip);
    analysis.analyze();
    analysis.setExclusions(new java.util.ArrayList<>(), new java.util.ArrayList<>());

    File tables = tempDir.resolve("Tables").toFile();
    File table = new File(tables, "Twister");
    Files.createDirectories(new File(table, "pinmame/roms").toPath());
    Files.writeString(new File(table, "pinmame/roms/twst_405.zip").toPath(), "installed rom");
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.isPerTableFileStructureSupported()).thenReturn(true);
    when(emulator.getGamesFolder()).thenReturn(tables);
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.8.1.3788");
    Game game = mock(Game.class);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getGameFile()).thenReturn(new File(table, "Twister.vpx"));
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setTempFilename(zip.getAbsolutePath());

    int count = universalUploadService.installTableFolderFiles(descriptor, analysis, game);

    assertThat(count).isEqualTo(7);
    assertThat(new File(table, "Twister.pdf")).hasContent("Twister (Sega 1996).pdf");
    assertThat(new File(table, "Twister VR.ini")).exists();
    assertThat(new File(table, "user/VPReg.ini")).exists();
    assertThat(new File(table, "scripts/helper.vbs")).exists();
    assertThat(new File(table, "pinmame/roms/twst_404.zip")).exists();
    assertThat(new File(table, "pinmame/roms/twst_405.zip")).hasContent("installed rom");
    assertThat(new File(table, "pinmame/alias.txt")).exists();
    assertThat(new File(table, "pinmame/samples/twst_405.zip")).exists();
    // installed as table files, or by other steps
    assertThat(new File(table, "Twister (Sega 1996).ini")).doesNotExist();
    assertThat(new File(table, "Twister.ini")).doesNotExist();
    assertThat(new File(table, "Twister.directb2s")).doesNotExist();
    assertThat(new File(table, "medias")).doesNotExist();
    assertThat(new File(table, "cache")).doesNotExist();
  }

  @Test
  void restoredCheatOption_becomesPluginSetting(@TempDir Path tempDir) throws IOException {
    assertThat(VPinMameService.isCheatEnabled(java.util.Map.of("cheat", 1, "sound", 1))).isTrue();
    assertThat(VPinMameService.isCheatEnabled(java.util.Map.of("cheat", 0))).isFalse();
    assertThat(VPinMameService.isCheatEnabled(null)).isFalse();

    File ini = tempDir.resolve("Twister.ini").toFile();
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nShowGrill = 0\n");
    assertThat(GameMoveCopyService.writePinMameCheat(ini, "Twister")).isTrue();
    assertThat(Files.readString(ini.toPath())).contains("ShowGrill = 0", "[Plugin.PinMAME]", "Cheat = 1");
  }

  private Game game(Path tempDir) throws IOException {
    File gameFile = tempDir.resolve("Table.vpx").toFile();
    Files.writeString(gameFile.toPath(), "");
    Game game = new Game();
    game.setGameFile(gameFile);
    game.setGameFileName(gameFile.getName());
    when(gameService.getGame(1)).thenReturn(game);
    return game;
  }
}
