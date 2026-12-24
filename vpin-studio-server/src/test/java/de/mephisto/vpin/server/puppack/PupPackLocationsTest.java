package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.restclient.puppacks.PupPackLocation;
import de.mephisto.vpin.restclient.puppacks.PupPackLocation.Type;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxPluginFolders;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

import static de.mephisto.vpin.server.VPinStudioServer.Features;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;

/**
 * Which PUP pack folder is played: the one next to the table, the PUPFolder of the VPinballX.ini or the PinUP Player one.
 */
@ExtendWith(MockitoExtension.class)
public class PupPackLocationsTest {

  @Mock private SystemService systemService;
  @Mock private VpxSettingsService vpxSettingsService;
  @Mock private FolderLookupService folderLookupService;
  @Mock private GameEmulator emulator;
  @Mock private Game game;

  @InjectMocks
  private PupPacksService pupPacksService;

  @TempDir
  File root;

  private File pinup;
  private File tablePack;
  private File pinupPack;

  @BeforeEach
  void setUp() {
    pinup = new File(root, "PinUPSystem");
    tablePack = new File(root, "Tables/Apollo 13/pupvideos/apollo13");
    pinupPack = new File(pinup, "PUPVideos/apollo13");
    lenient().when(systemService.getPinupInstallationFolder()).thenReturn(pinup);
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    lenient().when(game.getEmulator()).thenReturn(emulator);
    lenient().when(game.isVpxGame()).thenReturn(true);
    lenient().when(game.getRom()).thenReturn("Apollo13");
    lenient().when(game.getGameFile()).thenReturn(new File(root, "Tables/Apollo 13/Apollo 13.vpx"));
    lenient().when(game.getEffectiveIniFile()).thenReturn(new File(root, "Tables/Apollo 13/Apollo 13.ini"));
    setPlugin(true, pinup);
  }

  /**
   * PinUP Popper: the pack next to the table is shown if the plugin plays it, the PinUP Player only knows the shared one
   */
  @Test
  void shownPack_isTheOneOfTheTableWithThePlugin() throws Exception {
    boolean standalone = Features.IS_STANDALONE;
    try {
      Features.IS_STANDALONE = false;
      mkdirs(tablePack);
      Files.writeString(new File(tablePack, "screens.pup").toPath(), "ScreenNum,ScreenDes\n");
      Files.createDirectories(new File(tablePack, "Attract").toPath());
      Files.writeString(new File(tablePack, "Attract/a.mp4").toPath(), "x");
      lenient().when(game.getGameFileName()).thenReturn("Apollo 13\\Apollo 13.vpx");
      lenient().when(folderLookupService.getTablePupPackFolder(game)).thenReturn(tablePack);

      PupPack pupPack = pupPacksService.getPupPackCached(game);
      assertThat(pupPack).isNotNull();
      assertThat(pupPack.getPupPackFolder()).isEqualTo(tablePack);
      assertThat(pupPacksService.isPupPackUnused(game)).isFalse();

      setPlugin(false, null);
      assertThat(pupPacksService.getPupPackCached(game)).isNull();
    }
    finally {
      Features.IS_STANDALONE = standalone;
    }
  }

  @Test
  void sharedPack_unusedWithoutPupFolder() throws Exception {
    mkdirs(pinupPack);
    Files.createDirectories(new File(pinupPack, "Attract").toPath());
    Files.writeString(new File(pinupPack, "Attract/a.mp4").toPath(), "x");
    lenient().when(game.getGameFileName()).thenReturn("Apollo 13\\Apollo 13.vpx");
    pupPacksService.loadPupPack(pinupPack);
    assertThat(pupPacksService.getPupPackCached(game)).isNotNull();

    assertThat(pupPacksService.isPupPackUnused(game)).isFalse();
    setPlugin(true, null);
    assertThat(pupPacksService.isPupPackUnused(game)).isTrue();
    // the pack next to the table is used, also in the pinmame subfolder
    mkdirs(new File(root, "Tables/Apollo 13/pupvideos/pinmame/apollo13"));
    assertThat(pupPacksService.isPupPackUnused(game)).isFalse();
    setPlugin(false, null);
    assertThat(pupPacksService.isPupPackUnused(game)).isFalse();
  }

  @Test
  void plugin_prefersTheTableFolder() {
    mkdirs(tablePack, pinupPack);
    assertLocations(tablePack, tuple(Type.TABLE, true, true), tuple(Type.PINUP, false, false));
    // PinUP Popper: the Studio shows the shared pack
    assertLocations(pinupPack, tuple(Type.TABLE, false, true), tuple(Type.PINUP, true, false));
  }

  @Test
  void plugin_fallsBackToThePupFolder() {
    mkdirs(pinupPack);
    assertLocations(pinupPack, tuple(Type.PINUP, true, true));
  }

  @Test
  void plugin_doesNotKnowThePinupFolderWithoutPupFolder() {
    setPlugin(true, null);
    mkdirs(pinupPack);
    assertLocations(pinupPack, tuple(Type.PINUP, true, false));
  }

  @Test
  void plugin_otherPupFolder() {
    File other = new File(root, "other");
    File otherPack = new File(other, "pupvideos/pinmame/apollo13");
    setPlugin(true, other);
    mkdirs(otherPack, pinupPack);
    assertLocations(pinupPack, tuple(Type.PUP_FOLDER, false, true), tuple(Type.PINUP, true, false));
  }

  @Test
  void plugin_pupFolderIsAPinupInstallationUnknownToTheServer() throws Exception {
    lenient().when(systemService.getPinupInstallationFolder()).thenReturn(null);
    mkdirs(pinupPack);
    Files.createFile(new File(pinup, "PinUpPlayer.exe").toPath());
    assertLocations(pinupPack, tuple(Type.PINUP, true, true));
  }

  @Test
  void pinupPlayer_onlyUsesItsOwnFolder() {
    setPlugin(false, null);
    mkdirs(tablePack, pinupPack);
    assertLocations(tablePack, tuple(Type.TABLE, true, false), tuple(Type.PINUP, false, true));
  }

  @Test
  void pluginUsed_byVersionAndTableIni() throws Exception {
    assertThat(pupPacksService.isVpxPupPluginUsed(game)).isTrue();

    mkdirs(tablePack);
    File tableIni = new File(root, "Tables/Apollo 13/Apollo 13.ini");
    Files.writeString(tableIni.toPath(), "[Plugin.PUP]\nEnable =\n");
    assertThat(pupPacksService.isVpxPupPluginUsed(game)).isTrue();
    Files.writeString(tableIni.toPath(), "[Plugin.PUP]\nEnable = 0\n");
    assertThat(pupPacksService.isVpxPupPluginUsed(game)).isFalse();
    Files.delete(tableIni.toPath());

    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.8.0");
    assertThat(pupPacksService.isVpxPupPluginUsed(game)).isFalse();
  }

  @Test
  void disable_onlyWithPinupPlayer() {
    boolean standalone = Features.IS_STANDALONE;
    try {
      Features.IS_STANDALONE = false;
      assertThat(pupPacksService.isDisableSupported(game)).isFalse();
      setPlugin(false, null);
      assertThat(pupPacksService.isDisableSupported(game)).isTrue();
      Features.IS_STANDALONE = true;
      assertThat(pupPacksService.isDisableSupported(game)).isFalse();
    }
    finally {
      Features.IS_STANDALONE = standalone;
    }
  }

  private void setPlugin(boolean enabled, File pupFolder) {
    lenient().when(vpxSettingsService.isPluginEnabled(any(), eq("PUP"))).thenReturn(enabled);
    lenient().when(vpxSettingsService.getPluginFolders(any())).thenReturn(new VpxPluginFolders(null, null, null, null, pupFolder, null, List.of()));
  }

  private static void mkdirs(File... folders) {
    for (File folder : folders) {
      assertThat(folder.mkdirs()).isTrue();
    }
  }

  private void assertLocations(File shown, org.assertj.core.groups.Tuple... expected) {
    assertThat(pupPacksService.getPupPackLocations(game, new PupPack(shown)))
        .extracting(PupPackLocation::getType, PupPackLocation::isShown, PupPackLocation::isUsed)
        .containsExactly(expected);
  }
}
