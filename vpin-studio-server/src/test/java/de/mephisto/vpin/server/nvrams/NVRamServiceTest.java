package de.mephisto.vpin.server.nvrams;

import de.mephisto.vpin.restclient.highscores.NVRamList;
import de.mephisto.vpin.server.system.SystemService;
import net.nvrams.mapping.map.NVRamMapParser;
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
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class NVRamServiceTest {

  private static final Path PLAYED_NVRAM = Path.of("../testsystem/vPinball/VisualPinball/VPinMAME/nvram/afm_113b.nv");
  private static final Path RESETTED_NVRAM = Path.of("src/test/resources/nvrams/afm_113b.nv");
  private static final Set<PosixFilePermission> TEST_PERMISSIONS = PosixFilePermissions.fromString("rw-rw-r--");

  @Mock
  private SystemService systemService;

  @InjectMocks
  private NVRamService nvRamService;

  @Test
  void getResettedNVRams_returnsEmpty_whenFolderDoesNotExist(@TempDir Path tempDir) {
    File nonExistentFolder = tempDir.resolve("missing").toFile();
    when(systemService.getResettedNVRamsFolder()).thenReturn(nonExistentFolder);

    NVRamList result = nvRamService.getResettedNVRams();

    assertNotNull(result);
    assertTrue(result.getEntries().isEmpty());
  }

  @Test
  void getResettedNVRams_listsNvFileBasenames(@TempDir Path tempDir) throws IOException {
    Path nvFolder = tempDir.resolve("nvrams");
    Files.createDirectories(nvFolder);
    Files.createFile(nvFolder.resolve("funhouse.nv"));
    Files.createFile(nvFolder.resolve("addams.nv"));
    Files.createFile(nvFolder.resolve("readme.txt"));

    when(systemService.getResettedNVRamsFolder()).thenReturn(nvFolder.toFile());

    NVRamList result = nvRamService.getResettedNVRams();

    assertEquals(2, result.getEntries().size());
    assertTrue(result.getEntries().contains("funhouse"));
    assertTrue(result.getEntries().contains("addams"));
    assertFalse(result.getEntries().contains("readme"));
  }

  @Test
  void copyResettedNvRam_returnsTrue_whenResettedFileDoesNotExist(@TempDir Path tempDir) throws IOException {
    Path nvFolder = tempDir.resolve("nvrams");
    Files.createDirectories(nvFolder);
    when(systemService.getResettedNVRamsFolder()).thenReturn(nvFolder.toFile());

    File targetFile = tempDir.resolve("funhouse.nv").toFile();

    boolean result = nvRamService.copyResettedNvRam(targetFile);

    assertTrue(result);
    assertFalse(targetFile.exists());
  }

  @Test
  void copyResettedNvRam_copiesFile_whenResettedFileExists(@TempDir Path tempDir) throws IOException {
    Path nvFolder = tempDir.resolve("nvrams");
    Files.createDirectories(nvFolder);
    Files.write(nvFolder.resolve("funhouse.nv"), "reset-data".getBytes());

    when(systemService.getResettedNVRamsFolder()).thenReturn(nvFolder.toFile());

    Path activeFolder = tempDir.resolve("active");
    Files.createDirectories(activeFolder);
    File targetFile = activeFolder.resolve("funhouse.nv").toFile();

    boolean result = nvRamService.copyResettedNvRam(targetFile);

    assertTrue(result);
    assertTrue(targetFile.exists());
    assertEquals("reset-data", new String(Files.readAllBytes(targetFile.toPath())));
  }

  @Test
  void resetScoresOnly_keepsSettings(@TempDir Path tempDir) throws IOException {
    byte[] resetted = Files.readAllBytes(RESETTED_NVRAM);
    byte[] current = Files.readAllBytes(PLAYED_NVRAM);
    File nvRamFile = prepareNvRam(tempDir, "afm_113b.nv");
    setTestPermissions(nvRamFile.toPath());

    assertTrue(nvRamService.isScoresOnlyResetSupported(nvRamFile));
    assertArrayEquals(current, Files.readAllBytes(nvRamFile.toPath()));
    assertTrue(nvRamService.resetScoresOnly(nvRamFile));

    // the grand champion, the highscores and their checksums, the buy-in scores are the same in both files
    byte[] expected = current.clone();
    System.arraycopy(resetted, 7435, expected, 7435, 49);
    assertArrayEquals(expected, Files.readAllBytes(nvRamFile.toPath()));
    assertTestPermissions(nvRamFile.toPath());
    assertArrayEquals(new String[]{"afm_113b.nv"}, nvRamFile.getParentFile().list());
  }

  @Test
  void resetScoresOnly_supportsNvOffset(@TempDir Path tempDir) throws IOException {
    File nvRamFile = prepareNvRam(tempDir, "AFM_113b v2.nv");

    assertTrue(nvRamService.resetScoresOnly(nvRamFile));

    assertFalse(java.util.Arrays.equals(Files.readAllBytes(PLAYED_NVRAM), Files.readAllBytes(nvRamFile.toPath())));
  }

  @Test
  void resetScoresOnly_keepsFile_whenNotSupported(@TempDir Path tempDir) throws IOException {
    File nvRamFile = prepareNvRam(tempDir, "mm_109c.nv");

    assertFalse(nvRamService.isScoresOnlyResetSupported(nvRamFile));
    assertFalse(nvRamService.resetScoresOnly(nvRamFile));

    assertArrayEquals(Files.readAllBytes(PLAYED_NVRAM), Files.readAllBytes(nvRamFile.toPath()));
    assertArrayEquals(new String[]{"mm_109c.nv"}, nvRamFile.getParentFile().list());
  }

  @Test
  void spike2ResetRequiresNoTemplate(@TempDir Path tempDir) throws IOException {
    Path source = Path.of("src/test/resources/nvrams/spike2-synthetic-aiq.nv");
    Path target = Files.copy(source, tempDir.resolve("aiq_112h.nv"));
    setTestPermissions(target);
    byte[] expected = Files.readAllBytes(Path.of("src/test/resources/nvrams/spike2-synthetic-aiq.zero.nv"));
    assertTrue(nvRamService.isScoresOnlyResetSupported(target.toFile()));
    assertArrayEquals(Files.readAllBytes(source), Files.readAllBytes(target));
    assertTrue(nvRamService.resetScoresOnly(target.toFile()));
    assertArrayEquals(expected, Files.readAllBytes(target));
    assertTestPermissions(target);
    assertArrayEquals(new String[]{"aiq_112h.nv"}, tempDir.toFile().list());
    verifyNoInteractions(systemService);
  }

  @Test
  void spike2ResetSupportsUppercaseRomAndNvOffset(@TempDir Path tempDir) throws IOException {
    Path source = Path.of("src/test/resources/nvrams/spike2-synthetic-aiq.nv");
    Path target = Files.copy(source, tempDir.resolve("AIQ_112h v2.nv"));
    byte[] expected = Files.readAllBytes(Path.of("src/test/resources/nvrams/spike2-synthetic-aiq.zero.nv"));
    assertTrue(nvRamService.isScoresOnlyResetSupported(target.toFile()));
    assertTrue(nvRamService.resetScoresOnly(target.toFile()));
    assertArrayEquals(expected, Files.readAllBytes(target));
    verifyNoInteractions(systemService);
  }

  @Test
  void spike2ResetRejectsCorruptFileWithoutTemplateFallback(@TempDir Path tempDir) throws IOException {
    Path target = Files.write(tempDir.resolve("aiq_112h.nv"), new byte[]{1, 2, 3});
    assertFalse(nvRamService.isScoresOnlyResetSupported(target.toFile()));
    assertFalse(nvRamService.resetScoresOnly(target.toFile()));
    assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(target));
    assertArrayEquals(new String[]{"aiq_112h.nv"}, tempDir.toFile().list());
    verifyNoInteractions(systemService);
  }

  @Test
  void spike2ResetHandlesValidatedLayoutVariants(@TempDir Path tempDir) throws IOException {
    String[][] variants = {{"beatles", "beatles_129h"}, {"iron", "iron_118h"}, {"guardians", "gotg_115"}};
    for (String[] variant : variants) {
      Path source = Path.of("src/test/resources/nvrams/spike2-synthetic-" + variant[0] + ".nv");
      Path target = Files.copy(source, tempDir.resolve(variant[1] + ".nv"));
      byte[] expected = Files.readAllBytes(Path.of("src/test/resources/nvrams/spike2-synthetic-" + variant[0] + ".zero.nv"));
      assertTrue(nvRamService.isScoresOnlyResetSupported(target.toFile()));
      assertTrue(nvRamService.resetScoresOnly(target.toFile()));
      assertArrayEquals(expected, Files.readAllBytes(target));
    }
    verifyNoInteractions(systemService);
  }

  private static void setTestPermissions(Path path) throws IOException {
    if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
      Files.setPosixFilePermissions(path, TEST_PERMISSIONS);
    }
  }

  private static void assertTestPermissions(Path path) throws IOException {
    if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
      assertEquals(TEST_PERMISSIONS, Files.getPosixFilePermissions(path));
    }
  }

  private File prepareNvRam(Path tempDir, String name) throws IOException {
    Path resettedFolder = Files.createDirectories(tempDir.resolve("nvrams"));
    Files.copy(RESETTED_NVRAM, resettedFolder.resolve("afm_113b.nv"));
    when(systemService.getResettedNVRamsFolder()).thenReturn(resettedFolder.toFile());
    nvRamService.setMapParser(new NVRamMapParser("../resources/maps/"));
    Path activeFolder = Files.createDirectories(tempDir.resolve("active"));
    return Files.copy(PLAYED_NVRAM, activeFolder.resolve(name)).toFile();
  }
}
