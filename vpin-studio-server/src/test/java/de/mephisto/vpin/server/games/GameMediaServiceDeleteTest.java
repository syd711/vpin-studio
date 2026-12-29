package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.dmd.DMDPackage;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.descriptors.DeleteCheck;
import de.mephisto.vpin.restclient.games.descriptors.DeleteDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.DeleteFailure;
import de.mephisto.vpin.restclient.games.descriptors.DeleteOption;
import de.mephisto.vpin.restclient.games.descriptors.DeleteResult;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.assets.AssetRepository;
import de.mephisto.vpin.server.assets.AssetService;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.dmd.DMDService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.pinvol.PinVolService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.system.DefaultPictureService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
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
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Deletes tables against a real folder layout. The per table layout (Linux standalone without a shared VPinMAME folder)
 * keeps the ROM, NVRAM and config next to the table, e.g. Tables/Twister/pinmame/roms/twister.zip.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class GameMediaServiceDeleteTest {

  private static final String ROM = "twister";

  @Mock
  private EmulatorService emulatorService;
  @Mock
  private GameService gameService;
  @Mock
  private FrontendService frontendService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private DefaultPictureService defaultPictureService;
  @Mock
  private PupPacksService pupPacksService;
  @Mock
  private PinVolService pinVolService;
  @Mock
  private DMDService dmdService;
  @Mock
  private DMDDeviceIniService dmdDeviceIniService;
  @Mock
  private VPinMameRomAliasService vPinMameRomAliasService;
  @Mock
  private AltSoundService altSoundService;
  @Mock
  private AltColorService altColorService;
  @Mock
  private BackglassService backglassService;
  @Mock
  private MusicService musicService;
  @Mock
  private AssetService assetService;
  @Mock
  private AssetRepository assetRepository;
  @Mock
  private GameDetailsRepositoryService gameDetailsRepositoryService;
  @Mock
  private GameLifecycleService gameLifecycleService;

  @Spy
  private VPinMameService vPinMameService = new VPinMameService();

  @Mock
  private de.mephisto.vpin.server.vr.VRService vrService;

  @InjectMocks
  private GameMediaService service;

  @TempDir
  Path tempDir;

  private File gamesFolder;
  private File tableFolder;
  private GameEmulator emulator;
  private Game game;

  @BeforeEach
  void setUp() throws IOException {
    gamesFolder = tempDir.resolve("Tables").toFile();
    tableFolder = new File(gamesFolder, "Twister");
    assertThat(tableFolder.mkdirs()).isTrue();

    FolderLookupService folderLookupService = new FolderLookupService();
    ReflectionTestUtils.setField(folderLookupService, "vPinMameService", vPinMameService);
    ReflectionTestUtils.setField(vPinMameService, "folderLookupService", folderLookupService);
    ReflectionTestUtils.setField(service, "folderLookupService", folderLookupService);

    // the registry and the DMD device ini are Windows only
    doReturn(true).when(vPinMameService).deleteOptions(any());
    doReturn(true).when(dmdDeviceIniService).deleteEntry(any());

    // the collaborators that are not about files in the table folder report success
    when(defaultPictureService.deleteAllPictures(any())).thenReturn(true);
    when(pupPacksService.delete(any())).thenReturn(true);
    when(altSoundService.delete(any())).thenReturn(true);
    when(altColorService.delete(any())).thenReturn(true);
    when(musicService.delete(any())).thenReturn(true);
    when(musicService.delete(any(), any())).thenReturn(true);
    when(backglassService.deleteB2STableSettings(any())).thenReturn(true);
    when(vPinMameRomAliasService.deleteAlias(any(), any(), any())).thenReturn(true);
    when(frontendService.deleteGame(anyInt())).thenReturn(true);
    // media is shared by the game name, as for the frontends
    MediaAccessStrategy mediaAccessStrategy = mock(MediaAccessStrategy.class);
    when(mediaAccessStrategy.isSharingMedia(any(), any())).thenCallRealMethod();
    FrontendConnector frontendConnector = mock(FrontendConnector.class);
    when(frontendConnector.getMediaAccessStrategy()).thenReturn(mediaAccessStrategy);
    when(frontendService.getFrontendConnector()).thenReturn(frontendConnector);

    emulator = new GameEmulator();
    emulator.setId(1);
    emulator.setType(EmulatorType.VisualPinball);
    emulator.setGameExt("vpx");
    emulator.setInstallationDirectory(tempDir.toFile().getAbsolutePath());
    emulator.setGamesDirectory(gamesFolder.getAbsolutePath());
    emulator.setPerTableFileStructure(true);

    game = createGame(1, tableFolder, "Twister.vpx");
    when(gameService.getGame(1)).thenReturn(game);
    when(emulatorService.getGameEmulator(1)).thenReturn(emulator);
  }

  // ---- ROM ----

  @Test
  void deleteRom_perTableLayout_deletesRomNextToTable() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    File nvram = touch(tableFolder, "pinmame/nvram/" + ROM + ".nv");

    DeleteDescriptor descriptor = tableFilesOnly();
    descriptor.setDeleteRom(true);

    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(romZip).doesNotExist();
    assertThat(new File(tableFolder, "Twister.vpx")).doesNotExist();
    assertThat(nvram).exists();
    assertThat(tableFolder).exists();
  }

  @Test
  void deleteRom_perTableLayout_keepsRomWhenNotSelected() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");

    assertThat(service.deleteGame(tableFilesOnly())).isTrue();

    assertThat(romZip).exists();
    assertThat(tableFolder).exists();
  }

  @Test
  void deleteRom_perTableLayout_findsRomWithDifferentCase() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/TWISTER.zip");

    DeleteDescriptor descriptor = tableFilesOnly();
    descriptor.setDeleteRom(true);
    service.deleteGame(descriptor);

    assertThat(romZip).doesNotExist();
  }

  @Test
  void deleteRom_keepsRomUsedByAnotherTable() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    Game other = createGame(2, tableFolder, "Twister Remake.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, other));

    DeleteDescriptor descriptor = tableFilesOnly();
    descriptor.setDeleteRom(true);

    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(romZip).exists();
    assertThat(new File(tableFolder, "Twister.vpx")).doesNotExist();
  }

  @Test
  void deleteRom_deletesRomUsedByTablesDeletedTogether() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    Game other = createGame(2, tableFolder, "Twister Remake.vpx");
    when(gameService.getGame(2)).thenReturn(other);
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, other));
    // the second table looks for the ROM deleted by the first one in the shared roms folder, there is none
    doReturn(null).when(vPinMameService).getRomsFolder();

    DeleteDescriptor descriptor = tableFilesOnly();
    descriptor.setGameIds(List.of(1, 2));
    descriptor.setDeleteRom(true);

    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(romZip).doesNotExist();
  }

  @Test
  void deleteEverything_keepsTableFileReferencedByAnotherGame() throws IOException {
    Game duplicate = createGame(2, tableFolder, "Twister.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, duplicate));

    service.deleteGame(everything());

    assertThat(new File(tableFolder, "Twister.vpx")).exists();
    assertThat(tableFolder).exists();
  }

  // ---- backglass backups ----

  @Test
  void deleteBackglass_deletesTheBackupsOfAllVersions() throws IOException {
    File other = touch(tableFolder, "Twister Remake.directb2s.backup");
    touch(tableFolder, "Twister Remake.vpx");
    File backup = touch(tableFolder, "Twister.directb2s.backup");
    File versionBackup = touch(tableFolder, "Twister (1).directb2s.backup");
    touch(tableFolder, "Twister.directb2s");
    touch(tableFolder, "Twister (1).directb2s");
    de.mephisto.vpin.restclient.directb2s.DirectB2S b2s = new de.mephisto.vpin.restclient.directb2s.DirectB2S();
    b2s.addVersion("Twister/Twister.directb2s");
    b2s.addVersion("Twister/Twister (1).directb2s");
    when(backglassService.getDirectB2SAndVersions(game)).thenReturn(b2s);

    DeleteDescriptor descriptor = tableFilesOnly();
    descriptor.setDeleteDirectB2s(true);
    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(backup).doesNotExist();
    assertThat(versionBackup).doesNotExist();
    assertThat(new File(tableFolder, "Twister.directb2s")).doesNotExist();
    assertThat(other).exists();
  }

  @Test
  void deleteTable_keepsTheBackupIfTheBackglassIsKept() throws IOException {
    File backglass = touch(tableFolder, "Twister.directb2s");
    File backup = touch(tableFolder, "Twister.directb2s.backup");

    assertThat(service.deleteGame(tableFilesOnly())).isTrue();

    assertThat(backglass).exists();
    assertThat(backup).exists();
  }

  // ---- table folder ----

  @Test
  void deleteEverything_perTableLayout_deletesTableFolder() throws IOException {
    touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    touch(tableFolder, "pinmame/nvram/" + ROM + ".nv");
    touch(tableFolder, "pinmame/cfg/" + ROM + ".cfg");
    touch(tableFolder, "user/VPReg.stg");
    touch(tableFolder, "music/theme.mp3");
    touch(tableFolder, "altsound/" + ROM + "/altsound.csv");
    touch(tableFolder, "Twister.directb2s");
    touch(tableFolder, "Twister.ini");

    assertThat(service.deleteGame(everything())).isTrue();

    assertThat(tableFolder).doesNotExist();
    assertThat(gamesFolder).exists();
  }

  @Test
  void deleteEverything_perTableLayout_keepsFolderWithAnotherTable() throws IOException {
    File other = touch(tableFolder, "Twister Remake.vpx");
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");

    service.deleteGame(everything());

    assertThat(other).exists();
    assertThat(tableFolder).exists();
    assertThat(new File(tableFolder, "Twister.vpx")).doesNotExist();
    assertThat(romZip).doesNotExist();
  }

  @Test
  void deleteEverything_perTableLayout_neverDeletesGamesFolder() throws IOException {
    File looseTable = touch(gamesFolder, "Loose.vpx");
    Game loose = createGame(2, gamesFolder, "Loose.vpx");
    when(gameService.getGame(2)).thenReturn(loose);
    touch(gamesFolder, "Twister/Twister.vpx");

    DeleteDescriptor descriptor = everything();
    descriptor.setGameIds(List.of(2));
    service.deleteGame(descriptor);

    assertThat(looseTable).doesNotExist();
    assertThat(gamesFolder).exists();
    assertThat(tableFolder).exists();
  }

  @Test
  void deleteEverything_batchInSameFolder_deletesFolderOnce() throws IOException {
    //on Windows, the pinmame folder marks the per table layout; the second table finds no ROM next to it any more
    //and looks into the shared VPinMAME folder
    touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    doReturn(tempDir.resolve("VPinMAME/roms").toFile()).when(vPinMameService).getRomsFolder();
    touch(tableFolder, "Twister Remake.vpx");
    Game remake = createGame(2, tableFolder, "Twister Remake.vpx");
    when(gameService.getGame(2)).thenReturn(remake);

    DeleteDescriptor descriptor = everything();
    descriptor.setGameIds(List.of(1, 2));

    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(tableFolder).doesNotExist();
  }

  @Test
  void deleteSelection_perTableLayout_keepsFolderWithRemainingFiles() throws IOException {
    File nvram = touch(tableFolder, "pinmame/nvram/" + ROM + ".nv");

    service.deleteGame(tableFilesOnly());

    assertThat(nvram).exists();
    assertThat(tableFolder).exists();
  }

  @Test
  void deleteSelection_perTableLayout_deletesEmptyFolder() {
    assertThat(service.deleteGame(tableFilesOnly())).isTrue();

    assertThat(tableFolder).doesNotExist();
  }

  @Test
  void deleteSelection_perTableLayout_deletesFolderWithEmptySubfolders() {
    assertThat(new File(tableFolder, "pinmame/roms").mkdirs()).isTrue();
    assertThat(new File(tableFolder, "pinmame/nvram").mkdirs()).isTrue();
    assertThat(new File(tableFolder, "music").mkdirs()).isTrue();

    assertThat(service.deleteGame(tableFilesOnly())).isTrue();

    assertThat(tableFolder).doesNotExist();
    assertThat(gamesFolder).exists();
  }

  @Test
  void deleteSelection_perTableLayout_keepsFolderWithFileInSubSubfolder() throws IOException {
    assertThat(new File(tableFolder, "music").mkdirs()).isTrue();
    File cfg = touch(tableFolder, "pinmame/cfg/" + ROM + ".cfg");

    service.deleteGame(tableFilesOnly());

    assertThat(cfg).exists();
    assertThat(tableFolder).exists();
  }

  @Test
  void deleteSelection_perTableLayout_neverDeletesGamesFolderWithEmptySubfolders() throws IOException {
    assertThat(new File(gamesFolder, "Empty/pinmame/roms").mkdirs()).isTrue();
    touch(gamesFolder, "Loose.vpx");
    Game loose = createGame(2, gamesFolder, "Loose.vpx");
    when(gameService.getGame(2)).thenReturn(loose);
    org.apache.commons.io.FileUtils.deleteDirectory(tableFolder);

    DeleteDescriptor descriptor = tableFilesOnly();
    descriptor.setGameIds(List.of(2));
    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(gamesFolder).exists();
    assertThat(new File(gamesFolder, "Empty/pinmame/roms")).exists();
  }

  @Test
  void deleteSelection_legacyLayout_keepsFolderWithEmptySubfolders() {
    emulator.setPerTableFileStructure(false);
    emulator.setPerTableFileStructureSupported(false);
    assertThat(new File(tableFolder, "music").mkdirs()).isTrue();

    service.deleteGame(tableFilesOnly());

    assertThat(new File(tableFolder, "music")).exists();
  }

  // ---- failing steps ----

  @Test
  void failingStep_doesNotSkipTheFollowingSteps() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    doThrow(new IllegalStateException("highscores")).when(highscoreService).deleteHighscore(any());
    when(pupPacksService.delete(any())).thenThrow(new IllegalStateException("pup pack"));
    when(vPinMameRomAliasService.deleteAlias(any(), any(), any())).thenThrow(new IllegalStateException("alias"));
    doThrow(new IllegalStateException("dmd device ini")).when(dmdDeviceIniService).deleteEntry(any());

    assertThat(service.deleteGame(everything())).isFalse();

    assertThat(romZip).doesNotExist();
    assertThat(new File(tableFolder, "Twister.vpx")).doesNotExist();
    assertThat(tableFolder).doesNotExist();
    verify(frontendService).deleteGame(1);
    verify(gameLifecycleService).notifyGameDeleted(1);
  }

  @Test
  void failingSteps_areReportedWithTheirFiles() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    File altSound = touch(tableFolder, "pinmame/altsound/" + ROM + "/altsound.csv").getParentFile();
    doReturn(false).when(vPinMameService).deleteRom(any());
    when(altSoundService.getAltSoundFolder(any())).thenReturn(altSound);
    when(altSoundService.delete(any())).thenReturn(false);
    doReturn(false).when(dmdDeviceIniService).deleteEntry(any());

    DeleteDescriptor descriptor = tableFilesOnly();
    descriptor.setDeleteRom(true);
    descriptor.setDeleteAltSound(true);
    descriptor.setDeleteDMDDeviceIni(true);
    DeleteResult result = service.deleteGames(descriptor);

    assertThat(result.isSuccess()).isFalse();
    assertThat(result.getFailures()).extracting(DeleteFailure::getOption)
        .containsExactlyInAnyOrder(DeleteOption.ROM, DeleteOption.ALT_SOUND, DeleteOption.DMD_DEVICE_INI);
    assertThat(filesOf(result, DeleteOption.ROM)).containsExactly(romZip.getAbsolutePath());
    assertThat(filesOf(result, DeleteOption.ALT_SOUND)).containsExactly(altSound.getAbsolutePath());
    assertThat(filesOf(result, DeleteOption.DMD_DEVICE_INI)).isEmpty();
  }

  @Test
  void missingDmdFolder_isNotReported() {
    when(dmdService.getDMDPackage(any())).thenReturn(new DMDPackage());
    DeleteDescriptor descriptor = tableFilesOnly();
    descriptor.setDeleteDMDs(true);

    assertThat(service.deleteGames(descriptor).isSuccess()).isTrue();
    verify(dmdService, never()).delete(any());
  }

  @Test
  void failingFile_isNotReportedIfTheTableFolderIsDeletedAfterwards() throws IOException {
    touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    doReturn(false).when(vPinMameService).deleteRom(any());

    assertThat(service.deleteGames(everything()).getFailures()).isEmpty();
    assertThat(tableFolder).doesNotExist();
  }

  @Test
  void failingFrontendEntryAndMedia_areReportedSeparately() throws IOException {
    DeleteResult result = new DeleteResult();
    File media = touch(tempDir.toFile(), "media/wheel.png");
    result.addFailure(DeleteOption.FRONTEND, List.of());
    result.addFailure(DeleteOption.FRONTEND, List.of(media));
    result.addFailure(DeleteOption.FRONTEND, List.of(media));

    assertThat(result.getFailures()).extracting(DeleteFailure::getFiles)
        .containsExactly(List.of(), List.of(media.getAbsolutePath()));

    // the result is sent to the client as JSON
    tools.jackson.databind.json.JsonMapper mapper = tools.jackson.databind.json.JsonMapper.builder().build();
    DeleteResult read = mapper.readValue(mapper.writeValueAsString(result), DeleteResult.class);
    assertThat(read.isSuccess()).isFalse();
    assertThat(filesOf(read, DeleteOption.FRONTEND)).isEmpty();
  }

  private static List<String> filesOf(DeleteResult result, DeleteOption option) {
    return result.getFailures().stream().filter(f -> f.getOption() == option).findFirst().orElseThrow().getFiles();
  }

  @Test
  void failingGame_doesNotSkipTheFollowingGame() throws IOException {
    File otherFolder = new File(gamesFolder, "Other");
    Game other = createGame(2, otherFolder, "Other.vpx");
    File otherRom = touch(otherFolder, "pinmame/roms/" + ROM + ".zip");
    when(gameService.getGame(1)).thenThrow(new IllegalStateException("broken game"));
    when(gameService.getGame(2)).thenReturn(other);

    DeleteDescriptor descriptor = everything();
    descriptor.setGameIds(List.of(1, 2));

    assertThat(service.deleteGame(descriptor)).isFalse();

    assertThat(otherRom).doesNotExist();
    assertThat(otherFolder).doesNotExist();
  }

  @Test
  void unknownGame_doesNotSkipTheFollowingGame() throws IOException {
    when(gameService.getGame(3)).thenReturn(null);

    DeleteDescriptor descriptor = tableFilesOnly();
    descriptor.setGameIds(List.of(3, 1));

    assertThat(service.deleteGame(descriptor)).isFalse();

    assertThat(new File(tableFolder, "Twister.vpx")).doesNotExist();
  }

  @Test
  void failingMediaAsset_doesNotSkipTheOtherAssets() throws IOException {
    File first = touch(tempDir.toFile(), "media/first.png");
    File second = touch(tempDir.toFile(), "media/second.png");
    FrontendMediaItem brokenItem = mock(FrontendMediaItem.class);
    when(brokenItem.getFile()).thenThrow(new IllegalStateException("broken item"));
    FrontendMediaItem firstItem = mock(FrontendMediaItem.class);
    when(firstItem.getFile()).thenReturn(first);
    FrontendMediaItem secondItem = mock(FrontendMediaItem.class);
    when(secondItem.getFile()).thenReturn(second);
    when(frontendService.getMediaItems(any(), eq(VPinScreen.Wheel))).thenReturn(List.of(firstItem));
    when(frontendService.getMediaItems(any(), eq(VPinScreen.BackGlass))).thenReturn(List.of(secondItem));
    when(frontendService.getMediaItems(any(), eq(VPinScreen.Topper))).thenReturn(List.of(brokenItem));

    assertThat(service.deleteGame(everything())).isFalse();

    assertThat(first).doesNotExist();
    assertThat(second).doesNotExist();
  }

  @Test
  void mediaOfAnotherEmulatorWithSameMediaFolder_isKept() throws IOException {
    File wheel = givenWheelMediaSharedWithOtherEmulator("POPMedia/Visual Pinball X");

    service.deleteGame(everything());

    assertThat(wheel).exists();
  }

  @Test
  void mediaOfAnotherEmulatorWithOwnMediaFolder_isDeleted() throws IOException {
    File wheel = givenWheelMediaSharedWithOtherEmulator("POPMedia/Visual Pinball X 10.9");

    service.deleteGame(everything());

    assertThat(wheel).doesNotExist();
  }

  /**
   * A copy of the table on a second emulator with the same game name, as created by "Copy Table".
   */
  private File givenWheelMediaSharedWithOtherEmulator(String otherMediaFolder) throws IOException {
    emulator.setMediaDirectory(tempDir.resolve("POPMedia/Visual Pinball X").toString());
    GameEmulator otherEmulator = new GameEmulator();
    otherEmulator.setId(2);
    otherEmulator.setType(EmulatorType.VisualPinball);
    otherEmulator.setMediaDirectory(tempDir.resolve(otherMediaFolder).toString());
    game.setGameName("Twister");
    Game other = createGame(2, new File(tempDir.toFile(), "Other/Twister"), "Twister.vpx");
    other.setEmulator(otherEmulator);
    other.setGameName("Twister");
    when(frontendService.getGames()).thenReturn(List.of(game, other));

    MediaAccessStrategy strategy = frontendService.getFrontendConnector().getMediaAccessStrategy();
    when(strategy.getGameMediaFolder(any(), any(), any(), anyBoolean())).thenAnswer(invocation -> {
      Game g = invocation.getArgument(0);
      return new File(g.getEmulator().getMediaDirectory(), invocation.getArgument(1, VPinScreen.class).name());
    });

    File wheel = touch(tempDir.toFile(), "POPMedia/Visual Pinball X/Wheel/Twister.png");
    FrontendMediaItem wheelItem = mock(FrontendMediaItem.class);
    when(wheelItem.getFile()).thenReturn(wheel);
    when(frontendService.getMediaItems(any(), eq(VPinScreen.Wheel))).thenReturn(List.of(wheelItem));
    return wheel;
  }

  // ---- medias folder next to the table (VPX 10.9 with a frontend) ----

  /**
   * VPX 10.9 on Windows: the emulator uses the shared VPinMAME folder, the table folder has no pinmame folder.
   */
  private void givenVpx109WithSharedVPinMame() {
    emulator.setPerTableFileStructure(false);
    emulator.setPerTableFileStructureSupported(true);
    emulator.setMameDirectory(tempDir.resolve("VPinMAME").toFile().getAbsolutePath());
    doReturn(tempDir.resolve("VPinMAME/roms").toFile()).when(vPinMameService).getRomsFolder();
    doReturn(tempDir.resolve("VPinMAME/cfg").toFile()).when(vPinMameService).getCfgFolder();
  }

  @Test
  void deleteEverything_vpx109_deletesMediasAndTableFolder() throws IOException {
    givenVpx109WithSharedVPinMame();
    touch(tableFolder, "medias/(Playfield) Twister.mp4");
    touch(tableFolder, "medias/(Wheel) Twister.png");
    touch(tableFolder, "medias/" + MediasFolderService.MANIFEST);
    touch(tableFolder, "cache/Twister/textures.bin");

    assertThat(service.deleteGame(everything())).isTrue();

    assertThat(tableFolder).doesNotExist();
    assertThat(gamesFolder).exists();
  }

  @Test
  void deleteEverything_keepAssets_keepsMedias() throws IOException {
    givenVpx109WithSharedVPinMame();
    File playfield = touch(tableFolder, "medias/(Playfield) Twister.mp4");

    DeleteDescriptor descriptor = everything();
    descriptor.setKeepAssets(true);
    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(playfield).exists();
    assertThat(new File(tableFolder, "Twister.vpx")).doesNotExist();
  }

  @Test
  void deleteEverything_perTableLayout_keepAssets_keepsTableFolderWithMedias() throws IOException {
    touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    File playfield = touch(tableFolder, "medias/(Playfield) Twister.mp4");

    DeleteDescriptor descriptor = everything();
    descriptor.setKeepAssets(true);
    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(playfield).exists();
  }

  @Test
  void deleteEverything_perTableLayout_pupPackNotSelected_keepsTableFolder() throws IOException {
    touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    File pupPack = touch(tableFolder, "pupvideos/" + ROM + "/screens.pup");

    DeleteDescriptor descriptor = everything();
    descriptor.setDeletePupPack(false);
    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(pupPack).exists();
  }

  @Test
  void deleteFromFrontend_tableRemainingInFolder_deletesOnlyItsOwnMedia() throws IOException {
    givenVpx109WithSharedVPinMame();
    Game remake = createGame(2, tableFolder, "Twister Remake.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, remake));
    File folderMedia = touch(tableFolder, "medias/(Playfield) Twister.mp4");
    File remakeMedia = touch(tableFolder, "medias/(Playfield) Twister Remake.mp4");
    File ownMedia = touch(tableFolder, "medias/(Wheel) Twister01.png");
    // named after the table file "Twister.vpx", which is also the folder name: shared with the remake
    assertThat(service.deleteGame(everything())).isTrue();

    assertThat(folderMedia).exists();
    assertThat(ownMedia).exists();
    assertThat(remakeMedia).exists();
    assertThat(tableFolder).exists();
  }

  @Test
  void deleteFromFrontend_tableRemainingInFolder_deletesMediaNamedAfterTableFile() throws IOException {
    givenVpx109WithSharedVPinMame();
    Game remake = createGame(2, tableFolder, "Twister Remake.vpx");
    when(gameService.getGame(2)).thenReturn(remake);
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, remake));
    File folderMedia = touch(tableFolder, "medias/(Playfield) Twister.mp4");
    File remakeMedia = touch(tableFolder, "medias/(Playfield) Twister Remake.mp4");
    File remakeMedia2 = touch(tableFolder, "medias/(Wheel) Twister Remake01.png");

    DeleteDescriptor descriptor = everything();
    descriptor.setGameIds(List.of(2));
    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(remakeMedia).doesNotExist();
    assertThat(remakeMedia2).doesNotExist();
    assertThat(folderMedia).exists();
  }

  @Test
  void deleteSelection_vpx109_keepsFolderWithFilesBesideGeneratedFolders() throws IOException {
    givenVpx109WithSharedVPinMame();
    touch(tableFolder, "cache/Twister/textures.bin");
    File notes = touch(tableFolder, "notes.txt");

    service.deleteGame(everything());

    assertThat(notes).exists();
    assertThat(tableFolder).exists();
  }

  @Test
  void containsNoFiles_ignoresOnlyTheGivenTopLevelFolders() throws IOException {
    touch(tableFolder, "cache/a/b.bin");
    assertThat(GameMediaService.containsNoFiles(tableFolder, GameMediaService.VPX_GENERATED_FOLDERS)).isFalse(); // Twister.vpx
    assertThat(new File(tableFolder, "Twister.vpx").delete()).isTrue();
    assertThat(GameMediaService.containsNoFiles(tableFolder, GameMediaService.VPX_GENERATED_FOLDERS)).isTrue();
    assertThat(GameMediaService.containsNoFiles(tableFolder)).isFalse();
    touch(tableFolder, "music/cache/x.mp3");
    assertThat(GameMediaService.containsNoFiles(tableFolder, GameMediaService.VPX_GENERATED_FOLDERS)).isFalse();
  }

  // ---- legacy layout ----

  @Test
  void deleteEverything_legacyLayout_keepsTableFolder() throws IOException {
    emulator.setPerTableFileStructure(false);
    emulator.setMameDirectory(tempDir.resolve("VPinMAME").toFile().getAbsolutePath());
    File sharedRom = touch(tempDir.resolve("VPinMAME").toFile(), "roms/" + ROM + ".zip");
    doReturn(sharedRom.getParentFile()).when(vPinMameService).getRomsFolder();
    doReturn(new File(sharedRom.getParentFile().getParentFile(), "cfg")).when(vPinMameService).getCfgFolder();
    File extra = touch(tableFolder, "notes.txt");

    service.deleteGame(everything());

    assertThat(sharedRom).doesNotExist();
    assertThat(extra).exists();
    assertThat(tableFolder).exists();
  }

  // ---- emulators ----

  @Test
  void zenTable_onlyRemovesTheFrontendEntry() throws IOException {
    GameEmulator zen = new GameEmulator();
    zen.setId(2);
    zen.setType(EmulatorType.ZenFX3);
    zen.setGamesDirectory(gamesFolder.getAbsolutePath());
    // a Zen "game file" is no file of its own, the ROM is the display name
    File zenFile = touch(gamesFolder, "Attack from Mars");
    File romLookalike = touch(tempDir.toFile(), "VPinMAME/roms/Attack from Mars.zip");
    doReturn(romLookalike.getParentFile()).when(vPinMameService).getRomsFolder();
    Game zenGame = createGame(5, gamesFolder, "Attack from Mars");
    zenGame.setEmulator(zen);
    zenGame.setRom("Attack from Mars");
    when(gameService.getGame(5)).thenReturn(zenGame);

    DeleteDescriptor descriptor = everything();
    descriptor.setGameIds(List.of(5));
    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(zenFile).exists();
    assertThat(romLookalike).exists();
    verify(highscoreService, never()).deleteHighscore(any());
    verify(pupPacksService, never()).delete(any());
    verify(frontendService).deleteGame(5);
  }

  @Test
  void mameGame_deletesTheGameFile() throws IOException {
    GameEmulator mame = new GameEmulator();
    mame.setId(3);
    mame.setType(EmulatorType.MAME);
    File romsFolder = tempDir.resolve("MAME/roms").toFile();
    mame.setGamesDirectory(romsFolder.getAbsolutePath());
    Game mameGame = createGame(6, romsFolder, "mm_109c.zip");
    mameGame.setEmulator(mame);
    when(gameService.getGame(6)).thenReturn(mameGame);

    DeleteDescriptor descriptor = everything();
    descriptor.setGameIds(List.of(6));
    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(mameGame.getGameFile()).doesNotExist();
    assertThat(romsFolder).exists();
    verify(altSoundService, never()).delete(any());
  }

  @Test
  void gameFileThatIsAFolder_isNotDeleted() {
    game.setGameFile(gamesFolder);

    assertThat(service.deleteGame(tableFilesOnly())).isFalse();

    assertThat(gamesFolder).exists();
    assertThat(tableFolder).exists();
  }

  // ---- shared ROM ----

  @Test
  void variantInSameFolder_keepsRomFiles() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    Game remake = createGame(2, tableFolder, "Twister Remake.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, remake));

    assertThat(service.deleteGame(everything())).isTrue();

    assertThat(new File(tableFolder, "Twister.vpx")).doesNotExist();
    assertThat(romZip).exists();
    assertThat(tableFolder).exists();
    verify(highscoreService, never()).deleteHighscore(any());
    verify(pupPacksService, never()).delete(any());
    verify(dmdDeviceIniService, never()).deleteEntry(any());
  }

  @Test
  void variantInOtherFolder_perTableLayout_deletesFolderFilesButKeepsSharedEntries() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    Game other = createGame(2, new File(gamesFolder, "Twister Other"), "Twister.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, other));

    service.deleteGame(everything());

    assertThat(romZip).doesNotExist();
    assertThat(tableFolder).doesNotExist();
    verify(pupPacksService, never()).delete(any());
    verify(backglassService, never()).deleteB2STableSettings(any());
  }

  @Test
  void variantDeletedTogether_doesNotKeepRomFiles() throws IOException {
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    Game remake = createGame(2, tableFolder, "Twister Remake.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, remake));

    // the client deletes one table per request and names the whole selection
    DeleteDescriptor descriptor = everything();
    descriptor.setSelectionIds(List.of(1, 2));
    service.deleteGame(descriptor);

    assertThat(romZip).doesNotExist();
  }

  @Test
  void variantInOtherFolder_perTableLayout_keepsRomOfTheSharedFolder() throws IOException {
    touch(tableFolder, "pinmame/nvram/" + ROM + ".nv");
    File sharedRom = touch(tempDir.toFile(), "VPinMAME/roms/" + ROM + ".zip");
    doReturn(sharedRom.getParentFile()).when(vPinMameService).getRomsFolder();
    Game other = createGame(2, new File(gamesFolder, "Twister Other"), "Twister.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, other));

    service.deleteGame(everything());

    assertThat(sharedRom).exists();
  }

  // ---- VPX 10.9 on Windows: emulator in the legacy layout, files next to the table ----

  @Test
  void variantInOtherFolder_legacyEmulator_deletesRomNextToTable() throws IOException {
    emulator.setPerTableFileStructure(false);
    File romZip = touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    Game other = createGame(2, new File(gamesFolder, "Twister Other"), "Twister.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, other));

    service.deleteGame(everything());

    assertThat(romZip).doesNotExist();
  }

  @Test
  void variantInOtherFolder_deletesPupPackNextToTable() throws IOException {
    File pupPack = touch(tableFolder, "pupvideos/" + ROM + "/screens.pup").getParentFile();
    Game other = createGame(2, new File(gamesFolder, "Twister Other"), "Twister.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, other));

    DeleteDescriptor descriptor = nothing();
    descriptor.setDeletePupPack(true);
    assertThat(service.deleteGame(descriptor)).isTrue();

    assertThat(pupPack).doesNotExist();
    verify(pupPacksService, never()).delete(any());
  }

  @Test
  void variantInSameFolder_keepsPupPackNextToTable() throws IOException {
    File pupPack = touch(tableFolder, "pupvideos/" + ROM + "/screens.pup").getParentFile();
    Game remake = createGame(2, tableFolder, "Twister Remake.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, remake));

    DeleteDescriptor descriptor = nothing();
    descriptor.setDeletePupPack(true);
    service.deleteGame(descriptor);

    assertThat(pupPack).exists();
  }

  @Test
  void deleteCheck_filesNextToTable_areNotInSharedFolders() throws IOException {
    emulator.setPerTableFileStructure(false);
    touch(tableFolder, "pinmame/roms/" + ROM + ".zip");
    touch(tableFolder, "pupvideos/" + ROM + "/screens.pup");
    Game other = createGame(2, new File(gamesFolder, "Twister Other"), "Twister.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, other));

    DeleteCheck check = service.getDeleteCheck(List.of(1));

    assertThat(check.isRomShared()).isTrue();
    assertThat(check.getSharedFolderOptions()).doesNotContain(DeleteOption.ROM, DeleteOption.PUP_PACK);
    assertThat(check.getLockedOptions()).doesNotContain(DeleteOption.ROM, DeleteOption.PUP_PACK)
        .contains(DeleteOption.DMD_DEVICE_INI, DeleteOption.B2S_TABLE_SETTINGS);
  }

  @Test
  void deleteCheck_romInSharedFolder_isLeftOutAndLocked() throws IOException {
    touch(tableFolder, "pinmame/nvram/" + ROM + ".nv");
    File sharedRom = touch(tempDir.toFile(), "VPinMAME/roms/" + ROM + ".zip");
    doReturn(sharedRom.getParentFile()).when(vPinMameService).getRomsFolder();
    Game other = createGame(2, new File(gamesFolder, "Twister Other"), "Twister.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game, other));

    DeleteCheck check = service.getDeleteCheck(List.of(1));

    assertThat(check.getSharedFolderOptions()).contains(DeleteOption.ROM);
    assertThat(check.getLockedOptions()).contains(DeleteOption.ROM);
  }

  // ---- helpers ----

  private Game createGame(int id, File folder, String fileName) throws IOException {
    File gameFile = touch(folder, fileName);
    Game g = new Game();
    g.setId(id);
    g.setEmulator(emulator);
    g.setGameFile(gameFile);
    g.setGameFileName(fileName);
    g.setRom(ROM);
    g.setScannedRom(ROM);
    return g;
  }

  private static File touch(File folder, String relativePath) throws IOException {
    File file = new File(folder, relativePath);
    Files.createDirectories(file.getParentFile().toPath());
    Files.writeString(file.toPath(), "x");
    return file;
  }

  private static DeleteDescriptor tableFilesOnly() {
    DeleteDescriptor descriptor = nothing();
    descriptor.setDeleteTable(true);
    return descriptor;
  }

  private static DeleteDescriptor nothing() {
    DeleteDescriptor d = new DeleteDescriptor();
    d.setDeleteTable(false);
    d.setDeleteDirectB2s(false);
    d.setDeleteFromFrontend(false);
    d.setDeletePupPack(false);
    d.setDeleteDMDs(false);
    d.setDeleteHighscores(false);
    d.setDeleteMusic(false);
    d.setDeleteAltSound(false);
    d.setDeleteAltColor(false);
    d.setDeleteCfg(false);
    d.setDeleteRom(false);
    d.setDeleteBAMCfg(false);
    d.setDeletePov(false);
    d.setDeleteRes(false);
    d.setDeleteIni(false);
    d.setDeleteVbs(false);
    d.setDeletePinVol(false);
    d.setDeleteAlias(false);
    d.setDeleteB2STableSettings(false);
    d.setDeleteDMDDeviceIni(false);
    d.setGameIds(List.of(1));
    return d;
  }

  private static DeleteDescriptor everything() {
    DeleteDescriptor d = nothing();
    d.setDeleteTable(true);
    d.setDeleteDirectB2s(true);
    d.setDeleteFromFrontend(true);
    d.setDeletePupPack(true);
    d.setDeleteDMDs(true);
    d.setDeleteHighscores(true);
    d.setDeleteMusic(true);
    d.setDeleteAltSound(true);
    d.setDeleteAltColor(true);
    d.setDeleteCfg(true);
    d.setDeleteRom(true);
    d.setDeleteBAMCfg(true);
    d.setDeletePov(true);
    d.setDeleteRes(true);
    d.setDeleteIni(true);
    d.setDeleteVbs(true);
    d.setDeletePinVol(true);
    d.setDeleteAlias(true);
    d.setDeleteB2STableSettings(true);
    d.setDeleteDMDDeviceIni(true);
    return d;
  }
}
