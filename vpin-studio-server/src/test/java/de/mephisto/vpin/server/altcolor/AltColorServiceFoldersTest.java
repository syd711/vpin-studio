package de.mephisto.vpin.server.altcolor;

import de.mephisto.vpin.restclient.altcolor.AltColor;
import de.mephisto.vpin.restclient.altcolor.AltColorTypes;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * VPX 10.8.1 keeps Serum files in serum/&lt;rom&gt; and VNI/PAL files in vni/&lt;rom&gt; next to the table.
 */
@ExtendWith(MockitoExtension.class)
public class AltColorServiceFoldersTest {

  @Mock
  private VPinMameService vPinMameService;
  @Mock
  private DOFLinxService dofLinxService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @Mock
  private FolderLookupService folderLookupService;

  @InjectMocks
  private AltColorService altColorService;

  @TempDir
  Path tempDir;

  private File serumFolder;
  private File vniFolder;
  private Game game;

  @BeforeEach
  void setup() {
    serumFolder = tempDir.resolve("serum/twst_405").toFile();
    vniFolder = tempDir.resolve("vni/twst_405").toFile();

    game = mock(Game.class);
    when(game.getEmulator()).thenReturn(mock(GameEmulator.class));
    when(game.getRom()).thenReturn("twst_405");
    when(folderLookupService.getAltColorFolders(game, "twst_405")).thenReturn(List.of(serumFolder, vniFolder));
  }

  @Test
  void colorizationOfBothFoldersIsListed() throws Exception {
    create(serumFolder, "twst_405.cRZ");
    create(vniFolder, "pin2dmd.pal");
    create(vniFolder, "pin2dmd.vni");

    AltColor altColor = altColorService.getAltColor(game);

    assertThat(altColor.isAvailable()).isTrue();
    assertThat(altColor.getFiles()).containsExactlyInAnyOrder("twst_405.cRZ", "pin2dmd.pal", "pin2dmd.vni");
  }

  @Test
  void colorizationOfOneFolderIsListed() throws Exception {
    create(serumFolder, "twst_405.cRZ");

    AltColor altColor = altColorService.getAltColor(game);

    assertThat(altColor.isAvailable()).isTrue();
    assertThat(altColor.getFiles()).containsExactly("twst_405.cRZ");
    assertThat(altColorService.getAltColorFolder(game)).isEqualTo(serumFolder);
  }

  @Test
  void installedFilesGoToTheFolderVpxReadsThemFrom() throws Exception {
    when(folderLookupService.getSerumInstallFolder(game, "twst_405")).thenReturn(serumFolder);
    when(folderLookupService.getVniInstallFolder(game, "twst_405")).thenReturn(vniFolder);
    File download = tempDir.resolve("twst_405.cRZ").toFile();
    Files.writeString(download.toPath(), "serum");

    altColorService.installAltColorFromFile(game, download);

    assertThat(new File(serumFolder, "twst_405.cRZ")).exists();
    assertThat(vniFolder).doesNotExist();

    File pal = tempDir.resolve("colors.pal").toFile();
    Files.writeString(pal.toPath(), "pal");

    altColorService.installAltColorFromFile(game, pal);

    assertThat(new File(vniFolder, "pin2dmd.pal")).exists();
    assertThat(new File(serumFolder, "pin2dmd.pal")).doesNotExist();
    // the PAL file replaces the Serum colorization
    assertThat(new File(serumFolder, "twst_405.cRZ")).doesNotExist();
    assertThat(new File(serumFolder, "backups").list()).hasSize(1).allMatch(name -> name.startsWith("twst_405[") && name.endsWith("].cRZ"));
  }

  @Test
  void serumWinsOverThePin2dmdFiles() throws Exception {
    create(serumFolder, "twst_405.cROMc");
    create(vniFolder, "pin2dmd.pal");
    create(vniFolder, "pin2dmd.vni");

    AltColor altColor = altColorService.getAltColor(game);

    assertThat(altColor.getAltColorType()).isEqualTo(AltColorTypes.cROMc);
  }

  @Test
  void palWinsOverPacOnlyWithTheVpxPlugins() throws Exception {
    create(vniFolder, "pin2dmd.pac");
    create(vniFolder, "pin2dmd.pal");
    create(vniFolder, "pin2dmd.vni");
    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.pac);

    when(folderLookupService.isColorizationPluginUsed(game)).thenReturn(true);
    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.pal);
  }

  @Test
  void palOfTheTableWinsOverPacOfTheSharedFolder() throws Exception {
    File shared = tempDir.resolve("altcolor/twst_405").toFile();
    create(shared, "pin2dmd.pac");
    create(vniFolder, "pin2dmd.pal");
    when(folderLookupService.getAltColorFolders(game, "twst_405")).thenReturn(List.of(shared, vniFolder));
    when(folderLookupService.isColorizationPluginUsed(game)).thenReturn(true);

    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.pal);
  }

  @Test
  void pacWithoutPalIsStillPacWithTheVpxPlugins() throws Exception {
    create(vniFolder, "pin2dmd.pac");
    create(vniFolder, "pin2dmd.vni");

    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.pac);
  }

  @Test
  void serumFileReplacesThePin2dmdFiles() throws Exception {
    when(folderLookupService.getSerumInstallFolder(game, "twst_405")).thenReturn(serumFolder);
    when(folderLookupService.getVniInstallFolder(game, "twst_405")).thenReturn(vniFolder);
    create(vniFolder, "pin2dmd.pal");
    create(vniFolder, "pin2dmd.vni");
    File download = tempDir.resolve("twst_405.cROMc").toFile();
    Files.writeString(download.toPath(), "serum");

    altColorService.installAltColorFromFile(game, download);

    assertThat(serumFolder.list()).containsExactly("twst_405.cROMc");
    assertThat(vniFolder.list()).containsExactly("backups");
    assertThat(new File(vniFolder, "backups").list()).hasSize(2);
    AltColor altColor = altColorService.getAltColor(game);
    assertThat(altColor.getFiles()).containsExactly("twst_405.cROMc");
    assertThat(altColor.getBackedUpFiles()).hasSize(2);
  }

  @Test
  void deleteRemovesTheFilesOfBothFolders() throws Exception {
    create(serumFolder, "twst_405.cRZ");
    create(vniFolder, "pin2dmd.vni");
    when(game.getId()).thenReturn(1);

    assertThat(altColorService.delete(game)).isTrue();

    assertThat(serumFolder.listFiles()).isEmpty();
    assertThat(vniFolder.listFiles()).isEmpty();
  }

  @Test
  void cloneCopiesBothFoldersAndTheBackups() throws Exception {
    create(serumFolder, "twst_405.cRZ");
    create(vniFolder, "pin2dmd.pal");
    create(vniFolder, "pin2dmd.vni");
    create(new File(vniFolder, "backups"), "pin2dmd[2026-01-01-10-00-00].pal");

    File targetSerumFolder = tempDir.resolve("clone/serum/twst_405").toFile();
    File targetVniFolder = tempDir.resolve("clone/vni/twst_405").toFile();
    Game clone = mock(Game.class);
    when(clone.getEmulator()).thenReturn(mock(GameEmulator.class));
    when(clone.getRom()).thenReturn("twst_405");
    when(folderLookupService.getAltColorFolders(clone, "twst_405")).thenReturn(List.of(targetSerumFolder, targetVniFolder));
    when(folderLookupService.getSerumInstallFolder(clone, "twst_405")).thenReturn(targetSerumFolder);
    when(folderLookupService.getVniInstallFolder(clone, "twst_405")).thenReturn(targetVniFolder);

    altColorService.copyAltColor(game, clone);

    assertThat(targetSerumFolder.list()).containsExactly("twst_405.cRZ");
    assertThat(targetVniFolder.list()).containsExactlyInAnyOrder("pin2dmd.pal", "pin2dmd.vni", "backups");
    assertThat(new File(targetVniFolder, "backups").list()).containsExactly("pin2dmd[2026-01-01-10-00-00].pal");
    // the original stays untouched
    assertThat(serumFolder.list()).containsExactly("twst_405.cRZ");
  }

  private void create(File folder, String name) throws Exception {
    folder.mkdirs();
    new File(folder, name).createNewFile();
  }

  @Test
  void aliasTableIsInstalledToTheFolderOfTheAlias() throws Exception {
    File aliasFolder = tempDir.resolve("serum/twst_alias").toFile();
    create(serumFolder, "twst_405.cROMc");
    when(game.getRomAlias()).thenReturn("twst_alias");
    when(folderLookupService.getAltColorFolders(game, "twst_alias")).thenReturn(List.of(aliasFolder));
    when(folderLookupService.isColorizationPluginUsed(game)).thenReturn(true);
    when(folderLookupService.getSerumInstallFolder(game, "twst_alias")).thenReturn(aliasFolder);
    when(folderLookupService.getVniInstallFolder(game, "twst_alias")).thenReturn(tempDir.resolve("vni/twst_alias").toFile());
    File download = tempDir.resolve("colors.CROMC").toFile();
    Files.writeString(download.toPath(), "serum");

    altColorService.installAltColorFromFile(game, download);

    assertThat(new File(aliasFolder, "twst_alias.cROMc")).exists();
    assertThat(new File(serumFolder, "twst_405.cROMc")).exists();
  }

  @Test
  void sharedBackupIsRestoredNextToTheTable() throws Exception {
    File shared = tempDir.resolve("altcolor/twst_405").toFile();
    create(new File(shared, "backups"), "pin2dmd[2026-01-01-10-00-00].pal");
    when(folderLookupService.getAltColorFolders(game, "twst_405")).thenReturn(List.of(serumFolder, vniFolder, shared));
    when(folderLookupService.getSerumInstallFolder(game, "twst_405")).thenReturn(serumFolder);
    when(folderLookupService.getVniInstallFolder(game, "twst_405")).thenReturn(vniFolder);

    assertThat(altColorService.restore(game, "pin2dmd[2026-01-01-10-00-00].pal")).isTrue();
    assertThat(new File(vniFolder, "pin2dmd.pal")).exists();

    assertThat(altColorService.restore(game, "other[2026-01-01-10-00-00].pal")).isFalse();
    assertThat(altColorService.deleteBackup(game, "pin2dmd[2026-01-01-10-00-00].pal")).isTrue();
    assertThat(new File(shared, "backups").list()).isEmpty();
  }

  @Test
  void suffixesAreCaseInsensitive() throws Exception {
    create(vniFolder, "PIN2DMD.PAL");
    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.pal);
    create(serumFolder, "twst_405.crz");
    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.serum);
  }
}
