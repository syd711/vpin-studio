package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.LegacyAsset;
import de.mephisto.vpin.restclient.games.LegacyAssetType;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.puppack.PupPack;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class LegacyAssetsServiceTest {

  @Mock
  private EmulatorService emulatorService;
  @Mock
  private FrontendService frontendService;
  @Spy
  private FolderLookupService folderLookupService = new FolderLookupService();
  @Mock
  private VpxSettingsService vpxSettingsService;
  @Mock
  private VPinMameService vPinMameService;
  @Mock
  private AltSoundService altSoundService;
  @Mock
  private AltColorService altColorService;
  @Mock
  private PupPacksService pupPacksService;
  @Mock
  private MusicService musicService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @Mock
  private de.mephisto.vpin.server.preferences.PreferencesService preferencesService;

  private final de.mephisto.vpin.restclient.preferences.ServerSettings serverSettings = new de.mephisto.vpin.restclient.preferences.ServerSettings();

  @InjectMocks
  private LegacyAssetsService service;

  @TempDir
  File root;

  private File mame;
  private File media;
  private GameEmulator source;
  private GameEmulator target;
  private Game original;
  private Game game;

  @BeforeEach
  void setup() throws IOException {
    mame = new File(root, "VPinMAME");
    media = new File(root, "POPMedia");
    source = emulator(1, "VPX 10.8", "10.8.0");
    target = emulator(2, "VPX 10.9", "10.9.0");
    original = game(1, source, "Twilight Zone.vpx");
    game = game(2, target, "Twilight Zone (Bally 1993)/Twilight Zone.vpx");
    game.setRom("tz_94h");
    new File(game.getGameFolder(), "pinmame").mkdirs();

    when(preferencesService.getJsonPreference(de.mephisto.vpin.restclient.PreferenceNames.SERVER_SETTINGS,
        de.mephisto.vpin.restclient.preferences.ServerSettings.class)).thenReturn(serverSettings);
    when(emulatorService.getGameEmulators()).thenReturn(List.of(source, target));
    when(frontendService.getGames()).thenReturn(List.of(original, game));
    Frontend frontend = new Frontend();
    frontend.setSupportedScreens(List.of(VPinScreen.PlayField, VPinScreen.Wheel));
    when(frontendService.getFrontend()).thenReturn(frontend);
    when(frontendService.getFrontendConnector()).thenReturn(mock(FrontendConnector.class));
    when(frontendService.getMediaFolder(any(Game.class), any(VPinScreen.class), any(), anyBoolean())).thenAnswer(i ->
        new File(media, i.getArgument(0, Game.class).getEmulator().getName() + "/" + i.getArgument(1, VPinScreen.class).name()));
    when(frontendService.getMediaFiles(any(Game.class), any(VPinScreen.class))).thenAnswer(i -> {
      File[] files = new File(media, i.getArgument(0, Game.class).getEmulator().getName() + "/" + i.getArgument(1, VPinScreen.class).name()).listFiles();
      return files != null ? List.of(files) : List.of();
    });

    doReturn(true).when(folderLookupService).isPinMamePluginUsed(any(Game.class));
    doAnswer(i -> new File(mame, i.getArgument(1, String.class))).when(folderLookupService).getSharedPinMameFolder(any(), anyString());
    doReturn(mame).when(folderLookupService).getSharedMameFolder(any());
    doReturn(List.of()).when(folderLookupService).getMusicFolders(any(Game.class));
    when(altSoundService.getAltSoundInstallFolder(game)).thenReturn(new File(game.getGameFolder(), "altsound/tz_94h"));
    when(altColorService.getInstallFolder(eq(game), anyString())).thenReturn(new File(game.getGameFolder(), "serum/tz_94h"));
    when(vPinMameService.getCloneParents()).thenReturn(Map.of("tz_94h", "tz_92"));
  }

  private GameEmulator emulator(int id, String name, String version) {
    GameEmulator emulator = new GameEmulator();
    emulator.setId(id);
    emulator.setName(name);
    emulator.setType(EmulatorType.VisualPinball);
    File installation = new File(root, name);
    emulator.setInstallationDirectory(installation.getAbsolutePath());
    emulator.setGamesDirectory(new File(installation, "Tables").getAbsolutePath());
    emulator.setMediaDirectory(new File(media, name).getAbsolutePath());
    emulator.setEmulatorVersion(version);
    emulator.setPerTableFileStructureSupported(id == 2);
    return emulator;
  }

  private Game game(int id, GameEmulator emulator, String fileName) throws IOException {
    Game game = new Game();
    game.setId(id);
    game.setEmulator(emulator);
    game.setGameFile(write(new File(emulator.getGamesFolder(), fileName), "vpx"));
    game.setGameFileName(fileName);
    game.setGameName("TZ " + id);
    game.setGameDisplayName("Twilight Zone");
    return game;
  }

  private static File write(File file, String content) throws IOException {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content);
    return file;
  }

  private List<String> missing() {
    return service.getMissingAssets(game).stream().map(LegacyAsset::getId).toList();
  }

  private void copyAll() throws IOException {
    for (String id : missing()) {
      service.copyAsset(game, id);
    }
  }

  @Test
  void pinMameFiles_reportedAndCopied() throws IOException {
    write(new File(mame, "roms/tz_94h.zip"), "rom");
    File parent = write(new File(mame, "roms/tz_92.zip"), "parent");
    write(new File(mame, "nvram/tz_94h.nv"), "nv");
    write(new File(mame, "cfg/tz_94h.cfg"), "cfg");
    write(new File(mame, "cfg/default.cfg"), "default");
    write(new File(mame, "samples/tz_92.zip"), "samples");
    write(new File(mame, "altsound/tz_94h/altsound.csv"), "csv");
    write(new File(mame, "altcolor/tz_94h/tz_94h.cRZ"), "serum");
    write(new File(mame, "altcolor/tz_94h/tz_94h.pac"), "pac");
    when(vPinMameService.getParentRomFiles(any())).thenReturn(List.of(parent));

    assertThat(missing()).containsExactly("ROM", "NVRAM", "CFG", "SAMPLES", "ALT_SOUND", "ALT_COLOR");
    LegacyAsset rom = service.getMissingAssets(game).getFirst();
    assertThat(rom.getFileCount()).isEqualTo(2);
    assertThat(rom.getSize()).isEqualTo(9);

    copyAll();

    File folder = game.getGameFolder();
    assertThat(new File(folder, "pinmame/roms/tz_94h.zip")).hasContent("rom");
    assertThat(new File(folder, "pinmame/roms/tz_92.zip")).hasContent("parent");
    assertThat(new File(folder, "pinmame/nvram/tz_94h.nv")).hasContent("nv");
    assertThat(new File(folder, "pinmame/cfg/tz_94h.cfg")).hasContent("cfg");
    assertThat(new File(folder, "pinmame/cfg/default.cfg")).hasContent("default");
    assertThat(new File(folder, "pinmame/samples/tz_92.zip")).hasContent("samples");
    assertThat(new File(folder, "altsound/tz_94h/altsound.csv")).hasContent("csv");
    assertThat(new File(folder, "serum/tz_94h/tz_94h.cRZ")).hasContent("serum");
    assertThat(new File(folder, "serum/tz_94h/tz_94h.pac")).doesNotExist();
    assertThat(new File(mame, "roms/tz_94h.zip")).exists();
    assertThat(missing()).isEmpty();
    verify(highscoreService).scanScore(game, EventOrigin.USER_INITIATED);
  }

  @Test
  void pacFile_isConverted() throws IOException {
    File pac = write(new File(mame, "altcolor/tz_94h/pin2dmd.pac"), "pac");
    doReturn(false).when(folderLookupService).isVniPluginUsed(game);
    assertThat(missing()).isEmpty();

    doReturn(true).when(folderLookupService).isVniPluginUsed(game);
    assertThat(missing()).containsExactly("ALT_COLOR");
    service.copyAsset(game, "ALT_COLOR");
    verify(altColorService).installPacFile(game, pac, true);

    // the one of the table is converted by the user
    write(new File(game.getGameFolder(), "vni/tz_94h/pin2dmd.pac"), "pac");
    assertThat(missing()).isEmpty();
  }

  @Test
  void sharedPinMameFiles_notReportedWithoutPinmameFolder() throws IOException {
    new File(game.getGameFolder(), "pinmame").delete();
    write(new File(mame, "roms/tz_94h.zip"), "rom");
    write(new File(mame, "nvram/tz_94h.nv"), "nv");
    write(new File(mame, "altsound/tz_94h/altsound.csv"), "csv");

    assertThat(missing()).containsExactly("ALT_SOUND");
  }

  @Test
  void sharedPinMameFiles_notReportedIfTheCopyIsDisabled() throws IOException {
    write(new File(mame, "roms/tz_94h.zip"), "rom");
    assertThat(missing()).containsExactly("ROM");

    serverSettings.setCopySharedRomFiles(false);
    assertThat(missing()).isEmpty();

    // the plugin does not read the shared folder anymore
    new File(game.getGameFolder(), "pinmame/roms").mkdirs();
    assertThat(missing()).containsExactly("ROM");
  }

  @Test
  void existingFiles_areNeverReplaced() throws IOException {
    write(new File(mame, "nvram/tz_94h.nv"), "old");
    File nvram = write(new File(game.getGameFolder(), "pinmame/nvram/tz_94h.nv"), "new");

    service.copyAsset(game, "NVRAM");

    assertThat(missing()).isEmpty();
    assertThat(nvram).hasContent("new");
    verify(highscoreService, never()).scanScore(any(), any());
  }

  @Test
  void pupPack_copiedNextToTheTable() throws IOException {
    File pack = new File(root, "PUPVideos/tz_94h");
    write(new File(pack, "screens.pup"), "screens");
    PupPack pupPack = mock(PupPack.class);
    when(pupPack.getPupPackFolder()).thenReturn(pack);
    when(pupPacksService.getPupPackCached(game)).thenReturn(pupPack);
    when(pupPacksService.isPupPackUnused(game)).thenReturn(true);

    assertThat(service.getMissingAssetTypes(game)).containsExactly(LegacyAssetType.PUP_PACK);
    copyAll();

    assertThat(new File(game.getGameFolder(), "pupvideos/tz_94h/screens.pup")).hasContent("screens");
    assertThat(new File(game.getGameFolder(), "pupvideos/tz_94h" + LegacyAssetsService.TEMP_SUFFIX)).doesNotExist();
  }

  @Test
  void media_onlyForScreensWithoutMedia() throws IOException {
    write(new File(media, "VPX 10.8/PlayField/TZ 1.mp4"), "video");
    write(new File(media, "VPX 10.8/PlayField/TZ 101.mp4"), "video 2");
    write(new File(media, "VPX 10.8/Wheel/TZ 1.png"), "old wheel");
    write(new File(media, "VPX 10.9/Wheel/TZ 2.png"), "wheel");

    assertThat(missing()).containsExactly("MEDIA:PlayField");
    copyAll();

    assertThat(new File(media, "VPX 10.9/PlayField/TZ 2.mp4")).hasContent("video");
    assertThat(new File(media, "VPX 10.9/PlayField/TZ 201.mp4")).hasContent("video 2");
    assertThat(new File(media, "VPX 10.9/Wheel/TZ 2.png")).hasContent("wheel");
    assertThat(missing()).isEmpty();
  }

  @Test
  void media_otherTablesAreNotUsed() throws IOException {
    write(new File(media, "VPX 10.8/PlayField/TZ 1.mp4"), "video");
    original.setGameFileName("Twilight Zone Mod.vpx");
    assertThat(missing()).isEmpty();
  }

  @Test
  void media_originalFoundByVpsVersion() throws IOException {
    write(new File(media, "VPX 10.8/PlayField/TZ 1.mp4"), "video");
    original.setGameFileName("Twilight Zone Mod.vpx");
    for (Game g : List.of(original, game)) {
      g.setExtTableId("table");
      g.setExtTableVersionId("version");
    }
    assertThat(missing()).containsExactly("MEDIA:PlayField");
  }

  @Test
  void music_keepsSubfolders() throws IOException {
    File music = new File(source.getInstallationFolder(), "Music");
    File file = write(new File(music, "TZ/intro.mp3"), "music");
    game.setAssets("TZ/intro.mp3");
    doReturn(music).when(folderLookupService).getMusicFolder(source);
    doReturn(List.of(new File(game.getGameFolder(), "music"))).when(folderLookupService).getMusicFolders(game);
    when(musicService.getMp3Files(game, music)).thenReturn(List.of(file));

    assertThat(missing()).containsExactly("MUSIC");
    copyAll();

    assertThat(new File(game.getGameFolder(), "music/TZ/intro.mp3")).hasContent("music");
    assertThat(missing()).isEmpty();
  }

  @Test
  void onlyVpx109TablesWithOwnFolder() throws IOException {
    write(new File(mame, "altsound/tz_94h/altsound.csv"), "csv");
    original.setRom("tz_94h");
    assertThat(service.getMissingAssets(original)).isEmpty();

    Game shared = game(3, target, "Twilight Zone.vpx");
    shared.setRom("tz_94h");
    assertThat(service.getMissingAssets(shared)).isEmpty();
  }

  @Test
  void copyAsset_unknownIdCopiesNothing() throws IOException {
    service.copyAsset(game, "../ROM");
    verify(gameLifecycleService, never()).notifyGameAssetsChanged(eq(2), any(), any());
  }
}
