package de.mephisto.vpin.server.dmd;

import de.mephisto.vpin.restclient.dmd.DMDPackage;
import de.mephisto.vpin.restclient.dmd.DMDPackageTypes;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import net.sf.sevenzipjbinding.SevenZip;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class DMDServiceTest {

  @Mock
  private VPinMameService vPinMameService;

  @Mock
  private DMDDeviceIniService dmdDeviceIniService;

  @InjectMocks
  private DMDService service;

  @TempDir
  Path tempDir;

  private Game buildGame(DMDPackageTypes type, String projectFolder) throws IOException {
    Game game = mock(Game.class);
    File vpxFile = tempDir.resolve("game.vpx").toFile();
    vpxFile.createNewFile();
    when(game.getGameFile()).thenReturn(vpxFile);
    when(game.getDMDType()).thenReturn(type);
    when(game.getDMDProjectFolder()).thenReturn(projectFolder);
    return game;
  }

  // ---- getDmdFolder ----

  @Test
  void getDmdFolder_returnsSubfolderNamedAfterProjectFolder() throws IOException {
    Game game = buildGame(DMDPackageTypes.UltraDMD, "MyDMD");

    File folder = service.getDmdFolder(game);

    assertThat(folder.getName()).isEqualTo("MyDMD");
    assertThat(folder.getParentFile()).isEqualTo(tempDir.toFile());
  }

  @Test
  void getDmdFolder_returnsNullForTablesFolderItself() throws IOException {
    assertThat(service.getDmdFolder(buildGame(DMDPackageTypes.FlexDMD, "."))).isNull();
    assertThat(service.getDmdFolder(buildGame(DMDPackageTypes.FlexDMD, ".\\"))).isNull();
    assertThat(service.getDmdFolder(buildGame(DMDPackageTypes.FlexDMD, ""))).isNull();
  }

  @Test
  void getDmdFolder_returnsNullForFolderOutsideTablesFolder() throws IOException {
    assertThat(service.getDmdFolder(buildGame(DMDPackageTypes.FlexDMD, ".."))).isNull();
    assertThat(service.getDmdFolder(buildGame(DMDPackageTypes.FlexDMD, "../Other"))).isNull();
  }

  @Test
  void delete_neverDeletesTablesFolder() throws IOException {
    Game game = buildGame(DMDPackageTypes.FlexDMD, ".");

    assertThat(service.delete(game)).isFalse();
    assertThat(tempDir.toFile()).exists();
    assertThat(tempDir.resolve("game.vpx").toFile()).exists();
  }

  // ---- getDMDPackage ----

  @Test
  void getDMDPackage_returnsNullForStandardType() {
    Game game = mock(Game.class);
    when(game.getDMDType()).thenReturn(DMDPackageTypes.Standard);

    assertThat(service.getDMDPackage(game)).isNull();
  }

  @Test
  void getDMDPackage_returnsNullWhenTypeIsNull() {
    Game game = mock(Game.class);
    when(game.getDMDType()).thenReturn(null);

    assertThat(service.getDMDPackage(game)).isNull();
  }

  @Test
  void getDMDPackage_returnsNullWhenProjectFolderIsBlank() {
    Game game = mock(Game.class);
    when(game.getDMDType()).thenReturn(DMDPackageTypes.UltraDMD);
    when(game.getDMDProjectFolder()).thenReturn(null);

    assertThat(service.getDMDPackage(game)).isNull();
  }

  @Test
  void getDMDPackage_addsValidationErrorWhenFolderMissing() throws IOException {
    Game game = buildGame(DMDPackageTypes.UltraDMD, "MissingFolder");

    DMDPackage pkg = service.getDMDPackage(game);

    assertThat(pkg).isNotNull();
    assertThat(pkg.getValidationStates()).isNotEmpty();
  }

  @Test
  void getDMDPackage_returnsPackageWithFilesForExistingFolder() throws IOException {
    Path dmdDir = tempDir.resolve("UltraDMD");
    Files.createDirectory(dmdDir);
    Files.writeString(dmdDir.resolve("serum.cRZ"), "data");

    Game game = buildGame(DMDPackageTypes.UltraDMD, "UltraDMD");

    DMDPackage pkg = service.getDMDPackage(game);

    assertThat(pkg).isNotNull();
    assertThat(pkg.getValidationStates()).isEmpty();
    assertThat(pkg.getFiles()).contains("serum.cRZ");
    assertThat(pkg.getSize()).isGreaterThan(0);
  }

  @Test
  void getDMDPackage_setsCorrectPackageType() throws IOException {
    Path dmdDir = tempDir.resolve("FlexDMD");
    Files.createDirectory(dmdDir);

    Game game = buildGame(DMDPackageTypes.FlexDMD, "FlexDMD");

    DMDPackage pkg = service.getDMDPackage(game);

    assertThat(pkg).isNotNull();
    assertThat(pkg.getDmdPackageTypes()).isEqualTo(DMDPackageTypes.FlexDMD);
  }

  // ---- delete ----

  @Test
  void delete_returnsFalseWhenNoDMDPackage() {
    Game game = mock(Game.class);
    when(game.getDMDType()).thenReturn(null);

    assertThat(service.delete(game)).isFalse();
  }

  @Test
  void delete_returnsFalseWhenFolderDoesNotExist() throws IOException {
    Game game = buildGame(DMDPackageTypes.UltraDMD, "NonExistent");

    assertThat(service.delete(game)).isFalse();
  }

  @Test
  void delete_refusesFolderContainingTables() throws IOException {
    Path otherTable = Files.createDirectory(tempDir.resolve("OtherTable"));
    Files.createFile(otherTable.resolve("other.vpx"));
    Game game = buildGame(DMDPackageTypes.FlexDMD, "OtherTable");

    assertThat(service.delete(game)).isFalse();
    assertThat(otherTable.resolve("other.vpx").toFile()).exists();
  }

  @Test
  void delete_returnsTrueAndRemovesFolderWhenExists() throws IOException {
    Path dmdDir = tempDir.resolve("ToDelete");
    Files.createDirectory(dmdDir);
    Files.writeString(dmdDir.resolve("file.txt"), "content");

    Game game = buildGame(DMDPackageTypes.UltraDMD, "ToDelete");

    boolean result = service.delete(game);

    assertThat(result).isTrue();
    assertThat(dmdDir.toFile()).doesNotExist();
  }

  // ---- installDMDPackage ----

  /** 7z archive with Foo.UltraDMD/a.png and Foo.UltraDMD/sub/b.png, 5 bytes each */
  private static final String ARCHIVE_7Z = "N3q8ryccAAO/AI7rkgAAAAAAAAAiAAAAAAAAABwJuUQAMOh+jIrLQPKs///52mAAAACBMweuD87ysgwHyEOAg4Fb/6x2z3g/DmekujWuldSm29kDZngr+KyQvgI0F0kxNd8o+0vyaGm+4tvbTqLisFADXi1NozQYjBg3RJNlmpRVgdu3MRW+zYu824HMcPXljKB4KZiv7leGCpQOnxuSYm82Wq4aJ0B/bp/dih//75OgABcGEAEJgIIABwsBAAEjAwEBBV0AAIAADIDOCgFRqDptAAA=";

  @BeforeAll
  static void initSevenZip() throws Exception {
    if (!SevenZip.isInitializedSuccessfully()) {
      SevenZip.initSevenZipFromPlatformJAR(Files.createTempDirectory("sevenzip").toFile());
    }
  }

  private String install(File archive, Game game) throws Exception {
    UploaderAnalysis analysis = new UploaderAnalysis(false, archive);
    analysis.analyze();
    return service.installDMDPackage(archive, analysis, game);
  }

  @Test
  void install_7z_withSubfoldersOverExistingFiles() throws Exception {
    File archive = tempDir.resolve("pack.7z").toFile();
    Files.write(archive.toPath(), Base64.getDecoder().decode(ARCHIVE_7Z));
    Path folder = Files.createDirectory(tempDir.resolve("Foo.UltraDMD"));
    Files.write(folder.resolve("a.png"), new byte[1000]);

    assertThat(install(archive, buildGame(DMDPackageTypes.UltraDMD, "Foo.UltraDMD"))).isNull();

    assertThat(folder.resolve("a.png")).hasSize(5);
    assertThat(folder.resolve("sub/b.png")).hasSize(5);
    assertThat(archive.delete()).isTrue();
  }

  @Test
  void install_reportsInvalidProjectFolder() throws Exception {
    File archive = tempDir.resolve("pack.7z").toFile();
    Files.write(archive.toPath(), Base64.getDecoder().decode(ARCHIVE_7Z));

    assertThat(install(archive, buildGame(DMDPackageTypes.UltraDMD, ".."))).isNotNull();
  }

  @Test
  void install_refusesEntriesOutsideOfTheFolder() throws Exception {
    File archive = tempDir.resolve("pack.zip").toFile();
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
      for (String name : new String[]{"Foo.UltraDMD/a.png", "Foo.UltraDMD/../../evil.txt"}) {
        out.putNextEntry(new ZipEntry(name));
        out.write(1);
        out.closeEntry();
      }
    }
    Path tables = Files.createDirectory(tempDir.resolve("tables"));
    Game game = buildGame(DMDPackageTypes.UltraDMD, "Foo.UltraDMD");
    when(game.getGameFile()).thenReturn(tables.resolve("game.vpx").toFile());

    assertThat(install(archive, game)).isNotNull();
    assertThat(tempDir.resolve("evil.txt")).doesNotExist();
  }

  // ---- getFreezySummary ----

  @Test
  void summary_listsEveryIniBelowItsPath() throws IOException {
    File shared = Files.writeString(tempDir.resolve("shared.ini"), "[global]\nplugin.0.path = a.dll\n").toFile();
    File own = Files.writeString(tempDir.resolve("own.ini"), "[global]\nplugin.0.path = b.dll\n").toFile();
    when(dmdDeviceIniService.getDmdDeviceIniFiles()).thenReturn(new LinkedHashSet<>(List.of(shared, own)));

    assertThat(service.getFreezySummary().getEntries()).extracting("value")
        .containsSubsequence(shared.getAbsolutePath(), "a.dll", own.getAbsolutePath(), "b.dll");
  }
}
