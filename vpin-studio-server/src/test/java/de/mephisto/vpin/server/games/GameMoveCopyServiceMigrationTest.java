package de.mephisto.vpin.server.games;

import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

/**
 * What a move/copy to VPX 10.9 has to carry over besides the table files: samples, included scripts and the per ROM
 * VPinMAME settings.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class GameMoveCopyServiceMigrationTest {

  @Spy
  private FolderLookupService folderLookupService = new FolderLookupService();
  @Mock
  private VPinMameService vPinMameService;
  @Mock
  private BackglassService backglassService;
  @Mock
  private de.mephisto.vpin.server.altsound.AltSoundService altSoundService;
  @Mock
  private de.mephisto.vpin.server.altcolor.AltColorService altColorService;
  @Mock
  private de.mephisto.vpin.server.vpx.VpxSettingsService vpxSettingsService;
  @Mock
  private de.mephisto.vpin.server.dmd.DMDService dmdService;
  @Mock
  private de.mephisto.vpin.server.music.MusicService musicService;
  @Mock
  private de.mephisto.vpin.server.puppack.PupPacksService pupPacksService;

  @Mock
  private de.mephisto.vpin.server.vps.VpsService vpsService;

  @Mock
  private de.mephisto.vpin.server.highscores.HighscoreService highscoreService;

  @Mock
  private de.mephisto.vpin.server.frontend.FrontendService frontendService;

  @Mock
  private de.mephisto.vpin.server.emulators.EmulatorService emulatorService;

  @Mock
  private GameService gameService;

  @Mock
  private MoveCopySpaceService moveCopySpaceService;

  @Mock
  private de.mephisto.vpin.server.vpx.VPXService vpxService;

  @Mock
  private de.mephisto.vpin.server.puppack.PupDmdService pupDmdService;

  @InjectMocks
  private GameMoveCopyService service;

  @TempDir
  File root;

  private GameEmulator source;
  private GameEmulator target;
  private Game original;
  private Game imported;

  @BeforeEach
  void setup() throws IOException {
    source = emulator("VPX 10.8", "10.8.0", false);
    target = emulator("VPX 10.9", "10.9.0", true);

    original = game(source, new File(source.getGamesFolder(), "Twilight Zone.vpx"));
    original.setId(1);
    original.setRom("tz_94h");
    imported = game(target, new File(target.getGamesFolder(), "Twilight Zone/Twilight Zone.vpx"));
    imported.setId(2);
    imported.setRom("tz_94h");
  }

  private GameEmulator emulator(String name, String version, boolean perTable) {
    GameEmulator emulator = new GameEmulator();
    File installation = new File(root, name);
    emulator.setInstallationDirectory(installation.getAbsolutePath());
    emulator.setGamesDirectory(new File(installation, "Tables").getAbsolutePath());
    emulator.setEmulatorVersion(version);
    emulator.setPerTableFileStructureSupported(perTable);
    return emulator;
  }

  private Game game(GameEmulator emulator, File gameFile) throws IOException {
    write(gameFile, "vpx");
    Game game = new Game();
    game.setEmulator(emulator);
    game.setGameFile(gameFile);
    game.setGameDisplayName("Twilight Zone");
    return game;
  }

  private static File write(File file, String content) throws IOException {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content);
    return file;
  }

  /** An existing folder can only be updated if it has the table, not if it only has leftover files */
  @Test
  void check_playlistsSpaceAndUpdatableCopies() {
    source.setId(10);
    target.setId(20);
    source.setType(de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball);
    target.setType(de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball);
    original.setGameFileName("Twilight Zone.vpx");
    original.setGameName("Twilight Zone");
    when(emulatorService.getGameEmulator(20)).thenReturn(target);
    when(gameService.getGame(1)).thenReturn(original);
    when(gameService.getGameByFilename(org.mockito.ArgumentMatchers.eq(20), any())).thenReturn(imported);
    when(frontendService.getFrontendConnector()).thenReturn(org.mockito.Mockito.mock(de.mephisto.vpin.server.frontend.FrontendConnector.class));
    de.mephisto.vpin.server.playlists.Playlist playlist = new de.mephisto.vpin.server.playlists.Playlist();
    playlist.setName("VPX");
    when(frontendService.getSqlPlaylistsToExtend(10, 20)).thenReturn(List.of(playlist));
    when(moveCopySpaceService.getMissingSpace(any(), any(), any(), any())).thenReturn(List.of(new MoveCopyCheck.MissingSpace("C:\\", 2, 1)));
    when(vpxSettingsService.getPluginFolders(any())).thenReturn(de.mephisto.vpin.server.vpx.VpxPluginFolders.NONE);

    de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheckDescriptor descriptor = new de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheckDescriptor();
    descriptor.setGameIds(List.of(1));
    descriptor.setTargetEmulatorId(20);
    descriptor.setSubfolderNaming(SubfolderNaming.TABLE_FILENAME);
    MoveCopyCheck check = service.check(descriptor);
    assertThat(check.getSqlPlaylists()).containsExactly("VPX");
    assertThat(check.getMissingSpace()).isEmpty();
    assertThat(check.getExistingFolderGameIds()).containsExactly(1);
    assertThat(check.getUpdatableGameIds()).containsExactly(1);

    assertThat(imported.getGameFile().delete()).isTrue();
    descriptor.setCheckSpace(true);
    check = service.check(descriptor);
    assertThat(check.getMissingSpace()).hasSize(1);
    assertThat(check.getUpdatableGameIds()).isEmpty();
  }

  @Test
  void resolveSubfolderName_vpsNameOrTableFilename() {
    original.setGameFileName("Folder/TZ_v1.2.vpx");
    assertThat(service.resolveSubfolderName(original, SubfolderNaming.VPS_NAME)).isEqualTo("TZ_v1.2");

    //the entry does not exist anymore
    original.setExtTableId("abc");
    assertThat(service.resolveSubfolderName(original, SubfolderNaming.VPS_NAME)).isEqualTo("TZ_v1.2");

    VpsTable vpsTable = new VpsTable();
    vpsTable.setName("Twilight Zone: Special");
    vpsTable.setManufacturer("Bally");
    vpsTable.setYear(1993);
    when(vpsService.getTableById("abc")).thenReturn(vpsTable);
    assertThat(service.resolveSubfolderName(original, SubfolderNaming.VPS_NAME)).isEqualTo("Twilight Zone - Special (Bally 1993)");
  }

  @Test
  void addTargetFiles_everyNamingWithoutCreatingFolders() {
    original.setGameName("TZ");
    original.setGameFileName("Folder/Twilight Zone.vpx");
    original.setGameDisplayName("Twilight Zone (Bally 1993)");

    MoveCopyCheck check = new MoveCopyCheck();
    service.addTargetFiles(check, original, target);
    File games = target.getGamesFolder();
    //the existing folder "Twilight Zone" is used after the user has confirmed it
    assertThat(check.getTargetFiles()).containsOnly(
        Map.entry(SubfolderNaming.TABLE_NAME, new File(games, "TZ/Twilight Zone.vpx").getAbsolutePath()),
        Map.entry(SubfolderNaming.TABLE_DISPLAY_NAME, new File(games, "Twilight Zone (Bally 1993)/Twilight Zone.vpx").getAbsolutePath()),
        Map.entry(SubfolderNaming.TABLE_FILENAME, new File(games, "Twilight Zone/Twilight Zone.vpx").getAbsolutePath()),
        Map.entry(SubfolderNaming.VPS_NAME, new File(games, "Twilight Zone/Twilight Zone.vpx").getAbsolutePath()));
    assertThat(check.getTargetFileWithoutSubfolder()).isNull();
    assertThat(new File(games, "TZ")).doesNotExist();
  }

  @Test
  void addTargetFiles_uniqueNamesForSharedFolders() throws IOException {
    GameEmulator shared = emulator("VPX 10.8 (2)", "10.8.0", false);
    File games = shared.getGamesFolder();
    write(new File(games, "Twilight Zone.vpx"), "vpx");
    new File(games, "TZ").mkdirs();
    original.setGameName("TZ");
    original.setGameFileName("Twilight Zone.vpx");

    MoveCopyCheck check = new MoveCopyCheck();
    service.addTargetFiles(check, original, shared);
    assertThat(check.getTargetFiles().get(SubfolderNaming.TABLE_NAME)).isEqualTo(new File(games, "TZ (1)/Twilight Zone.vpx").getAbsolutePath());
    assertThat(check.getTargetFileWithoutSubfolder()).isEqualTo(new File(games, "Twilight Zone (1).vpx").getAbsolutePath());

    original.setGameFileName("Folder/Twilight Zone.vpx");
    service.addTargetFiles(check, original, shared);
    assertThat(check.getTargetFileWithoutSubfolder()).isEqualTo(new File(games, "Folder/Twilight Zone.vpx").getAbsolutePath());
  }

  /** The source folder is deleted after a move, so the file would be lost */
  @Test
  void copyRom_withTheGodotOverrideOfVpmu() throws IOException {
    File rom = write(new File(root, "source/pinmame/roms/winchester_261112.zip"), "rom");
    File override = write(new File(rom.getParentFile(), "override.cfg"), "source");
    File targetRoms = new File(imported.getGameFolder(), "pinmame/roms");
    doReturn(rom).when(folderLookupService).getRomFile(original);
    doReturn(targetRoms).when(folderLookupService).getRomFolder(imported);

    org.springframework.test.util.ReflectionTestUtils.invokeMethod(service, "copyRomAndNvRam", original, imported);
    assertThat(new File(targetRoms, "winchester_261112.zip")).hasContent("rom");
    assertThat(new File(targetRoms, "override.cfg")).hasContent("source");

    //an existing one is kept
    write(override, "changed");
    org.springframework.test.util.ReflectionTestUtils.invokeMethod(service, "copyRomAndNvRam", original, imported);
    assertThat(new File(targetRoms, "override.cfg")).hasContent("source");
  }

  @Test
  void copySamples_romParentAndSystem80Speech() throws IOException {
    File sharedSamples = new File(root, "VPinMAME/samples");
    write(new File(sharedSamples, "tz_92.zip"), "parent");
    write(new File(sharedSamples, "s3250u3.zip"), "speech");
    write(new File(sharedSamples, "other.zip"), "other");
    File targetSamples = new File(imported.getGameFolder(), "pinmame/samples");
    original.setScripts(new String[]{"Sys80.vbs"});

    doReturn(targetSamples).when(folderLookupService).getSamplesFolder(imported);
    doAnswer(invocation -> {
      File file = new File(sharedSamples, invocation.getArgument(2, String.class));
      return file.isFile() ? file : null;
    }).when(folderLookupService).findPinMameFile(any(Game.class), any(String.class), any(String.class));
    when(vPinMameService.getCloneParents()).thenReturn(Map.of("tz_94h", "tz_92"));

    service.copySamples(original, imported, List.of());

    assertThat(new File(targetSamples, "tz_92.zip")).hasContent("parent");
    assertThat(new File(targetSamples, "s3250u3.zip")).hasContent("speech");
    assertThat(new File(targetSamples, "other.zip")).doesNotExist();
  }

  @Test
  void copyIncludedScripts_onlyScriptsMissingAtTheTarget() throws IOException {
    // own helper script of the 10.8 installation, a core script both installations have, one next to the table
    write(new File(source.getInstallationFolder(), "scripts/myhelpers.vbs"), "helpers");
    write(new File(source.getInstallationFolder(), "scripts/core.vbs"), "core 10.8");
    write(new File(target.getInstallationFolder(), "scripts/core.vbs"), "core 10.9");
    write(new File(source.getGamesFolder(), "TZ_options.vbs"), "options");
    original.setScripts(new String[]{"core.vbs", "myhelpers.vbs", "TZ_options.vbs", "missing.vbs"});

    service.copyIncludedScripts(original, imported, target);

    File tableScripts = new File(imported.getGameFolder(), "scripts");
    assertThat(new File(tableScripts, "myhelpers.vbs")).hasContent("helpers");
    assertThat(new File(tableScripts, "TZ_options.vbs")).hasContent("options");
    assertThat(new File(tableScripts, "core.vbs")).doesNotExist();
    assertThat(new File(tableScripts, "missing.vbs")).doesNotExist();
    assertThat(new File(target.getInstallationFolder(), "scripts/core.vbs")).hasContent("core 10.9");
  }

  @Test
  void copyIncludedScripts_neverOutsideOfTheTableFolder() throws IOException {
    write(new File(source.getInstallationFolder(), "scripts/core.vbs"), "core 10.8");
    original.setScripts(new String[]{"..\\scripts\\core.vbs"});

    service.copyIncludedScripts(original, imported, target);

    assertThat(new File(target.getInstallationFolder(), "scripts/core.vbs")).doesNotExist();
    assertThat(new File(imported.getGameFolder(), "core.vbs")).doesNotExist();
  }

  @Test
  void copyIncludedScripts_nextToTheTableForOlderVersions() throws IOException {
    GameEmulator older = emulator("VPX 10.7", "10.7.0", false);
    Game olderGame = game(older, new File(older.getGamesFolder(), "Twilight Zone.vpx"));
    write(new File(source.getInstallationFolder(), "scripts/myhelpers.vbs"), "helpers");
    original.setScripts(new String[]{"myhelpers.vbs"});

    service.copyIncludedScripts(original, olderGame, older);

    assertThat(new File(older.getGamesFolder(), "myhelpers.vbs")).hasContent("helpers");
  }

  @Test
  void migratePinMameSettings_cheatIntoTheTableIni() throws IOException {
    File ini = write(new File(imported.getGameFolder(), "Twilight Zone.ini"), "[TableOverride]\nBallTrail = 0\n");
    when(vPinMameService.isCheat(null, "tz_94h", null)).thenReturn(true);

    service.migratePinMameSettings(original, target, ini);

    assertThat(Files.readString(ini.toPath())).contains("BallTrail = 0", "[Plugin.PinMAME]", "Cheat = 1");
  }

  @Test
  void migratePinMameSettings_nothingWithoutCheatOrFromVpx109() throws IOException {
    File ini = new File(imported.getGameFolder(), "Twilight Zone.ini");

    service.migratePinMameSettings(original, target, ini);
    assertThat(ini).doesNotExist();

    when(vPinMameService.isCheat(null, "tz_94h", null)).thenReturn(true);
    original.setEmulator(emulator("Other 10.9", "10.9.1", true));
    service.migratePinMameSettings(original, target, ini);
    assertThat(ini).doesNotExist();
  }

  @Test
  void copyTableNamedFiles_ruleSheetsRenamedForTheTarget() throws IOException {
    File tables = source.getGamesFolder();
    write(new File(tables, "Twilight Zone.PDF"), "rules");
    write(new File(tables, "Twilight Zone.txt"), "notes");
    write(new File(tables, "Twilight Zone.exe"), "exe");
    write(new File(tables, "Twilight Zone 2.pdf"), "other table");
    File targetFolder = imported.getGameFolder();

    assertThat(GameMoveCopyService.copyTableNamedFiles(original.getGameFile(), targetFolder, "TZ.vpx")).isEqualTo(2);

    assertThat(new File(targetFolder, "TZ.PDF")).hasContent("rules");
    assertThat(new File(targetFolder, "TZ.txt")).hasContent("notes");
    assertThat(targetFolder.list()).doesNotContain("TZ.exe", "Twilight Zone 2.pdf");
  }

  @Test
  void copyTableNamedFolders_onlyFoldersOfTheTable() throws IOException {
    File tables = source.getGamesFolder();
    write(new File(tables, "Twilight Zone.UltraDMD/intro.gif"), "dmd");
    write(new File(tables, "twilight zone_assets/sub/a.png"), "asset");
    write(new File(tables, "Twilight Zone 2/b.png"), "other");
    write(new File(tables, "Twilight Zone_old/Twilight Zone_old.vpx"), "table");
    write(new File(tables, "music/c.mp3"), "music");
    File targetFolder = imported.getGameFolder();

    assertThat(GameMoveCopyService.copyTableNamedFolders(original.getGameFile(), targetFolder)).isEqualTo(2);

    assertThat(new File(targetFolder, "Twilight Zone.UltraDMD/intro.gif")).hasContent("dmd");
    assertThat(new File(targetFolder, "twilight zone_assets/sub/a.png")).hasContent("asset");
    assertThat(new File(targetFolder, "Twilight Zone 2")).doesNotExist();
    assertThat(new File(targetFolder, "Twilight Zone_old")).doesNotExist();
    assertThat(new File(targetFolder, "music")).doesNotExist();
  }

  @Test
  void copySharedPinMameFiles_tableFileUploadedOnItsOwn() throws IOException {
    File shared = new File(root, "VPinMAME");
    write(new File(shared, "nvram/tz_94h.nv"), "nvram");
    write(new File(shared, "cfg/tz_94h.cfg"), "cfg");
    write(new File(shared, "cfg/default.cfg"), "default");
    write(new File(shared, "samples/tz_94h.zip"), "samples");
    File table = imported.getGameFolder();
    write(new File(table, "pinmame/nvram/other.nv"), "x");
    imported.setRomAlias("tz_alias");
    target.setType(de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball);

    doReturn(true).when(folderLookupService).isPerTableFileStructure(imported);
    doReturn(new File(table, "pinmame/nvram")).when(folderLookupService).getNvRamFolder(imported);
    doReturn(new File(table, "pinmame/cfg")).when(folderLookupService).getCfgFolder(imported);
    doReturn(new File(table, "pinmame/samples")).when(folderLookupService).getSamplesFolder(imported);
    doReturn(new File(table, "pinmame/roms")).when(folderLookupService).getRomFolder(imported);
    doAnswer(invocation -> {
      File file = new File(new File(shared, invocation.getArgument(1, String.class)), invocation.getArgument(2, String.class));
      return file.isFile() ? file : null;
    }).when(folderLookupService).findPinMameFile(any(Game.class), any(String.class), any(String.class));
    when(vPinMameService.getCloneParents()).thenReturn(Map.of());

    service.copySharedPinMameFiles(imported);

    assertThat(new File(table, "pinmame/nvram/tz_94h.nv")).hasContent("nvram");
    assertThat(new File(table, "pinmame/cfg/tz_94h.cfg")).hasContent("cfg");
    assertThat(new File(table, "pinmame/cfg/default.cfg")).hasContent("default");
    assertThat(new File(table, "pinmame/samples/tz_94h.zip")).hasContent("samples");
    assertThat(de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService.getTableAliasMapping(table)).containsEntry("tz_alias", "tz_94h");
  }

  @Test
  void copyUserFiles_filesTheScriptNames() throws IOException {
    File sourceUser = new File(source.getInstallationFolder(), "User");
    write(new File(sourceUser, "TZ_settings.txt"), "settings");
    write(new File(sourceUser, "VPReg.stg"), "registry");
    write(new File(sourceUser, "other.txt"), "other");
    File targetUser = new File(imported.getGameFolder(), "user");
    doReturn(sourceUser).when(folderLookupService).getUserFolder(original);
    doReturn(targetUser).when(folderLookupService).getUserFolder(imported);

    service.copyUserFiles(original, imported, "Const F = \"User\\TZ_settings.txt\"\nx = \"VPReg.stg\"");

    assertThat(new File(targetUser, "TZ_settings.txt")).hasContent("settings");
    assertThat(new File(targetUser, "VPReg.stg")).doesNotExist();
    assertThat(new File(targetUser, "other.txt")).doesNotExist();
  }

  @Test
  void getLongestPath_relativeToTheTargetFolder() throws IOException {
    File pack = new File(root, "PUPVideos/tz");
    write(new File(pack, "Backglass/intro.mp4"), "v");
    write(new File(pack, "a.pup"), "p");

    String target = "C:\\Tables\\TZ\\pupvideos\\tz";
    assertThat(GameMoveCopyService.getLongestPath(pack, target)).isEqualTo(target.length() + 1 + "Backglass/intro.mp4".length());
  }

  @Test
  void copyResFile_skippedIfTheB2SPluginIgnoresIt() throws IOException {
    original.setGameFileName("Twilight Zone.vpx");
    source.setType(de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball);
    write(original.getResFile(), "# V2.0.0\n1920\n1080\n");
    File targetRes = new File(imported.getGameFile().getParentFile(), "Twilight Zone.res");

    when(backglassService.isScreenResIgnored(imported.getEmulatorId(), imported)).thenReturn(true);
    assertThat(service.copyResFile(original, imported, imported.getGameFile())).isFalse();
    assertThat(targetRes).doesNotExist();
    assertThat(original.getResFile()).exists();

    when(backglassService.isScreenResIgnored(imported.getEmulatorId(), imported)).thenReturn(false);
    assertThat(service.copyResFile(original, imported, imported.getGameFile())).isTrue();
    assertThat(targetRes).hasSameTextualContentAs(original.getResFile());
  }

  @Test
  void copyResFile_nothingSkippedWithoutResFile() throws IOException {
    original.setGameFileName("Twilight Zone.vpx");
    when(backglassService.isScreenResIgnored(imported.getEmulatorId(), imported)).thenReturn(true);
    assertThat(service.copyResFile(original, imported, imported.getGameFile())).isTrue();
  }

  @Test
  void copyCloneFiles_includesHighscoresButNoScriptOverride() throws IOException {
    File originalFolder = new File(target.getGamesFolder(), "TZ");
    Game table = game(target, new File(originalFolder, "TZ.vpx"));
    table.setRom("tz_94h");
    write(new File(originalFolder, "pinmame/roms/tz_94h.zip"), "rom");
    write(new File(originalFolder, "pinmame/nvram/tz_94h.nv"), "scores");
    write(new File(originalFolder, "pinmame/cfg/tz_94h.cfg"), "cfg");
    write(new File(originalFolder, "user/VPReg.ini"), "values");
    write(new File(originalFolder, "altsound/tz_94h/altsound.csv"), "csv");
    write(new File(originalFolder, "TZ.vbs"), "old script");
    write(new File(originalFolder, "TZ.nix"), "nixie");
    write(new File(originalFolder, "TZ.info"), "{}");
    File cloneFolder = new File(target.getGamesFolder(), "TZ Mod");
    Game clone = game(target, new File(cloneFolder, "TZ.vpx"));
    clone.setRom("tz_94h");

    mockLookups();

    service.prepareClone(table, cloneFolder);
    service.copyCloneFiles(table, clone);

    assertThat(new File(cloneFolder, "pinmame/roms/tz_94h.zip")).hasContent("rom");
    assertThat(new File(cloneFolder, "pinmame/nvram/tz_94h.nv")).hasContent("scores");
    assertThat(new File(cloneFolder, "pinmame/cfg/tz_94h.cfg")).hasContent("cfg");
    assertThat(new File(cloneFolder, "user/VPReg.ini")).hasContent("values");
    assertThat(new File(cloneFolder, "altsound/tz_94h/altsound.csv")).hasContent("csv");
    assertThat(new File(cloneFolder, "TZ.nix")).hasContent("nixie");
    assertThat(new File(cloneFolder, "TZ.info")).exists();
    assertThat(new File(cloneFolder, "TZ Mod.nix")).doesNotExist();
    assertThat(new File(cloneFolder, "TZ Mod.info")).doesNotExist();
    assertThat(new File(cloneFolder, "TZ.vbs")).doesNotExist();
    // the original stays untouched
    assertThat(new File(originalFolder, "TZ.vbs")).hasContent("old script");
    assertThat(new File(originalFolder, "pinmame/nvram/tz_94h.nv")).hasContent("scores");
  }

  @Test
  void copyCloneFiles_highscoreFilesNotNamedInTheScript() throws IOException {
    // found by the table name, the configured highscore file name does not exist
    File textFile = write(new File(source.getInstallationFolder(), "User/Apache-playmatic1975.txt"), "0");
    File iniFile = write(new File(source.getGamesFolder(), "apache_glf.ini"), "scores");
    original.setHsFileName("unknown");
    when(highscoreService.findHighscoreTextFile(original)).thenReturn(textFile);
    when(highscoreService.getHighscoreIniFile(original)).thenReturn(iniFile);
    mockLookups();

    service.copyCloneFiles(original, imported);

    File targetFolder = imported.getGameFile().getParentFile();
    assertThat(new File(targetFolder, "user/Apache-playmatic1975.txt")).hasContent("0");
    assertThat(new File(targetFolder, "apache_glf.ini")).hasContent("scores");
    assertThat(textFile).exists();
  }

  @Test
  void copyCloneFiles_originalWithSharedFolders() throws IOException {
    File shared = new File(root, "VPinMAME");
    write(new File(shared, "nvram/tz_94h.nv"), "scores");
    write(new File(target.getGamesFolder(), "Other.vpx"), "vpx");
    Game table = game(target, new File(target.getGamesFolder(), "TZ.vpx"));
    table.setRom("tz_94h");
    table.setRomAlias("tz_alias");
    write(new File(target.getGamesFolder(), "TZ.nix"), "nixie");
    write(new File(target.getGamesFolder(), "TZ.pdf"), "rules");
    File cloneFolder = new File(target.getGamesFolder(), "TZ Mod");
    Game clone = game(target, new File(cloneFolder, "TZ.vpx"));
    clone.setRom("tz_94h");
    mockLookups();
    when(vPinMameService.getNvRamFolder()).thenReturn(new File(shared, "nvram"));

    service.prepareClone(table, cloneFolder);
    service.copyCloneSidecarFiles(table, clone.getGameFile());
    service.copyCloneFiles(table, clone);

    assertThat(new File(cloneFolder, "pinmame/nvram/tz_94h.nv")).hasContent("scores");
    assertThat(Files.readString(new File(cloneFolder, "pinmame/alias.txt").toPath())).contains("tz_alias,tz_94h");
    assertThat(new File(cloneFolder, "TZ.nix")).hasContent("nixie");
    assertThat(new File(cloneFolder, "TZ.pdf")).hasContent("rules");
    assertThat(new File(cloneFolder, "Other.vpx")).doesNotExist();
  }

  private void mockLookups() {
    for (GameEmulator emulator : List.of(source, target)) {
      emulator.setType(de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball);
    }
    org.springframework.test.util.ReflectionTestUtils.setField(folderLookupService, "vPinMameService", vPinMameService);
    org.springframework.test.util.ReflectionTestUtils.setField(folderLookupService, "vpxSettingsService", vpxSettingsService);
    when(vpxSettingsService.getPluginFolders(any())).thenReturn(de.mephisto.vpin.server.vpx.VpxPluginFolders.NONE);
  }
}
