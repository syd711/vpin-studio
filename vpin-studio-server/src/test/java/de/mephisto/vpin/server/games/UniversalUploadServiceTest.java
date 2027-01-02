package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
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
  @Mock
  private de.mephisto.vpin.server.vpx.FolderLookupService folderLookupService;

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
  void importFileBasedAssets_nixFile_isChecked(@TempDir Path tempDir) throws Exception {
    game(tempDir);
    Path installed = tempDir.resolve("Table.nix");
    Files.writeString(installed, "former");
    String layout = "- ScoreView\n\tVisuals:\n\t\t- DMD:\n\t\t\tSize: [128,32]\n\t\t\tGlass:\n\t\t\t\tImage: ./glass.png\n";

    // the existing file is kept
    UploadDescriptor invalid = nixUpload(tempDir, "Some.nix", layout.replace("Size", "Rect"));
    universalUploadService.importFileBasedAssets(invalid, AssetType.NIX);
    assertThat(invalid.getError()).contains("Some.nix", "Rect: [128,32]");
    assertThat(invalid.getWarning()).isNull();
    assertThat(Files.readString(installed)).isEqualTo("former");

    UploadDescriptor archive = nixUpload(tempDir, "Some.zip", "- ScoreView");
    universalUploadService.importFileBasedAssets(archive, AssetType.NIX);
    assertThat(archive.getError()).contains("Some.nix");
    assertThat(Files.readString(installed)).isEqualTo("former");

    UploadDescriptor valid = nixUpload(tempDir, "Some.zip", layout);
    universalUploadService.importFileBasedAssets(valid, AssetType.NIX);
    assertThat(valid.getError()).isNull();
    assertThat(valid.getWarning()).contains("./glass.png");
    assertThat(Files.readString(installed)).isEqualTo(layout);
  }

  private static UploadDescriptor nixUpload(Path tempDir, String fileName, String text) throws IOException {
    File upload = tempDir.resolve("upload-" + fileName).toFile();
    if (fileName.endsWith(".zip")) {
      try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(upload))) {
        zip.putNextEntry(new java.util.zip.ZipEntry("Some.nix"));
        zip.write(text.getBytes());
        zip.closeEntry();
      }
    }
    else {
      Files.writeString(upload.toPath(), text);
    }
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setGameId(1);
    descriptor.setOriginalUploadFileName(fileName);
    descriptor.setTempFilename(upload.getAbsolutePath());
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
  void importFileBasedAssets_keepTableSettings(@TempDir Path tempDir) throws Exception {
    Game game = game(tempDir);
    Path ini = game.getIniFile().toPath();
    Path vrIni = game.getVRIniFile().toPath();
    Path nix = tempDir.resolve("Table.nix");
    Files.writeString(ini, "mine");

    // only the missing files are installed
    UploadDescriptor descriptor = settingsUpload(tempDir, true);
    importSettings(descriptor);
    assertThat(Files.readString(ini)).isEqualTo("mine");
    assertThat(Files.readString(vrIni)).isEqualTo("uploaded");
    assertThat(Files.readString(nix)).isEqualTo("uploaded");

    Files.writeString(vrIni, "mine");
    Files.writeString(nix, "mine");
    importSettings(descriptor);
    assertThat(Files.readString(vrIni)).isEqualTo("mine");
    assertThat(Files.readString(nix)).isEqualTo("mine");

    // a restored backup always replaces them
    descriptor.setBackupRestoreMode(true);
    when(preferencesService.getJsonPreference(any(), any())).thenReturn(new de.mephisto.vpin.restclient.preferences.BackupRestoreSettings());
    importSettings(descriptor);
    assertThat(Files.readString(ini)).isEqualTo("uploaded");

    Files.writeString(ini, "mine");
    importSettings(settingsUpload(tempDir, false));
    assertThat(Files.readString(ini)).isEqualTo("uploaded");
    assertThat(Files.readString(vrIni)).isEqualTo("uploaded");
    assertThat(Files.readString(nix)).isEqualTo("uploaded");
  }

  @Test
  void importFileBasedAssets_keepTableSettings_folderFiles(@TempDir Path tempDir) throws Exception {
    Game game = game(tempDir);
    Files.writeString(tempDir.resolve(tempDir.getFileName() + ".ini"), "mine");
    Files.writeString(tempDir.resolve(tempDir.getFileName() + ".nix"), "mine");

    importSettings(settingsUpload(tempDir, true));

    assertThat(game.getIniFile()).doesNotExist();
    assertThat(tempDir.resolve("Table.nix")).doesNotExist();
  }

  private void importSettings(UploadDescriptor descriptor) throws Exception {
    UploaderAnalysis analysis = new UploaderAnalysis(false, new File(descriptor.getTempFilename()));
    analysis.analyze();
    universalUploadService.importFileBasedAssets(descriptor, analysis, AssetType.INI);
    universalUploadService.importFileBasedAssets(descriptor, analysis, AssetType.NIX);
  }

  private static UploadDescriptor settingsUpload(Path tempDir, boolean keep) throws IOException {
    File archive = tempDir.resolve("update.zip").toFile();
    try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
      for (String name : new String[]{"New.vpx", "New.ini", "New.vr.ini", "New.nix"}) {
        zip.putNextEntry(new ZipEntry(name));
        zip.write("uploaded".getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
      }
    }
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setGameId(1);
    descriptor.setUploadType(UploadType.uploadAndReplace);
    descriptor.setKeepTableSettings(keep);
    descriptor.setOriginalUploadFileName("update.zip");
    descriptor.setTempFilename(archive.getAbsolutePath());
    return descriptor;
  }

  @Test
  void importFileBasedAssets_archiveWithoutMatchingFile_isAnError(@TempDir Path tempDir) throws Exception {
    File archive = tempDir.resolve("upload.zip").toFile();
    try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
      zip.putNextEntry(new ZipEntry("readme.txt"));
      zip.write(1);
      zip.closeEntry();
    }
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setGameId(1);
    descriptor.setOriginalUploadFileName("upload.zip");
    descriptor.setTempFilename(archive.getAbsolutePath());

    universalUploadService.importFileBasedAssets(descriptor, AssetType.INI);

    assertThat(descriptor.getError()).contains("upload.zip").contains(".ini");
  }

  @Test
  void importFileBasedAssets_wrongFileType_isAnError(@TempDir Path tempDir) throws Exception {
    UploadDescriptor descriptor = iniUpload(tempDir);

    universalUploadService.importFileBasedAssets(descriptor, AssetType.POV);

    assertThat(descriptor.getError()).contains(".pov");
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

    // VPX prefers an existing folder next to the table, the old pack in it has to be replaced
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7267");
    File existing = new File(tables, "Twister/pupvideos");
    assertThat(existing.mkdirs()).isTrue();
    assertThat(universalUploadService.getTablePupVideosFolder(game)).isEqualTo(existing);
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

  @Test
  void installTableFolderFiles_tableWithoutRom(@TempDir Path tempDir) throws Exception {
    File table = installUpload(tempDir, null, null, "Fireball/", "Fireball.vpx", "user/Fireball.txt", "scripts/helper.vbs", "altsound/x/altsound.csv");

    assertThat(new File(table, "user/Fireball.txt")).exists();
    assertThat(new File(table, "scripts/helper.vbs")).exists();
    assertThat(new File(table, "altsound")).doesNotExist();
  }

  @Test
  void installTableFolderFiles_samplesAreNotExcluded(@TempDir Path tempDir) throws Exception {
    File table = installUpload(tempDir, null, null, "Fireball/", "Fireball.vpx", "pinmame/samples/fb.zip");
    assertThat(new File(table, "pinmame/samples/fb.zip")).exists();
  }

  @Test
  void installTableFolderFiles_mergesTheAliasFile(@TempDir Path tempDir) throws Exception {
    File aliasFile = tempDir.resolve("Tables/Fireball/pinmame/alias.txt").toFile();
    Files.createDirectories(aliasFile.getParentFile().toPath());
    Files.writeString(aliasFile.toPath(), "own,rom_1\n");

    installUpload(tempDir, UploadType.uploadAndReplace, null, "Fireball/", "Fireball.vpx", "pinmame/alias.txt=other,rom_2\nown,rom_3\n");

    assertThat(Files.readString(aliasFile.toPath())).contains("own,rom_1").contains("other,rom_2").doesNotContain("rom_3");
  }

  @Test
  void installTableFolderFiles_replaceKeepsSharedHighscores(@TempDir Path tempDir) throws Exception {
    Files.writeString(tempDir.resolve("shared.nv"), "own scores");
    lenient().when(folderLookupService.findPinMameFile(any(), eq("nvram"), eq("fb.nv"))).thenReturn(tempDir.resolve("shared.nv").toFile());
    lenient().when(folderLookupService.getLegacyUserFolder(any())).thenReturn(tempDir.toFile());

    File table = installUpload(tempDir, UploadType.uploadAndReplace, HighscoreType.EM, "Fireball/",
        "Fireball.vpx", "pinmame/nvram/fb.nv", "pinmame/nvram/fb_2.nv", "user/Fireball.txt");

    assertThat(new File(table, "pinmame/nvram/fb.nv")).doesNotExist();
    assertThat(new File(table, "pinmame/nvram/fb_2.nv")).exists();
    assertThat(new File(table, "user")).doesNotExist();
  }

  /**
   * @param entries the files of the archive below the folder, "name=content" or only the name
   * @return the folder of the installed table
   */
  private File installUpload(Path tempDir, UploadType type, HighscoreType highscoreType, String folder, String... entries) throws Exception {
    File zip = tempDir.resolve("upload.zip").toFile();
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
      for (String entry : entries) {
        String[] parts = entry.split("=", 2);
        out.putNextEntry(new ZipEntry(folder + parts[0]));
        out.write(parts[parts.length - 1].getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
      }
    }
    // like process(): the exclusions of the analysis are sent back by the client
    UploaderAnalysis analysis = new UploaderAnalysis(true, zip);
    analysis.analyze();
    analysis.setExclusions(analysis.getExcludedFiles(), analysis.getExcludedFolders());

    File tables = tempDir.resolve("Tables").toFile();
    File table = new File(tables, "Fireball");
    Files.createDirectories(table.toPath());
    GameEmulator emulator = mock(GameEmulator.class);
    lenient().when(emulator.isPerTableFileStructureSupported()).thenReturn(true);
    lenient().when(emulator.getGamesFolder()).thenReturn(tables);
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    Game game = mock(Game.class);
    lenient().when(game.getEmulator()).thenReturn(emulator);
    lenient().when(game.getGameFile()).thenReturn(new File(table, "Fireball.vpx"));
    lenient().when(game.getHighscoreType()).thenReturn(highscoreType);
    lenient().when(vpxSettingsService.getPluginFolders(any())).thenReturn(mock(de.mephisto.vpin.server.vpx.VpxPluginFolders.class, RETURNS_DEFAULTS));
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setTempFilename(zip.getAbsolutePath());
    descriptor.setUploadType(type);
    universalUploadService.installTableFolderFiles(descriptor, analysis, game);
    return table;
  }

  @Test
  void extractToSharedFolders_vpx109TableForAnOlderVersion(@TempDir Path tempDir) throws Exception {
    File archive = tempDir.resolve("table-folder.tfz").toFile();
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
      for (String name : new String[]{"pinmame/roms/parent.zip", "pinmame/roms/existing.zip", "pinmame/memmaps/x.map", "user/scores.txt",
          "user/VPReg.ini", "scripts/helper.vbs", "Rules.pdf", "music/a.mp3"}) {
        out.putNextEntry(new ZipEntry(name));
        out.write("backup".getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
      }
    }
    File tables = tempDir.resolve("Tables").toFile();
    File table = new File(tables, "Twister");
    File roms = tempDir.resolve("VPinMAME/roms").toFile();
    File user = tempDir.resolve("User").toFile();
    Files.createDirectories(roms.toPath());
    Files.writeString(new File(roms, "existing.zip").toPath(), "shared");
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getGamesFolder()).thenReturn(tables);
    Game game = mock(Game.class);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getGameFile()).thenReturn(new File(table, "Twister.vpx"));
    when(folderLookupService.getSharedPinMameFolder(emulator, "roms")).thenReturn(roms);
    when(folderLookupService.getUserFolder(game)).thenReturn(user);

    int count = universalUploadService.extractToSharedFolders(archive, game, new de.mephisto.vpin.restclient.preferences.BackupSettings());

    assertThat(count).isEqualTo(4);
    assertThat(new File(roms, "parent.zip")).hasContent("backup");
    assertThat(new File(roms, "existing.zip")).hasContent("shared");
    assertThat(user.list()).containsExactly("scores.txt");
    assertThat(table.list()).containsExactlyInAnyOrder("helper.vbs", "Rules.pdf");
  }
}
