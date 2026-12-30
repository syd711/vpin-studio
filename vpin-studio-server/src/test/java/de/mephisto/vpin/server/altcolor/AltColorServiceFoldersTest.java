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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
  @Mock
  private SerumConverterService serumConverterService;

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
    lenient().when(game.getEmulator()).thenReturn(mock(GameEmulator.class));
    lenient().when(game.getRom()).thenReturn("twst_405");
    lenient().when(folderLookupService.getAltColorFolders(game, "twst_405")).thenReturn(List.of(serumFolder, vniFolder));
  }

  @Test
  void serumV1_isReadFromTheFileThePluginLoads() throws Exception {
    assertThat(altColorService.isSerumV1(game)).isFalse();

    // the plugin only loads <rom>.cROMc
    Files.createDirectories(serumFolder.toPath());
    Files.write(serumFolder.toPath().resolve("other.cROMc"), CROMcFileTest.cROMc(5, 1));
    assertThat(altColorService.isSerumV1(game)).isFalse();

    Files.createDirectories(vniFolder.toPath());
    Files.write(vniFolder.toPath().resolve("TWST_405.cromc"), CROMcFileTest.cROMc(5, 1));
    assertThat(altColorService.isSerumV1(game)).isTrue();

    // the first folder wins
    Files.write(serumFolder.toPath().resolve("twst_405.cROMc"), CROMcFileTest.cROMc(5, 2));
    assertThat(altColorService.isSerumV1(game)).isFalse();
  }

  @Test
  void uploadedCRZFileIsConvertedForTheSerumPlugin() throws Exception {
    when(folderLookupService.isSerumPluginUsed(game)).thenReturn(true);
    when(folderLookupService.isColorizationPluginUsed(game)).thenReturn(true);
    when(folderLookupService.getSerumInstallFolder(game, "twst_405")).thenReturn(serumFolder);
    when(folderLookupService.getVniInstallFolder(game, "twst_405")).thenReturn(vniFolder);
    when(serumConverterService.isSupported()).thenReturn(true);
    File download = Files.write(tempDir.resolve("colors.cRZ"), CRZFileTest.cRZ(16)).toFile();

    // a failed conversion must not fail the upload
    File crz = new File(serumFolder, "twst_405.cRZ");
    File cROMc = new File(serumFolder, "twst_405.cROMc");
    doThrow(new IOException("offline")).when(serumConverterService).convert(crz, cROMc);
    assertThat(altColorService.installAltColorFromFile(game, download).getError()).isNull();
    assertThat(crz).exists();
    assertThat(altColorService.isSerumFileConvertible(game)).isTrue();
    verify(serumConverterService).convert(crz, cROMc);

    // Serum v1 is not converted
    Files.write(crz.toPath(), CRZFileTest.cRZ(13));
    assertThat(altColorService.isSerumFileConvertible(game)).isFalse();
    altColorService.convertInstalledSerumFile(game);
    verify(serumConverterService).convert(crz, cROMc);

    // an existing .cROMc file is not replaced
    Files.write(crz.toPath(), CRZFileTest.cRZ(16));
    create(serumFolder, "twst_405.cROMc");
    assertThat(altColorService.isSerumFileConvertible(game)).isFalse();
    assertThatThrownBy(() -> altColorService.convertSerumFile(game)).isInstanceOf(IOException.class);
    verify(serumConverterService).convert(crz, cROMc);
  }

  @Test
  void cRZFileIsNotConvertedWithoutTheSerumPlugin() throws Exception {
    Files.createDirectories(serumFolder.toPath());
    Files.write(serumFolder.toPath().resolve("twst_405.cRZ"), CRZFileTest.cRZ(16));
    altColorService.convertInstalledSerumFile(game);
    assertThatThrownBy(() -> altColorService.convertSerumFile(game)).isInstanceOf(IOException.class);
    verify(serumConverterService, never()).convert(any(), any());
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

    when(folderLookupService.isVniPluginUsed(game)).thenReturn(true);
    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.pal);
  }

  @Test
  void palOfTheTableWinsOverPacOfTheSharedFolder() throws Exception {
    File shared = tempDir.resolve("altcolor/twst_405").toFile();
    create(shared, "pin2dmd.pac");
    create(vniFolder, "pin2dmd.pal");
    when(folderLookupService.getAltColorFolders(game, "twst_405")).thenReturn(List.of(shared, vniFolder));
    when(folderLookupService.isVniPluginUsed(game)).thenReturn(true);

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
  void deleteWithoutColorizationIsNoFailure() {
    assertThat(altColorService.delete(game)).isTrue();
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

  private void useVniPlugin() {
    when(folderLookupService.isVniPluginUsed(game)).thenReturn(true);
    when(game.getGameFolder()).thenReturn(tempDir.toFile());
    when(folderLookupService.getVniInstallFolder(game, "twst_405")).thenReturn(vniFolder);
    lenient().when(folderLookupService.getSerumInstallFolder(game, "twst_405")).thenReturn(serumFolder);
  }

  private static File writePac(File file) throws Exception {
    file.getParentFile().mkdirs();
    return Files.write(file.toPath(), PacFileTest.create(1, PacFile.KEY, PacFileTest.PAL, PacFileTest.VNI)).toFile();
  }

  private void assertConverted() {
    assertThat(new File(vniFolder, "pin2dmd.pal")).hasBinaryContent(PacFileTest.PAL);
    assertThat(new File(vniFolder, "pin2dmd.vni")).hasBinaryContent(PacFileTest.VNI);
    assertThat(vniFolder.list()).doesNotContain("pin2dmd.pac");
    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.pal);
  }

  @Test
  void uploadedPacFileIsConvertedForTheVniPlugin() throws Exception {
    useVniPlugin();
    create(serumFolder, "twst_405.cRZ");
    create(vniFolder, "twst_405.pal");

    altColorService.installAltColorFromFile(game, writePac(tempDir.resolve("download/colors.PAC").toFile()));

    assertConverted();
    // the plugin would prefer the file with the name of the ROM
    assertThat(vniFolder.list()).containsExactlyInAnyOrder("pin2dmd.pal", "pin2dmd.vni", "backups");
    assertThat(new File(vniFolder, "backups").list()).hasSize(2).anyMatch(name -> name.endsWith(".pac"));
    assertThat(serumFolder.list()).containsExactly("backups");
  }

  @Test
  void damagedPacFileKeepsTheColorization() throws Exception {
    when(folderLookupService.isVniPluginUsed(game)).thenReturn(true);
    create(vniFolder, "pin2dmd.pal");
    File download = tempDir.resolve("colors.pac").toFile();
    Files.writeString(download.toPath(), "damaged");

    assertThat(altColorService.installAltColorFromFile(game, download).getError()).isNotEmpty();
    assertThat(vniFolder.list()).containsExactly("pin2dmd.pal");
  }

  @Test
  void pacFileIsKeptWithoutTheVniPlugin() throws Exception {
    when(folderLookupService.getVniInstallFolder(game, "twst_405")).thenReturn(vniFolder);
    when(folderLookupService.getSerumInstallFolder(game, "twst_405")).thenReturn(serumFolder);

    altColorService.installAltColorFromFile(game, writePac(tempDir.resolve("colors.pac").toFile()));

    assertThat(vniFolder.list()).containsExactly("pin2dmd.pac");
    assertThatThrownBy(() -> altColorService.convertPacFile(game)).isInstanceOf(IOException.class);
    assertThat(vniFolder.list()).containsExactly("pin2dmd.pac");
  }

  @Test
  void installedPacFileIsConverted() throws Exception {
    useVniPlugin();
    writePac(new File(vniFolder, "pin2dmd.pac"));

    altColorService.convertPacFile(game);

    assertConverted();
    String[] backups = new File(vniFolder, "backups").list();
    assertThat(backups).hasSize(1).allMatch(name -> name.endsWith(".pac"));

    // the backup is converted again
    Files.delete(new File(vniFolder, "pin2dmd.pal").toPath());
    assertThat(altColorService.restore(game, backups[0])).isTrue();
    assertConverted();
  }

  @Test
  void sharedPacFileIsNotTouched() throws Exception {
    File shared = tempDir.resolve("altcolor/twst_405").toFile();
    File pac = writePac(new File(shared, "pin2dmd.pac"));
    useVniPlugin();
    when(folderLookupService.getAltColorFolders(game, "twst_405")).thenReturn(List.of(serumFolder, vniFolder, shared));

    altColorService.convertPacFile(game);

    assertConverted();
    assertThat(pac).exists();
    assertThat(shared.list()).containsExactly("pin2dmd.pac");
  }

  @Test
  void copiedPacFileIsConvertedForTheVniPlugin() throws Exception {
    File shared = tempDir.resolve("altcolor/twst_405").toFile();
    writePac(new File(shared, "pin2dmd.pac"));
    useVniPlugin();
    Game original = mock(Game.class);
    when(original.getEmulator()).thenReturn(mock(GameEmulator.class));
    when(original.getRom()).thenReturn("original");
    when(folderLookupService.getAltColorFolders(original, "original")).thenReturn(List.of(shared));

    altColorService.copyAltColor(original, game);
    assertConverted();
    assertThat(shared.list()).containsExactly("pin2dmd.pac");

    // Serum wins, the .pac file was not used
    org.apache.commons.io.FileUtils.deleteDirectory(vniFolder);
    create(shared, "twst_405.cRZ");
    altColorService.copyAltColor(original, game);
    assertThat(serumFolder.list()).containsExactly("twst_405.cRZ");
    assertThat(vniFolder.list()).containsExactly("backups");
  }

  @Test
  void suffixesAreCaseInsensitive() throws Exception {
    create(vniFolder, "PIN2DMD.PAL");
    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.pal);
    create(serumFolder, "twst_405.crz");
    assertThat(altColorService.getAltColor(game).getAltColorType()).isEqualTo(AltColorTypes.serum);
  }
}
