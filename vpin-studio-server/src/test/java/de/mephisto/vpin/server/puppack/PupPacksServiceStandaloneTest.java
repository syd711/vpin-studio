package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxPluginFolders;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static de.mephisto.vpin.server.VPinStudioServer.Features;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * PUP packs in Standalone mode, without a PinUP Player installation (issue #1141).
 */
@ExtendWith(MockitoExtension.class)
public class PupPacksServiceStandaloneTest {

  @Mock private SystemService systemService;
  @Mock private FrontendService frontendService;
  @Mock private JobService jobService;
  @Mock private GameLifecycleService gameLifecycleService;
  @Mock private EmulatorService emulatorService;
  @Mock private VpxSettingsService vpxSettingsService;
  @Mock private FolderLookupService folderLookupService;

  @InjectMocks
  private PupPacksService pupPacksService;

  @TempDir
  File root;

  private final GameEmulator emulator = mock(GameEmulator.class);
  private final Game game = mock(Game.class);
  private boolean standalone;
  private boolean pupPacks;

  @BeforeEach
  void setUp() {
    standalone = Features.IS_STANDALONE;
    pupPacks = Features.PUPPACKS_ENABLED;
    Features.IS_STANDALONE = true;
    Features.PUPPACKS_ENABLED = true;
    lenient().when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));
    lenient().when(vpxSettingsService.getPluginFolders(any())).thenReturn(VpxPluginFolders.NONE);
    lenient().when(game.getId()).thenReturn(1);
    lenient().when(game.getEmulator()).thenReturn(emulator);
    lenient().when(game.getRom()).thenReturn("cftbl_l4");
    lenient().when(game.getGameFileName()).thenReturn("Creature.vpx");
  }

  @AfterEach
  void tearDown() {
    Features.IS_STANDALONE = standalone;
    Features.PUPPACKS_ENABLED = pupPacks;
  }

  @Test
  void install_intoThePupFolderOfTheIni() throws Exception {
    File pupFolder = new File(root, "Visual Pinball");
    pupFolder.mkdirs();
    setPupFolder(pupFolder);

    UploadDescriptor descriptor = install(null);

    assertThat(descriptor.getError()).isNull();
    File pack = new File(pupFolder, "pupvideos/cftbl_l4");
    assertThat(new File(pack, "screens.pup")).exists();
    assertThat(pupPacksService.getPupPack(game).getPupPackFolder()).isEqualTo(pack);
  }

  @Test
  void install_nextToTheTableWithoutSharedFolder() throws Exception {
    File tablePupVideos = new File(root, "Tables/Creature/pupvideos");
    File pack = new File(tablePupVideos, "cftbl_l4");
    lenient().when(folderLookupService.getTablePupPackFolder(game)).thenAnswer(i -> pack.isDirectory() ? pack : null);
    assertThat(pupPacksService.hasPupPack(game)).isFalse();

    UploadDescriptor descriptor = install(tablePupVideos);

    assertThat(descriptor.getError()).isNull();
    assertThat(new File(pack, "Backglass/intro.mp4")).exists();
    assertThat(pupPacksService.getPupPack(game).getPupPackFolder()).isEqualTo(pack);

    // it belongs to this table only
    Game other = mock(Game.class);
    lenient().when(other.getRom()).thenReturn("cftbl_l4");
    lenient().when(other.getGameFileName()).thenReturn("Other.vpx");
    assertThat(pupPacksService.hasPupPack(other)).isFalse();

    assertThat(pupPacksService.delete(game)).isTrue();
    assertThat(pack).doesNotExist();
    assertThat(pupPacksService.hasPupPack(game)).isFalse();
  }

  @Test
  void install_withoutAnyFolderIsAnError() throws Exception {
    assertThat(install(null).getError()).contains("PUPFolder");
  }

  @Test
  void install_missingPupFolderIsAnError() throws Exception {
    setPupFolder(new File(root, "missing"));
    assertThat(install(null).getError()).contains("missing");
    assertThat(new File(root, "missing")).doesNotExist();
  }

  @Test
  void pupVideosFolder_ofThePinUPPlayer() {
    File pinup = new File(root, "PinUPSystem");
    lenient().when(systemService.getPinupInstallationFolder()).thenReturn(pinup);
    assertThat(pupPacksService.getPupVideosFolder(emulator)).isNull();

    File pupVideos = new File(pinup, "PUPVideos");
    pupVideos.mkdirs();
    assertThat(pupPacksService.getPupVideosFolder(emulator)).isEqualTo(pupVideos);
  }

  /**
   * VPX and Future Pinball have packs with the same name, each uses the one of its own player.
   */
  @Test
  void futurePinball_usesThePinUPPlayerFolder() throws Exception {
    File pinup = new File(root, "PinUPSystem");
    File playerFolder = new File(pinup, "PUPVideos");
    playerFolder.mkdirs();
    File pupFolder = new File(root, "Visual Pinball");
    pupFolder.mkdirs();
    setPupFolder(pupFolder);
    lenient().when(systemService.getPinupInstallationFolder()).thenReturn(pinup);

    GameEmulator fp = mock(GameEmulator.class);
    lenient().when(fp.getType()).thenReturn(EmulatorType.FuturePinball);
    lenient().when(emulatorService.getGameEmulators()).thenReturn(List.of(emulator, fp));
    Game fpGame = mock(Game.class);
    lenient().when(fpGame.getEmulator()).thenReturn(fp);
    lenient().when(fpGame.getRom()).thenReturn("cftbl_l4");
    lenient().when(fpGame.getGameFileName()).thenReturn("Creature.fpt");

    assertThat(install(null).getError()).isNull();
    assertThat(pupPacksService.hasPupPack(fpGame)).isFalse();

    assertThat(install(null, fpGame).getError()).isNull();
    File vpxPack = new File(pupFolder, "pupvideos/cftbl_l4");
    File fpPack = new File(playerFolder, "cftbl_l4");
    assertThat(pupPacksService.getPupPack(game).getPupPackFolder()).isEqualTo(vpxPack);
    assertThat(pupPacksService.getPupPack(fpGame).getPupPackFolder()).isEqualTo(fpPack);

    pupPacksService.clearCache();
    assertThat(pupPacksService.getPupPack(game).getPupPackFolder()).isEqualTo(vpxPack);
    assertThat(pupPacksService.getPupPack(fpGame).getPupPackFolder()).isEqualTo(fpPack);

    assertThat(pupPacksService.delete(fpGame)).isTrue();
    assertThat(vpxPack).exists();
    assertThat(pupPacksService.hasPupPack(game)).isTrue();
    assertThat(pupPacksService.hasPupPack(fpGame)).isFalse();
  }

  @Test
  void futurePinball_withoutPinUPPlayerIsAnError() throws Exception {
    GameEmulator fp = mock(GameEmulator.class);
    lenient().when(fp.getType()).thenReturn(EmulatorType.FuturePinball);
    lenient().when(game.getEmulator()).thenReturn(fp);
    assertThat(install(null).getError()).contains("PinUP Player");
  }

  private void setPupFolder(File folder) {
    lenient().when(vpxSettingsService.getPluginFolders(any())).thenReturn(new VpxPluginFolders(null, null, null, null, folder, null, List.of()));
  }

  private UploadDescriptor install(File tablePupVideosFolder) throws Exception {
    return install(tablePupVideosFolder, game);
  }

  private UploadDescriptor install(File tablePupVideosFolder, Game game) throws Exception {
    File zip = new File(root, "cftbl_l4.zip");
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
      for (String name : new String[]{"cftbl_l4/screens.pup", "cftbl_l4/Backglass/intro.mp4"}) {
        out.putNextEntry(new ZipEntry(name));
        out.write(name.getBytes());
        out.closeEntry();
      }
    }
    UploaderAnalysis analysis = new UploaderAnalysis(true, zip);
    analysis.analyze();
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setTempFilename(zip.getAbsolutePath());
    pupPacksService.installPupPack(descriptor, analysis, false, game, tablePupVideosFolder);
    return descriptor;
  }
}
