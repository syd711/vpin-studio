package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class FolderLookupServiceTest {

  @Mock
  private SystemService systemService;
  @Mock
  private VPinMameService vPinMameService;
  @Mock
  private VpxSettingsService vpxSettingsService;

  @InjectMocks
  private FolderLookupService folderLookupService;

  @TempDir
  Path tempDir;

  // ---- getAltSoundFolder ----

  @Test
  void getAltSoundFolder_legacyLayout_usesEmulatorMameFolder() {
    GameEmulator emulator = legacyEmulator();
    when(emulator.getMameFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);

    File result = folderLookupService.getAltSoundFolder(game, "myrom");

    assertThat(result.getAbsolutePath()).contains("altsound");
    assertThat(result.getName()).isEqualTo("myrom");
  }

  // ---- getAltColorFolders ----

  @Test
  void getAltColorFolders_legacyLayout_usesEmulatorMameFolderWhenConfigured() {
    // the emulator's own VPinMAME folder (derived from its configured installation directory) takes
    // precedence, since it is correct even when Windows has no file association to auto-detect it from
    GameEmulator emulator = legacyEmulator();
    File mameFolder = tempDir.resolve("VPinMAME").toFile();
    when(emulator.getMameFolder()).thenReturn(mameFolder);
    Game game = mockGame(emulator);

    File expected = new File(new File(mameFolder, "altcolor"), "myrom");
    assertThat(folderLookupService.getSerumFolder(game, "myrom")).isEqualTo(expected);
    assertThat(folderLookupService.getVniFolder(game, "myrom")).isEqualTo(expected);
    assertThat(folderLookupService.getAltColorFolders(game, "myrom")).containsExactly(expected);
    verifyNoInteractions(vPinMameService);
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void getAltColorFolders_legacyLayout_fallsBackToVPinMameFolderWhenEmulatorMameDirectoryUnset() {
    // on Windows without a configured emulator mame directory, fall back to the auto-detected VPinMAME folder
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getMameDirectory()).thenReturn(null);
    File altColorRoot = tempDir.resolve("VPinMAME").toFile();
    when(vPinMameService.getMameFolder()).thenReturn(altColorRoot);
    Game game = mockGame(emulator);

    File expected = new File(new File(altColorRoot, "altcolor"), "myrom");
    assertThat(folderLookupService.getSerumFolder(game, "myrom")).isEqualTo(expected);
    assertThat(folderLookupService.getVniFolder(game, "myrom")).isEqualTo(expected);
    assertThat(folderLookupService.getAltColorFolders(game, "myrom")).containsExactly(expected);
  }

  // ---- getNvRamFolder ----

  @Test
  void getNvRamFolder_legacyLayout_usesVPinMameNvRamFolder() {
    GameEmulator emulator = legacyEmulator();
    File nvRamFolder = tempDir.resolve("nvram").toFile();
    when(vPinMameService.getNvRamFolder()).thenReturn(nvRamFolder);
    Game game = mockGame(emulator);

    File result = folderLookupService.getNvRamFolder(game);

    assertThat(result).isEqualTo(nvRamFolder);
  }

  @Test
  void getNvRamFolder_legacyLayout_fallsBackToMameFolderWhenNvRamFolderNull() {
    GameEmulator emulator = legacyEmulator();
    when(vPinMameService.getNvRamFolder()).thenReturn(null);
    when(emulator.getMameFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);

    File result = folderLookupService.getNvRamFolder(game);

    assertThat(result.getName()).isEqualTo("nvram");
  }

  // ---- getMusicFolder ----

  @Test
  void getMusicFolder_legacyLayout_returnsInstallationFolderMusic() {
    GameEmulator emulator = legacyEmulator();
    when(emulator.getInstallationFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);

    File result = folderLookupService.getMusicFolder(game);

    assertThat(result.getName()).isEqualTo("Music");
    assertThat(result.getParentFile()).isEqualTo(tempDir.toFile());
  }

  // ---- getGameMusicFolder ----

  @Test
  void getGameMusicFolder_noAssets_noRom_returnsMusicRoot() {
    GameEmulator emulator = legacyEmulator();
    when(emulator.getInstallationFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);
    when(game.getAssets()).thenReturn(null);
    when(game.getRom()).thenReturn(null);

    File result = folderLookupService.getGameMusicFolder(game);

    assertThat(result).isEqualTo(folderLookupService.getMusicFolder(game));
  }

  @Test
  void getGameMusicFolder_noAssets_withRom_returnsRomSubfolder() {
    GameEmulator emulator = legacyEmulator();
    when(emulator.getInstallationFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);
    when(game.getAssets()).thenReturn("");
    when(game.getRom()).thenReturn("myrom");

    File result = folderLookupService.getGameMusicFolder(game);

    assertThat(result.getName()).isEqualTo("myrom");
  }

  @Test
  void getGameMusicFolder_assetsAtRoot_returnsMusicRoot() {
    GameEmulator emulator = legacyEmulator();
    when(emulator.getInstallationFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);
    when(game.getAssets()).thenReturn("intro.mp3|theme.mp3");
    when(game.getRom()).thenReturn("myrom");

    File musicRoot = folderLookupService.getMusicFolder(game);
    File result = folderLookupService.getGameMusicFolder(game);

    assertThat(result).isEqualTo(musicRoot);
  }

  @Test
  void getGameMusicFolder_singleSubfolder_usesThatSubfolder() {
    GameEmulator emulator = legacyEmulator();
    when(emulator.getInstallationFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);
    when(game.getAssets()).thenReturn("MFDOOM/Attract*.mp3|MFDOOM/intro.mp3");
    when(game.getRom()).thenReturn("myrom");

    File result = folderLookupService.getGameMusicFolder(game);

    assertThat(result.getName()).isEqualTo("MFDOOM");
  }

  @Test
  void getGameMusicFolder_multipleFolders_prefersRomMatch() {
    GameEmulator emulator = legacyEmulator();
    when(emulator.getInstallationFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);
    when(game.getAssets()).thenReturn("myrom/track1.mp3|other/track2.mp3");
    when(game.getRom()).thenReturn("myrom");

    File result = folderLookupService.getGameMusicFolder(game);

    assertThat(result.getName()).isEqualTo("myrom");
  }

  @Test
  void getGameMusicFolder_multipleFolders_noRomMatch_picksDeepest() {
    GameEmulator emulator = legacyEmulator();
    when(emulator.getInstallationFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);
    when(game.getAssets()).thenReturn("a/b/c/track.mp3|a/track.mp3");
    when(game.getRom()).thenReturn("unrelated");

    File result = folderLookupService.getGameMusicFolder(game);

    assertThat(result.getAbsolutePath()).contains("a");
    // deepest path is a/b/c
    assertThat(result.getAbsolutePath()).contains("c");
  }

  // ---- getHighscoreTextFile ----

  @Test
  void getHighscoreTextFile_withHsFileName_returnsFile() {
    GameEmulator emulator = legacyEmulator();
    when(emulator.getInstallationFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);
    when(game.getHsFileName()).thenReturn("scores.txt");

    File result = folderLookupService.getHighscoreTextFile(game);

    assertThat(result).isNotNull();
    assertThat(result.getName()).isEqualTo("scores.txt");
  }

  @Test
  void getHighscoreTextFile_withNoHsFileName_returnsNull() {
    Game game = mock(Game.class);
    when(game.getHsFileName()).thenReturn(null);

    File result = folderLookupService.getHighscoreTextFile(game);

    assertThat(result).isNull();
  }

  // ---- getRomFile ----

  @Test
  void getRomFile_withRomAndExistingFolder_returnsRomZip() {
    GameEmulator emulator = legacyEmulator();
    File romFolder = tempDir.toFile();
    when(vPinMameService.getRomsFolder()).thenReturn(romFolder);
    Game game = mockGame(emulator);
    when(game.getRom()).thenReturn("myrom");

    File result = folderLookupService.getRomFile(game);

    assertThat(result).isNotNull();
    assertThat(result.getName()).isEqualTo("myrom.zip");
  }

  @Test
  void getRomFile_playedFromTheFileOfAnotherRom() throws Exception {
    GameEmulator emulator = legacyEmulator();
    when(vPinMameService.getRomsFolder()).thenReturn(tempDir.toFile());
    Game game = mockGame(emulator);
    when(game.getRom()).thenReturn("bm66_114s");
    assertThat(folderLookupService.getRomFile(game).getName()).isEqualTo("bm66_114s.zip");
    java.nio.file.Files.createFile(tempDir.resolve("bm66_114h.zip"));
    assertThat(folderLookupService.getRomFile(game).getName()).isEqualTo("bm66_114h.zip");
    java.nio.file.Files.createFile(tempDir.resolve("bm66_114s.zip"));
    assertThat(folderLookupService.getRomFile(game).getName()).isEqualTo("bm66_114s.zip");
  }

  @Test
  void getRomFile_withNoRom_returnsNull() {
    Game game = mock(Game.class);
    when(game.getRom()).thenReturn("");

    File result = folderLookupService.getRomFile(game);

    assertThat(result).isNull();
  }

  // ---- standalone layout: PinMAME files next to each table ----

  @Test
  void isPreferLegacyFileStructure_dependsOnPlatformAndVPinMameFolder() {
    GameEmulator standalone = mock(GameEmulator.class);
    assertThat(FolderLookupService.isPreferLegacyFileStructure(standalone, true)).isTrue();
    assertThat(FolderLookupService.isPreferLegacyFileStructure(standalone, false)).isFalse();
    assertThat(FolderLookupService.isPreferLegacyFileStructure(legacyEmulator(), false)).isTrue();
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void standaloneLayout_pinmameFoldersAreNextToTheTable() {
    File tableFolder = tempDir.resolve("Twister (1996)").toFile();
    File installFolder = tempDir.resolve("vpx").toFile();
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getInstallationFolder()).thenReturn(installFolder);
    Game game = mockGame(emulator);
    when(game.getGameFolder()).thenReturn(tableFolder);

    assertThat(folderLookupService.getRomFolder(game)).isEqualTo(new File(tableFolder, "pinmame/roms"));
    assertThat(folderLookupService.getNvRamFolder(game)).isEqualTo(new File(tableFolder, "pinmame/nvram"));
    assertThat(folderLookupService.getMusicFolder(game)).isEqualTo(new File(tableFolder, "music"));
    assertThat(folderLookupService.getUserFolder(game)).isEqualTo(new File(tableFolder, "user"));
    // the core scripts ship with VPX
    assertThat(folderLookupService.getScriptsFolder(game)).isEqualTo(new File(installFolder, "scripts"));
    verifyNoInteractions(vPinMameService);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void standaloneLayout_colorizationIsSplitIntoSerumAndVniFolders() {
    File tableFolder = tempDir.resolve("Twister (1996)").toFile();
    Game game = mockGame(mock(GameEmulator.class));
    when(game.getGameFolder()).thenReturn(tableFolder);

    // VPX 10.8.1 reads serum/<rom> and vni/<rom> next to the table
    assertThat(folderLookupService.getSerumFolder(game, "twst_405")).isEqualTo(new File(tableFolder, "serum/twst_405"));
    assertThat(folderLookupService.getVniFolder(game, "twst_405")).isEqualTo(new File(tableFolder, "vni/twst_405"));
    assertThat(folderLookupService.getAltColorFolders(game, "twst_405"))
        .containsExactly(new File(tableFolder, "serum/twst_405"), new File(tableFolder, "vni/twst_405"));
    verifyNoInteractions(vPinMameService);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void standaloneLayout_nvRamFileIsFoundWithoutVPinMameFolder() throws Exception {
    File nvramFolder = tempDir.resolve("Twister (1996)/pinmame/nvram").toFile();
    nvramFolder.mkdirs();
    File nvram = new File(nvramFolder, "twst_405.nv");
    nvram.createNewFile();
    Game game = mockGame(mock(GameEmulator.class));
    when(game.getGameFolder()).thenReturn(nvramFolder.getParentFile().getParentFile());
    when(game.getRom()).thenReturn("twst_405");

    assertThat(folderLookupService.getNvRamFile(game)).isEqualTo(nvram);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void standaloneLayout_romFilesAreFoundRegardlessOfCase() throws Exception {
    // the table script says cGameName = "SS_15", PinMAME writes lowercase file names
    File tableFolder = tempDir.resolve("Scared Stiff").toFile();
    File nvram = new File(tableFolder, "pinmame/nvram/ss_15.nv");
    File rom = new File(tableFolder, "pinmame/roms/ss_15.zip");
    nvram.getParentFile().mkdirs();
    rom.getParentFile().mkdirs();
    nvram.createNewFile();
    rom.createNewFile();
    Game game = mockGame(mock(GameEmulator.class));
    when(game.getGameFolder()).thenReturn(tableFolder);
    when(game.getRom()).thenReturn("SS_15");

    assertThat(folderLookupService.getNvRamFile(game)).isEqualTo(nvram);
    assertThat(folderLookupService.getRomFile(game)).isEqualTo(rom);
  }

  @Test
  void findIgnoreCase_prefersExactNameAndFallsBackToGivenName() throws Exception {
    File exact = tempDir.resolve("ss_15.nv").toFile();
    exact.createNewFile();

    assertThat(FolderLookupService.findIgnoreCase(tempDir.toFile(), "ss_15.nv")).isEqualTo(exact);
    assertThat(FolderLookupService.findIgnoreCase(tempDir.toFile(), "missing.nv")).isEqualTo(tempDir.resolve("missing.nv").toFile());
    assertThat(FolderLookupService.findIgnoreCase(tempDir.resolve("nofolder").toFile(), "x.nv")).doesNotExist();
  }

  // ---- VPX 10.8.1 layout of a single table, e.g. after "Move Table" ----

  @Test
  void perTableFolder_legacyEmulator_colorizationIsAlsoLookedUpInSharedAltColorFolder() {
    // VPX only reads serum/<rom> and vni/<rom> next to the table when it colorizes through its plugins,
    // VPinMAME/DmdDevice keep using the shared altcolor folder
    File gamesFolder = tempDir.resolve("Tables").toFile();
    File tableFolder = new File(gamesFolder, "Twister (1996)");
    File mameFolder = tempDir.resolve("VPinMAME").toFile();
    GameEmulator emulator = legacyEmulator();
    lenient().when(emulator.getGamesFolder()).thenReturn(gamesFolder);
    when(emulator.getMameFolder()).thenReturn(mameFolder);
    Game game = mockGame(emulator);
    when(game.getGameFolder()).thenReturn(tableFolder);
    folderLookupService.createPerTableFileStructure(tableFolder);

    assertThat(folderLookupService.getAltColorFolders(game, "twst_405")).containsExactly(
        new File(tableFolder, "serum/twst_405"),
        new File(tableFolder, "vni/twst_405"),
        new File(mameFolder, "altcolor/twst_405"));
    // new files are still written next to the table
    assertThat(folderLookupService.getSerumFolder(game, "twst_405")).isEqualTo(new File(tableFolder, "serum/twst_405"));
    assertThat(folderLookupService.getVniFolder(game, "twst_405")).isEqualTo(new File(tableFolder, "vni/twst_405"));
  }

  @Test
  void perTableFolder_legacyEmulator_filesAreNextToTheTable() {
    File gamesFolder = tempDir.resolve("Tables").toFile();
    File tableFolder = new File(gamesFolder, "Twister (1996)");
    GameEmulator emulator = legacyEmulator();
    lenient().when(emulator.getGamesFolder()).thenReturn(gamesFolder);
    Game game = mockGame(emulator);
    when(game.getGameFolder()).thenReturn(tableFolder);

    assertThat(folderLookupService.isPerTableFileStructure(game)).isFalse();

    folderLookupService.createPerTableFileStructure(tableFolder);

    assertThat(new File(tableFolder, "pinmame/roms")).isDirectory();
    assertThat(new File(tableFolder, "pinmame/nvram")).isDirectory();
    assertThat(folderLookupService.isPerTableFileStructure(game)).isTrue();
    assertThat(folderLookupService.getRomFolder(game)).isEqualTo(new File(tableFolder, "pinmame/roms"));
    assertThat(folderLookupService.getNvRamFolder(game)).isEqualTo(new File(tableFolder, "pinmame/nvram"));
    assertThat(folderLookupService.getCfgFolder(game)).isEqualTo(new File(tableFolder, "pinmame/cfg"));
    assertThat(folderLookupService.getAltSoundFolder(game, "twst_405")).isEqualTo(new File(tableFolder, "altsound/twst_405"));
    assertThat(folderLookupService.getSerumFolder(game, "twst_405")).isEqualTo(new File(tableFolder, "serum/twst_405"));
    assertThat(folderLookupService.getVniFolder(game, "twst_405")).isEqualTo(new File(tableFolder, "vni/twst_405"));
    assertThat(folderLookupService.getMusicFolder(game)).isEqualTo(new File(tableFolder, "music"));
    assertThat(folderLookupService.getUserFolder(game)).isEqualTo(new File(tableFolder, "user"));
    verifyNoInteractions(vPinMameService);
  }

  @Test
  void perTableFolder_nvRamFallsBackToSharedVPinMameFolder() throws Exception {
    // VPinMAME may still write the nvram of a table in the per table layout into its shared folder
    File gamesFolder = tempDir.resolve("Tables").toFile();
    File tableFolder = new File(gamesFolder, "Twister (1996)");
    new File(tableFolder, "pinmame/nvram").mkdirs();
    File sharedNvRamFolder = tempDir.resolve("VPinMAME/nvram").toFile();
    sharedNvRamFolder.mkdirs();
    File sharedNvRam = new File(sharedNvRamFolder, "twst_405.nv");
    sharedNvRam.createNewFile();

    GameEmulator emulator = legacyEmulator();
    lenient().when(emulator.getGamesFolder()).thenReturn(gamesFolder);
    when(vPinMameService.getNvRamFolder()).thenReturn(sharedNvRamFolder);
    Game game = mockGame(emulator);
    when(game.getGameFolder()).thenReturn(tableFolder);
    when(game.getRom()).thenReturn("twst_405");

    assertThat(folderLookupService.getNvRamFile(game)).isEqualTo(sharedNvRam);

    // the table specific nvram wins once it is the more recent one
    File tableNvRam = new File(tableFolder, "pinmame/nvram/twst_405.nv");
    tableNvRam.createNewFile();
    sharedNvRam.setLastModified(System.currentTimeMillis() - 60_000);
    assertThat(folderLookupService.getNvRamFile(game)).isEqualTo(tableNvRam);
  }

  @Test
  void getNvRamFiles_returnsTableAndSharedFile() throws Exception {
    File gamesFolder = tempDir.resolve("Tables").toFile();
    File tableFolder = new File(gamesFolder, "Twister (1996)");
    File tableNvRam = new File(tableFolder, "pinmame/nvram/twst_405.nv");
    tableNvRam.getParentFile().mkdirs();
    tableNvRam.createNewFile();
    File sharedNvRam = tempDir.resolve("VPinMAME/nvram/twst_405.nv").toFile();
    sharedNvRam.getParentFile().mkdirs();
    sharedNvRam.createNewFile();
    sharedNvRam.setLastModified(System.currentTimeMillis() - 60_000);

    GameEmulator emulator = legacyEmulator();
    lenient().when(emulator.getGamesFolder()).thenReturn(gamesFolder);
    when(vPinMameService.getNvRamFolder()).thenReturn(sharedNvRam.getParentFile());
    Game game = mockGame(emulator);
    when(game.getGameFolder()).thenReturn(tableFolder);
    when(game.getRom()).thenReturn("twst_405");

    assertThat(folderLookupService.getNvRamFiles(game)).containsExactly(tableNvRam, sharedNvRam);
  }

  @Test
  void nvOffsetMarkerOfScannedRom_returnsTheNvRamFile() throws Exception {
    File nvRamFolder = tempDir.resolve("nvram").toFile();
    nvRamFolder.mkdirs();
    File nvRam = new File(nvRamFolder, "real.nv");
    nvRam.createNewFile();
    new File(nvRamFolder, "real v2.txt").createNewFile();
    GameEmulator emulator = legacyEmulator();
    when(vPinMameService.getNvRamFolder()).thenReturn(nvRamFolder);
    Game game = mockGame(emulator);
    when(game.getRom()).thenReturn("alias");
    when(game.getScannedRom()).thenReturn("real");
    when(game.getNvOffset()).thenReturn(2);

    assertThat(folderLookupService.getNvRamFile(game)).isEqualTo(nvRam);
  }

  @Test
  void nvRamIsResolvedFromRegistryFolderWithoutMameDirectoryOrPinMameFolder() throws Exception {
    // VPinMAME not installed inside the VPX folder (e.g. a separate VPX 10.8.1 installation): the emulator has no
    // mame directory, the table folder has no pinmame folder, but the registry knows the shared nvram folder
    File gamesFolder = tempDir.resolve("Tables").toFile();
    File tableFolder = new File(gamesFolder, "Twister (1996)");
    tableFolder.mkdirs();
    File sharedNvRamFolder = tempDir.resolve("VPinMAME/nvram").toFile();
    sharedNvRamFolder.mkdirs();
    File sharedNvRam = new File(sharedNvRamFolder, "twst_405.nv");
    sharedNvRam.createNewFile();

    GameEmulator emulator = mock(GameEmulator.class);
    lenient().when(emulator.getGamesFolder()).thenReturn(gamesFolder);
    when(vPinMameService.getNvRamFolder()).thenReturn(sharedNvRamFolder);
    Game game = mockGame(emulator);
    lenient().when(game.getGameFolder()).thenReturn(tableFolder);
    when(game.getRom()).thenReturn("twst_405");

    assertThat(folderLookupService.getNvRamFile(game)).isEqualTo(sharedNvRam);
  }

  @Test
  void perTableFolder_romFileFallsBackToSharedVPinMameFolder() throws Exception {
    File gamesFolder = tempDir.resolve("Tables").toFile();
    File tableFolder = new File(gamesFolder, "Twister (1996)");
    new File(tableFolder, "pinmame/roms").mkdirs();
    File sharedRomFolder = tempDir.resolve("VPinMAME/roms").toFile();
    sharedRomFolder.mkdirs();
    File sharedRom = new File(sharedRomFolder, "twst_405.zip");
    sharedRom.createNewFile();

    GameEmulator emulator = legacyEmulator();
    lenient().when(emulator.getGamesFolder()).thenReturn(gamesFolder);
    when(vPinMameService.getRomsFolder()).thenReturn(sharedRomFolder);
    Game game = mockGame(emulator);
    when(game.getGameFolder()).thenReturn(tableFolder);
    when(game.getRom()).thenReturn("twst_405");

    assertThat(folderLookupService.getRomFile(game)).isEqualTo(sharedRom);

    // the ROM next to the table wins
    File tableRom = new File(tableFolder, "pinmame/roms/twst_405.zip");
    tableRom.createNewFile();
    assertThat(folderLookupService.getRomFile(game)).isEqualTo(tableRom);
    // a ROM name that differs from the saved one
    assertThat(folderLookupService.getRomFile(game, org.apache.commons.io.FilenameUtils.getBaseName(tableRom.getName()))).isEqualTo(tableRom);
    assertThat(folderLookupService.getRomFile(game, "unknown")).satisfiesAnyOf(f -> assertThat(f).isNull(), f -> assertThat(f).doesNotExist());
  }

  @Test
  void perTableFolder_highscoreTextFileFallsBackToSharedUserFolder() throws Exception {
    File gamesFolder = tempDir.resolve("Tables").toFile();
    File tableFolder = new File(gamesFolder, "Pirate (1975)");
    new File(tableFolder, FolderLookupService.PINMAME_FOLDER).mkdirs();
    File installFolder = tempDir.resolve("VPX").toFile();
    File sharedHsFile = new File(installFolder, "User/Pirate.txt");
    sharedHsFile.getParentFile().mkdirs();
    sharedHsFile.createNewFile();

    GameEmulator emulator = legacyEmulator();
    lenient().when(emulator.getGamesFolder()).thenReturn(gamesFolder);
    when(emulator.getInstallationFolder()).thenReturn(installFolder);
    Game game = mockGame(emulator);
    when(game.getGameFolder()).thenReturn(tableFolder);
    when(game.getHsFileName()).thenReturn("Pirate.txt");

    assertThat(folderLookupService.getHighscoreTextFile(game)).isEqualTo(sharedHsFile);

    File tableHsFile = new File(tableFolder, "user/Pirate.txt");
    tableHsFile.getParentFile().mkdirs();
    tableHsFile.createNewFile();
    assertThat(folderLookupService.getHighscoreTextFile(game)).isEqualTo(tableHsFile);
  }

  @Test
  void isPerTableFolder_neverForTheGamesFolderItself() {
    File gamesFolder = tempDir.resolve("Tables").toFile();
    new File(gamesFolder, FolderLookupService.PINMAME_FOLDER).mkdirs();

    // a pinmame folder in the games folder would be shared by all tables, that is not the per table layout
    assertThat(FolderLookupService.isPerTableFolder(gamesFolder, gamesFolder)).isFalse();
    assertThat(FolderLookupService.isPerTableFolder(new File(gamesFolder, "Other"), gamesFolder)).isFalse();
    assertThat(FolderLookupService.isPerTableFolder(null, gamesFolder)).isFalse();
  }

  // ---- useSharedPinMameFolder ----

  @Test
  void useSharedPinMameFolder_newTable_deletesTheEmptyFolders() throws Exception {
    createSharedRom("twst_405.zip");
    Game game = perTableGame("twst_405");
    folderLookupService.createPerTableFileStructure(game.getGameFolder());

    assertThat(folderLookupService.useSharedPinMameFolder(game)).isTrue();
    assertThat(new File(game.getGameFolder(), "pinmame")).doesNotExist();
    assertThat(folderLookupService.isPerTableFileStructure(game)).isFalse();
  }

  @Test
  void useSharedPinMameFolder_otherPinMameFiles_areKept() throws Exception {
    File sharedRom = createSharedRom("twst_405.zip");
    Game game = perTableGame("twst_405");
    folderLookupService.createPerTableFileStructure(game.getGameFolder());
    File cfg = new File(game.getGameFolder(), "pinmame/cfg/twst_405.cfg");
    cfg.getParentFile().mkdirs();
    cfg.createNewFile();

    assertThat(folderLookupService.useSharedPinMameFolder(game)).isTrue();
    assertThat(cfg).exists();
    assertThat(new File(game.getGameFolder(), "pinmame/roms")).doesNotExist();
    assertThat(folderLookupService.getRomFile(game)).isEqualTo(sharedRom);
  }

  @Test
  void useSharedPinMameFolder_ownRomOrNoSharedFolder_isRefused() throws Exception {
    Game game = perTableGame("twst_405");
    File romFolder = new File(game.getGameFolder(), "pinmame/roms");
    romFolder.mkdirs();
    assertThat(folderLookupService.useSharedPinMameFolder(game)).isFalse();
    assertThat(romFolder).exists();

    createSharedRom("twst_405.zip");
    File rom = new File(romFolder, "twst_405.zip");
    rom.createNewFile();
    assertThat(folderLookupService.useSharedPinMameFolder(game)).isFalse();
    assertThat(rom).exists();
  }

  // ---- copySharedRomToTableFolder ----

  @Test
  void copySharedRomToTableFolder_perTableTableWithoutRom_copiesTheSharedRom() throws Exception {
    File sharedRom = createSharedRom("twst_405.zip");
    Game game = perTableGame("twst_405");

    File copied = folderLookupService.copySharedRomToTableFolder(game);

    File expected = tempDir.resolve("Tables/Twister/pinmame/roms/twst_405.zip").toFile();
    assertThat(copied).isEqualTo(expected);
    assertThat(expected).exists();
    assertThat(sharedRom).exists();
  }

  @Test
  void copySharedRomToTableFolder_romAlreadyNextToTheTable_copiesNothing() throws Exception {
    createSharedRom("twst_405.zip");
    Game game = perTableGame("twst_405");
    File existing = tempDir.resolve("Tables/Twister/pinmame/roms/TWST_405.zip").toFile();
    existing.getParentFile().mkdirs();
    existing.createNewFile();

    assertThat(folderLookupService.copySharedRomToTableFolder(game)).isNull();
    assertThat(existing.getParentFile().listFiles()).containsExactly(existing);
  }

  @Test
  void copySharedRomToTableFolder_noMatchingSharedRom_copiesNothing() throws Exception {
    createSharedRom("other.zip");
    Game game = perTableGame("twst_405");

    assertThat(folderLookupService.copySharedRomToTableFolder(game)).isNull();
    assertThat(tempDir.resolve("Tables/Twister/pinmame/roms/twst_405.zip").toFile()).doesNotExist();
  }

  @Test
  void copySharedRomToTableFolder_tableWithoutRom_copiesNothing() throws Exception {
    createSharedRom("twst_405.zip");
    Game game = perTableGame(null);

    assertThat(folderLookupService.copySharedRomToTableFolder(game)).isNull();
  }

  @Test
  void copySharedRomToTableFolder_legacyTable_copiesNothing() throws Exception {
    createSharedRom("twst_405.zip");
    GameEmulator emulator = legacyEmulator();
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getGamesFolder()).thenReturn(tempDir.resolve("Tables").toFile());
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    tableFolder.mkdirs();
    Game game = mock(Game.class);
    lenient().when(game.getEmulator()).thenReturn(emulator);
    lenient().when(game.getGameFolder()).thenReturn(tableFolder);
    lenient().when(game.getRom()).thenReturn("twst_405");

    assertThat(folderLookupService.copySharedRomToTableFolder(game)).isNull();
    assertThat(new File(tableFolder, FolderLookupService.PINMAME_FOLDER)).doesNotExist();
  }

  // ---- copySharedAltSoundToTableFolder / copySharedAltColorToTableFolder ----

  @Test
  void copySharedAltSoundToTableFolder_perTableTableWithoutAltSound_copiesTheSharedAltSound() throws Exception {
    File shared = createSharedFile("altsound/twst_405/altsound.csv");
    createSharedFile("altsound/twst_405/sub/a.ogg");
    Game game = perTableGame("twst_405");

    File copied = folderLookupService.copySharedAltSoundToTableFolder(game);

    File expected = tempDir.resolve("Tables/Twister/altsound/twst_405").toFile();
    assertThat(copied).isEqualTo(expected);
    assertThat(new File(expected, "altsound.csv")).exists();
    assertThat(new File(expected, "sub/a.ogg")).exists();
    assertThat(shared).exists();
  }

  @Test
  void copySharedAltSoundToTableFolder_altSoundAlreadyNextToTheTable_copiesNothing() throws Exception {
    createSharedFile("altsound/twst_405/altsound.csv");
    Game game = perTableGame("twst_405");
    File existing = tempDir.resolve("Tables/Twister/altsound/twst_405/g-sound.csv").toFile();
    existing.getParentFile().mkdirs();
    existing.createNewFile();

    assertThat(folderLookupService.copySharedAltSoundToTableFolder(game)).isNull();
    assertThat(existing.getParentFile().listFiles()).containsExactly(existing);
  }

  @Test
  void copySharedAltSoundToTableFolder_noSharedAltSound_copiesNothing() throws Exception {
    createSharedFile("altsound/other/altsound.csv");
    Game game = perTableGame("twst_405");

    assertThat(folderLookupService.copySharedAltSoundToTableFolder(game)).isNull();
    assertThat(tempDir.resolve("Tables/Twister/altsound").toFile()).doesNotExist();
  }

  @Test
  void copySharedAltColorToTableFolder_perTableTableWithoutAltColor_splitsSerumAndVni() throws Exception {
    createSharedFile("altcolor/twst_405/twst_405.cRZ");
    createSharedFile("altcolor/twst_405/pin2dmd.pal");
    createSharedFile("altcolor/twst_405/pin2dmd.vni");
    Game game = perTableGame("twst_405");

    List<File> copied = folderLookupService.copySharedAltColorToTableFolder(game);

    File serum = tempDir.resolve("Tables/Twister/serum/twst_405").toFile();
    File vni = tempDir.resolve("Tables/Twister/vni/twst_405").toFile();
    assertThat(copied).containsExactlyInAnyOrder(serum, vni);
    assertThat(serum.list()).containsExactly("twst_405.cRZ");
    assertThat(vni.list()).containsExactlyInAnyOrder("pin2dmd.pal", "pin2dmd.vni");
  }

  @Test
  void copySharedAltColorToTableFolder_altColorAlreadyNextToTheTable_copiesNothing() throws Exception {
    createSharedFile("altcolor/twst_405/pin2dmd.pal");
    Game game = perTableGame("twst_405");
    File existing = tempDir.resolve("Tables/Twister/serum/twst_405/twst_405.cRZ").toFile();
    existing.getParentFile().mkdirs();
    existing.createNewFile();

    assertThat(folderLookupService.copySharedAltColorToTableFolder(game)).isEmpty();
    assertThat(tempDir.resolve("Tables/Twister/vni").toFile()).doesNotExist();
  }

  @Test
  void copySharedAltColorToTableFolder_tableWithoutRom_copiesNothing() throws Exception {
    createSharedFile("altcolor/twst_405/pin2dmd.pal");
    Game game = perTableGame(null);

    assertThat(folderLookupService.copySharedAltColorToTableFolder(game)).isEmpty();
  }

  private File createSharedFile(String path) throws Exception {
    File mameFolder = tempDir.resolve("VPinMAME").toFile();
    lenient().when(vPinMameService.getMameFolder()).thenReturn(mameFolder);
    File file = new File(mameFolder, path);
    file.getParentFile().mkdirs();
    file.createNewFile();
    return file;
  }

  private File createSharedRom(String name) throws Exception {
    File sharedRomFolder = tempDir.resolve("VPinMAME/roms").toFile();
    sharedRomFolder.mkdirs();
    lenient().when(vPinMameService.getRomsFolder()).thenReturn(sharedRomFolder);
    File rom = new File(sharedRomFolder, name);
    rom.createNewFile();
    return rom;
  }

  /**
   * A table in its own folder with a pinmame folder, the VPX 10.8.1 layout on Windows
   */
  private Game perTableGame(String rom) {
    GameEmulator emulator = legacyEmulator();
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getGamesFolder()).thenReturn(tempDir.resolve("Tables").toFile());
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    new File(tableFolder, FolderLookupService.PINMAME_FOLDER).mkdirs();
    Game game = mock(Game.class);
    lenient().when(game.getEmulator()).thenReturn(emulator);
    lenient().when(game.getGameFolder()).thenReturn(tableFolder);
    lenient().when(game.getRom()).thenReturn(rom);
    return game;
  }

  /**
   * An emulator with a VPinMAME folder, which keeps the shared legacy layout on every platform.
   */
  // ---- plugin folders of VPinballX.ini ([Plugin.*] settings, VPX 10.9) ----

  private VpxPluginFolders pluginFolders(File pinMame, File altSound, File serum, File vni) {
    return new VpxPluginFolders(pinMame, altSound, serum, vni, null, null, List.of());
  }

  @Test
  void legacyLayout_pinMamePathOfIni_replacesVPinMameFolders() {
    GameEmulator emulator = legacyEmulator();
    File pinMame = tempDir.resolve("vPinball/VPinMAME").toFile();
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(pluginFolders(pinMame, null, null, null));
    Game game = mockGame(emulator);

    assertThat(folderLookupService.getRomFolder(game)).isEqualTo(new File(pinMame, "roms"));
    assertThat(folderLookupService.getNvRamFolder(game)).isEqualTo(new File(pinMame, "nvram"));
    assertThat(folderLookupService.getCfgFolder(game)).isEqualTo(new File(pinMame, "cfg"));
    verifyNoInteractions(vPinMameService);
  }

  @Test
  void legacyLayout_altSoundAndColorFoldersOfIni() {
    GameEmulator emulator = legacyEmulator();
    File altSound = tempDir.resolve("vPinball/altsound").toFile();
    File serum = tempDir.resolve("vPinball/serum").toFile();
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(pluginFolders(null, altSound, serum, null));
    Game game = mockGame(emulator);

    assertThat(folderLookupService.getAltSoundFolder(game, "myrom")).isEqualTo(new File(altSound, "myrom"));
    assertThat(folderLookupService.getSerumFolder(game, "myrom")).isEqualTo(new File(serum, "myrom"));
    // no VniPath: the VNI files stay in the shared altcolor folder, listed once
    File sharedAltColor = new File(tempDir.resolve("VPinMAME/altcolor").toFile(), "myrom");
    assertThat(folderLookupService.getVniFolder(game, "myrom")).isEqualTo(sharedAltColor);
    assertThat(folderLookupService.getAltColorFolders(game, "myrom")).containsExactly(new File(serum, "myrom"), sharedAltColor);
  }

  @Test
  void perTableLayout_ignoresFoldersOfIni() {
    GameEmulator emulator = legacyEmulator();
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    new File(tableFolder, "pinmame").mkdirs();
    lenient().when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(pluginFolders(tempDir.resolve("VPM").toFile(), null, null, null));
    lenient().when(emulator.getGamesFolder()).thenReturn(tempDir.resolve("Tables").toFile());
    Game game = mockGame(emulator);
    when(game.getGameFolder()).thenReturn(tableFolder);

    assertThat(folderLookupService.getRomFolder(game)).isEqualTo(new File(tableFolder, "pinmame/roms/"));
  }

  // ---- user folder of VPX 10.9 (FileLocator::GetTablePath, AppPrefData layout) ----

  @Test
  void vpx109_userFolderIsNextToTheTableWithoutPinmameFolder() throws Exception {
    File installFolder = tempDir.resolve("vpx").toFile();
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    GameEmulator emulator = vpxEmulator("10.9.0.7267", installFolder);
    Game game = tableGame(emulator, tableFolder);

    assertThat(folderLookupService.getUserFolder(game)).isEqualTo(new File(tableFolder, "user"));
    // read by VPX as long as the table has no user folder of its own
    assertThat(folderLookupService.getLegacyUserFolder(game)).isEqualTo(new File(installFolder, "User"));

    // an EM highscore file of 10.8 that has not been migrated yet
    when(game.getHsFileName()).thenReturn("Twister.txt");
    File legacyFile = new File(installFolder, "User/Twister.txt");
    legacyFile.getParentFile().mkdirs();
    java.nio.file.Files.writeString(legacyFile.toPath(), "1000");
    assertThat(folderLookupService.getHighscoreTextFile(game)).isEqualTo(legacyFile);

    // once VPX created the user folder of the table, it no longer reads the one of the installation
    new File(tableFolder, "user").mkdirs();
    assertThat(folderLookupService.getLegacyUserFolder(game)).isNull();
  }

  @Test
  void vpx109_appOnlyLayoutKeepsTheUserFolderOfTheInstallation() {
    File installFolder = tempDir.resolve("vpx").toFile();
    GameEmulator emulator = vpxEmulator("10.9.0.7267", installFolder);
    when(vpxSettingsService.isAppOnlyFileLayout(emulator)).thenReturn(true);
    Game game = tableGame(emulator, tempDir.resolve("Tables/Twister").toFile());

    assertThat(folderLookupService.getUserFolder(game)).isEqualTo(new File(installFolder, "User"));
    assertThat(folderLookupService.getLegacyUserFolder(game)).isNull();
  }

  @Test
  void vpx1081_sharedLayoutUsesTheUserFolderOfTheInstallation() {
    File installFolder = tempDir.resolve("vpx").toFile();
    GameEmulator emulator = vpxEmulator("10.8.1.3788", installFolder);
    Game game = tableGame(emulator, tempDir.resolve("Tables/Twister").toFile());

    assertThat(folderLookupService.getUserFolder(game)).isEqualTo(new File(installFolder, "User"));
    assertThat(folderLookupService.getLegacyUserFolder(game)).isNull();
  }

  @Test
  void vpx109_scriptsAreAlsoSearchedInThePreferenceFolder() throws Exception {
    File installFolder = tempDir.resolve("vpx").toFile();
    GameEmulator emulator = vpxEmulator("10.9.0.7267", installFolder);
    when(emulator.isPerTableFileStructureSupported()).thenReturn(true);
    File prefFolder = tempDir.resolve("AppData/VPinballX/10.9").toFile();
    when(vpxSettingsService.getPrefFolder(emulator)).thenReturn(prefFolder);
    Game game = tableGame(emulator, tempDir.resolve("Tables/Twister").toFile());
    assertThat(folderLookupService.findScriptFile(game, "core.vbs")).isNull();

    File script = new File(prefFolder, "scripts/core.vbs");
    script.getParentFile().mkdirs();
    java.nio.file.Files.writeString(script.toPath(), "x");
    assertThat(folderLookupService.findScriptFile(game, "core.vbs")).isEqualTo(script);
  }

  private static File createFile(File file) throws Exception {
    file.getParentFile().mkdirs();
    java.nio.file.Files.writeString(file.toPath(), "x");
    return file;
  }

  @Test
  void vpx109_musicIsFoundNextToTheTableAndInTheInstallation() throws Exception {
    File installFolder = tempDir.resolve("vpx").toFile();
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    Game game = tableGame(vpxEmulator("10.9.0.7267", installFolder), tableFolder);
    when(game.getAssets()).thenReturn("Twister/theme*.mp3|*.mp3");
    createFile(new File(installFolder, "Music/other.mp3"));
    createFile(new File(tableFolder, "music/other.mp3"));
    assertThat(folderLookupService.getUsedMusicFolder(game)).isEqualTo(new File(tableFolder, "music"));

    createFile(new File(installFolder, "Music/Twister/theme1.mp3"));
    assertThat(folderLookupService.getUsedMusicFolder(game)).isEqualTo(new File(installFolder, "Music"));
    assertThat(folderLookupService.getGameMusicFolder(game)).isEqualTo(new File(installFolder, "Music/Twister"));

    createFile(new File(tableFolder, "music/Twister/theme1.mp3"));
    assertThat(folderLookupService.getUsedMusicFolder(game)).isEqualTo(new File(tableFolder, "music"));
  }

  @Test
  void vpx1081_musicNextToTheTableIsIgnoredInTheSharedLayout() throws Exception {
    File installFolder = tempDir.resolve("vpx").toFile();
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    Game game = tableGame(vpxEmulator("10.8.1.3788", installFolder), tableFolder);
    lenient().when(game.getAssets()).thenReturn("theme.mp3");
    createFile(new File(tableFolder, "music/theme.mp3"));
    assertThat(folderLookupService.getUsedMusicFolder(game)).isEqualTo(new File(installFolder, "Music"));
  }

  @Test
  void vpx109_pinMamePluginIgnoresTheNvOffset() throws Exception {
    File mameFolder = tempDir.resolve("VPinMAME").toFile();
    GameEmulator emulator = vpxEmulator("10.9.0.7267", tempDir.resolve("vpx").toFile());
    when(vpxSettingsService.isPluginEnabled(emulator, "PinMAME")).thenReturn(true);
    Game game = tableGame(emulator, tempDir.resolve("Tables/Twister").toFile());
    when(game.getRom()).thenReturn("twst_405");
    when(game.getNvOffset()).thenReturn(2);
    File offsetNvRam = createFile(new File(mameFolder, "nvram/twst_405 v2.nv"));
    File nvRam = createFile(new File(mameFolder, "nvram/twst_405.nv"));
    assertThat(folderLookupService.getNvRamFile(game)).isEqualTo(nvRam);

    // VPinMAME is used
    when(vpxSettingsService.isPluginEnabled(emulator, "PinMAME")).thenReturn(false);
    assertThat(folderLookupService.getNvRamFile(game)).isEqualTo(offsetNvRam);
  }

  private GameEmulator vpxEmulator(String version, File installFolder) {
    GameEmulator emulator = legacyEmulator();
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getEmulatorVersion()).thenReturn(version);
    lenient().when(emulator.getInstallationFolder()).thenReturn(installFolder);
    lenient().when(emulator.getGamesFolder()).thenReturn(tempDir.resolve("Tables").toFile());
    return emulator;
  }

  private Game tableGame(GameEmulator emulator, File tableFolder) {
    Game game = mockGame(emulator);
    lenient().when(game.getGameFile()).thenReturn(new File(tableFolder, "Twister.vpx"));
    lenient().when(game.getGameFolder()).thenReturn(tableFolder);
    return game;
  }

  private GameEmulator legacyEmulator() {
    GameEmulator emulator = mock(GameEmulator.class);
    // not consulted on Windows, where the legacy layout is always used
    lenient().when(emulator.getMameDirectory()).thenReturn(tempDir.resolve("VPinMAME").toString());
    lenient().when(emulator.getMameFolder()).thenReturn(tempDir.resolve("VPinMAME").toFile());
    return emulator;
  }

  private Game mockGame(GameEmulator emulator) {
    Game game = mock(Game.class);
    when(game.getEmulator()).thenReturn(emulator);
    return game;
  }

  // ---- ALT sound next to a table without a pinmame folder (VPX 10.9) ----

  @Test
  void getAltSoundFolder_vpx109_findsPackNextToTableWithoutPinMameFolder() {
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    File pack = new File(tableFolder, "altsound/twst_405");
    pack.mkdirs();
    GameEmulator emulator = legacyEmulator();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    lenient().when(emulator.getGamesFolder()).thenReturn(tempDir.resolve("Tables").toFile());
    lenient().when(vpxSettingsService.isPluginEnabled(eq(emulator), anyString())).thenReturn(true);
    // not part of VPX
    lenient().when(vpxSettingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(false);
    lenient().when(vpxSettingsService.isPluginEnabled(emulator, "B2SLegacy")).thenReturn(false);
    Game game = tableGame(emulator, tableFolder);

    assertThat(folderLookupService.getAltSoundFolder(game, "twst_405")).isEqualTo(pack);
    assertThat(folderLookupService.getAltSoundRootFolder(game, "twst_405")).isEqualTo(pack.getParentFile());
    // no pack next to the table: the shared folder
    assertThat(folderLookupService.getAltSoundFolder(game, "other")).isEqualTo(tempDir.resolve("VPinMAME/altsound/other").toFile());

    // the legacy VPinMAME does not read it
    when(emulator.getEmulatorVersion()).thenReturn("10.8.0");
    assertThat(folderLookupService.getAltSoundFolder(game, "twst_405")).isEqualTo(tempDir.resolve("VPinMAME/altsound/twst_405").toFile());
  }

  @Test
  void getAltSoundInstallFolder_vpx109_isNextToTheTable() throws Exception {
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    File sharedRoot = tempDir.resolve("VPinMAME/altsound").toFile();
    File shared = new File(sharedRoot, "twst_405");
    shared.mkdirs();
    File next = new File(tableFolder, "altsound/twst_405");
    GameEmulator emulator = legacyEmulator();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    lenient().when(emulator.getGamesFolder()).thenReturn(tempDir.resolve("Tables").toFile());
    lenient().when(vpxSettingsService.isPluginEnabled(eq(emulator), anyString())).thenReturn(true);
    // not part of VPX
    lenient().when(vpxSettingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(false);
    lenient().when(vpxSettingsService.isPluginEnabled(emulator, "B2SLegacy")).thenReturn(false);
    Game game = tableGame(emulator, tableFolder);

    // an existing shared pack is still shown, but a new one is installed where VPX finds it
    assertThat(folderLookupService.getAltSoundFolder(game, "twst_405")).isEqualTo(shared);
    assertThat(folderLookupService.getAltSoundInstallFolder(game, "twst_405")).isEqualTo(next);

    // tables that use the legacy VPinMAME: by the table ini or by the legacy B2S server
    when(vpxSettingsService.getTableIniValue(game, "Plugin.PinMAME", "Enable")).thenReturn("0");
    assertThat(folderLookupService.getAltSoundInstallFolder(game, "twst_405")).isEqualTo(shared);
    when(vpxSettingsService.getTableIniValue(game, "Plugin.PinMAME", "Enable")).thenReturn(null);
    File backglass = tempDir.resolve("Twister.directb2s").toFile();
    backglass.createNewFile();
    when(game.getDirectB2SFile()).thenReturn(backglass);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(false);
    assertThat(folderLookupService.getAltSoundInstallFolder(game, "twst_405")).isEqualTo(shared);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(true);

    // the folder of the plugin, if the plugin can read it
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(new VpxPluginFolders(null, sharedRoot, null, null, null, null, java.util.List.of()));
    assertThat(folderLookupService.getAltSoundInstallFolder(game, "twst_405")).isEqualTo(shared);
    File sounds = tempDir.resolve("sounds").toFile();
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(new VpxPluginFolders(null, sounds, null, null, null, null, java.util.List.of()));
    assertThat(folderLookupService.getAltSoundInstallFolder(game, "twst_405")).isEqualTo(next);

    when(emulator.getEmulatorVersion()).thenReturn("10.8.1");
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(null);
    assertThat(folderLookupService.getAltSoundInstallFolder(game, "twst_405")).isEqualTo(shared);
  }

  // ---- ALT color of VPX 10.9 ----

  @Test
  void altColor_vpx109_isInstalledNextToTheTable() throws Exception {
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    File shared = tempDir.resolve("VPinMAME/altcolor/twst_405").toFile();
    shared.mkdirs();
    new File(shared, "twst_405.cROMc").createNewFile();
    File serum = new File(tableFolder, "serum/twst_405");
    File vni = new File(tableFolder, "vni/twst_405");
    GameEmulator emulator = legacyEmulator();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    lenient().when(emulator.getGamesFolder()).thenReturn(tempDir.resolve("Tables").toFile());
    lenient().when(vpxSettingsService.isPluginEnabled(eq(emulator), anyString())).thenReturn(true);
    // not part of VPX
    lenient().when(vpxSettingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(false);
    lenient().when(vpxSettingsService.isPluginEnabled(emulator, "B2SLegacy")).thenReturn(false);
    Game game = tableGame(emulator, tableFolder);

    // the shared files are still shown
    assertThat(folderLookupService.getAltColorFolders(game, "twst_405")).containsExactly(shared);
    assertThat(folderLookupService.isColorizationPluginUsed(game)).isTrue();
    assertThat(folderLookupService.getSerumInstallFolder(game, "twst_405")).isEqualTo(serum);
    assertThat(folderLookupService.getVniInstallFolder(game, "twst_405")).isEqualTo(vni);
    // the plugins do not read the shared folder, the one next to the table is opened
    assertThat(folderLookupService.getAltColorOpenFolder(game, shared)).isEqualTo(serum);
    when(vpxSettingsService.isPluginEnabled(emulator, "Serum")).thenReturn(false);
    assertThat(folderLookupService.getAltColorOpenFolder(game, shared)).isEqualTo(vni);
    when(vpxSettingsService.isPluginEnabled(emulator, "Serum")).thenReturn(true);

    // the table uses the legacy VPinMAME
    when(vpxSettingsService.getTableIniValue(game, "Plugin.PinMAME", "Enable")).thenReturn("0");
    assertThat(folderLookupService.isColorizationPluginUsed(game)).isFalse();
    assertThat(folderLookupService.getSerumInstallFolder(game, "twst_405")).isEqualTo(shared);
    assertThat(folderLookupService.getAltColorOpenFolder(game, shared)).isEqualTo(shared);
    when(vpxSettingsService.getTableIniValue(game, "Plugin.PinMAME", "Enable")).thenReturn(null);

    // the folder set for the plugin
    File serumPath = tempDir.resolve("serumPath").toFile();
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(pluginFolders(null, null, serumPath, null));
    assertThat(folderLookupService.getSerumInstallFolder(game, "twst_405")).isEqualTo(new File(serumPath, "twst_405"));
    assertThat(folderLookupService.getVniInstallFolder(game, "twst_405")).isEqualTo(vni);
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(null);

    // files next to the table replace the shared ones, also those of the other kind
    vni.mkdirs();
    new File(vni, "pin2dmd.pal").createNewFile();
    assertThat(folderLookupService.getAltColorFolders(game, "twst_405")).containsExactly(serum, vni);
    // same with a pinmame folder next to the table
    folderLookupService.createPerTableFileStructure(tableFolder);
    assertThat(folderLookupService.getAltColorFolders(game, "twst_405")).containsExactly(serum, vni);
    org.apache.commons.io.FileUtils.deleteDirectory(new File(tableFolder, "pinmame"));

    when(emulator.getEmulatorVersion()).thenReturn("10.8.1");
    assertThat(folderLookupService.getAltColorFolders(game, "twst_405")).containsExactly(shared);
    assertThat(folderLookupService.getVniInstallFolder(game, "twst_405")).isEqualTo(shared);
    assertThat(folderLookupService.getAltColorOpenFolder(game, shared)).isEqualTo(shared);
  }

  @Test
  void altColor_perTableFolder_findsTheFolderOfThePlugin() throws Exception {
    File tableFolder = tempDir.resolve("Tables/Twister").toFile();
    File serumPath = tempDir.resolve("serumPath").toFile();
    new File(serumPath, "twst_405").mkdirs();
    new File(serumPath, "twst_405/twst_405.cROMc").createNewFile();
    GameEmulator emulator = legacyEmulator();
    when(emulator.getGamesFolder()).thenReturn(tempDir.resolve("Tables").toFile());
    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(pluginFolders(null, null, serumPath, null));
    Game game = tableGame(emulator, tableFolder);
    folderLookupService.createPerTableFileStructure(tableFolder);

    assertThat(folderLookupService.getSerumFolder(game, "twst_405")).isEqualTo(new File(serumPath, "twst_405"));
    assertThat(folderLookupService.getSerumInstallFolder(game, "twst_405")).isEqualTo(new File(tableFolder, "serum/twst_405"));
  }

  @Test
  void copySharedRomToTableFolder_restoredRomWithoutItsParent_copiesTheParent() throws Exception {
    File sharedRom = createSharedRom("twst_405.zip");
    File parentRom = createSharedRom("twst_404.zip");
    Game game = perTableGame("twst_405");
    File existing = tempDir.resolve("Tables/Twister/pinmame/roms/twst_405.zip").toFile();
    existing.getParentFile().mkdirs();
    existing.createNewFile();
    org.mockito.Mockito.when(vPinMameService.getParentRomFiles(sharedRom)).thenReturn(java.util.List.of(parentRom));

    assertThat(folderLookupService.copySharedRomToTableFolder(game)).isNull();
    assertThat(new File(existing.getParentFile(), "twst_404.zip")).exists();
  }

  @Test
  void copySharedRomToTableFolder_copiesTheGodotOverrideOfVpmuOnly() throws Exception {
    createSharedRom("winchester_261112.zip");
    createSharedRom("twst_405.zip");
    createSharedRom("override.cfg");

    File copied = folderLookupService.copySharedRomToTableFolder(perTableGame("winchester_261112"));
    File override = new File(copied.getParentFile(), "override.cfg");
    assertThat(override).exists();

    assertThat(override.delete()).isTrue();
    assertThat(folderLookupService.copySharedRomToTableFolder(perTableGame("twst_405"))).exists();
    assertThat(override).doesNotExist();
  }

  // ---- getTablePupPackFolder ----

  @Test
  void getTablePupPackFolder_prefersThePinmameSubfolder() {
    File table = tempDir.resolve("Tables/Apollo 13").toFile();
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getGamesFolder()).thenReturn(tempDir.resolve("Tables").toFile());
    Game game = mock(Game.class);
    when(game.isVpxGame()).thenReturn(true);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getGameFolder()).thenReturn(table);
    when(game.getGameFile()).thenReturn(new File(table, "Apollo 13.vpx"));
    when(game.getRom()).thenReturn("apollo13");
    assertThat(folderLookupService.getTablePupPackFolder(game)).isNull();

    File pack = new File(table, "pupvideos/apollo13");
    assertThat(pack.mkdirs()).isTrue();
    assertThat(folderLookupService.getTablePupPackFolder(game)).isEqualTo(pack);

    File pinMamePack = new File(table, "pupvideos/pinmame/apollo13");
    assertThat(pinMamePack.mkdirs()).isTrue();
    assertThat(folderLookupService.getTablePupPackFolder(game)).isEqualTo(pinMamePack);
  }
}
