package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.connectors.github.ReleaseArtifactActionLog;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import de.mephisto.vpin.restclient.frontend.FrontendType;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class VpxComponentTest {

  @Mock
  private SystemService systemService;

  @Mock
  private ComponentRepository componentRepository;

  @Mock
  private EmulatorService emulatorService;

  @InjectMocks
  private VpxComponent component;

  @Test
  void getDiffList_containsExpectedExtensions() {
    String[] diffList = component.getDiffList();

    assertNotNull(diffList);
    assertTrue(diffList.length > 0);
    assertArrayEquals(new String[]{".vbs", ".dll", ".exe"}, diffList);
  }

  @Test
  void getReleasesUrl_isNotEmpty() {
    String url = component.getReleasesUrl();

    assertNotNull(url);
    assertFalse(url.isEmpty());
    assertTrue(url.contains("vpinball"));
  }

  @Test
  void getTargetFolder_delegatesToSystemService() {
    File folder = new File("C:/vPinball");
    when(systemService.resolveVpx64InstallFolder()).thenReturn(folder);

    File result = component.getTargetFolder();

    assertSame(folder, result);
  }

  @Test
  void getTargetFolder_standalone_isTheOneOfTheDefaultEmulator(@TempDir Path tempDir) throws Exception {
    File folder = tempDir.resolve("VisualPinball109").toFile();
    Files.createDirectories(folder.toPath());
    Files.writeString(new File(folder, "VPinballX_BGFX64.exe").toPath(), "x");
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getId()).thenReturn(1);
    when(emulator.getInstallationFolder()).thenReturn(folder);
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));
    when(systemService.getFrontendType()).thenReturn(FrontendType.Standalone);

    assertEquals(folder, component.getTargetFolder());
    verify(systemService, never()).resolveVpx64Exe();
  }

  @Test
  void getModificationDate_returnsNull_whenExeIsNull() {
    when(systemService.resolveVpx64Exe()).thenReturn(null);

    OffsetDateTime result = component.getModificationDate();

    assertNull(result);
  }

  @Test
  void getModificationDate_returnsNull_whenExeDoesNotExist() {
    File nonExistent = mock(File.class);
    when(nonExistent.exists()).thenReturn(false);
    when(systemService.resolveVpx64Exe()).thenReturn(nonExistent);

      OffsetDateTime result = component.getModificationDate();

    assertNull(result);
  }

  @Test
  void getModificationDate_returnsDate_whenExeExists() {
    File exe = mock(File.class);
    when(exe.exists()).thenReturn(true);
    when(exe.lastModified()).thenReturn(1000L);
    when(systemService.resolveVpx64Exe()).thenReturn(exe);

      OffsetDateTime result = component.getModificationDate();

    assertNotNull(result);
    assertEquals(1000L, result.toInstant().toEpochMilli());
  }

  @Test
  void getTargetFolder_prefersOverride(@TempDir Path tempDir) throws Exception {
    File overrideFolder = tempDir.resolve("MyVisualPinball").toFile();
    Files.createDirectories(overrideFolder.toPath());
    Component c = new Component();
    c.setTargetFolder(overrideFolder.getAbsolutePath());
    when(componentRepository.findByType(ComponentType.vpinball)).thenReturn(Optional.of(c));

    File result = component.getTargetFolder();

    assertEquals(overrideFolder, result);
    verifyNoInteractions(systemService);
  }

  @Test
  void getModificationDate_findsExeInOverrideFolder(@TempDir Path tempDir) throws Exception {
    File overrideFolder = tempDir.resolve("MyVisualPinball").toFile();
    Files.createDirectories(overrideFolder.toPath());
    File exe = new File(overrideFolder, "VPinballX64.exe");
    Files.writeString(exe.toPath(), "x");
    Component c = new Component();
    c.setTargetFolder(overrideFolder.getAbsolutePath());
    when(componentRepository.findByType(ComponentType.vpinball)).thenReturn(Optional.of(c));

    OffsetDateTime result = component.getModificationDate();

    assertNotNull(result);
    verifyNoInteractions(systemService);
  }

  @Test
  void detectsVpx109OfAnEmulator(@TempDir File folder) throws Exception {
    assertTrue(new File(folder, "VPinballX_BGFX64.exe").createNewFile());
    GameEmulator emulator = new GameEmulator();
    emulator.setInstallationDirectory(folder.getAbsolutePath());
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));

    assertTrue(component.isInstalled());
    assertEquals(folder, component.getTargetFolder());
  }

  @Test
  void cleanUp_movesSupersededPlugins(@TempDir File root) throws Exception {
    File folder = new File(root, "vpx");
    for (String plugin : List.of("b2slegacy", "scoreview", "b2s", "custom")) {
      assertTrue(new File(folder, "plugins/" + plugin).mkdirs());
    }
    Files.writeString(new File(folder, "plugins/b2slegacy/plugin.cfg").toPath(), "old");
    ReleaseArtifactActionLog log = new ReleaseArtifactActionLog(false, false);

    // a release that still has the old plugins, or no successors like VPX 10.8
    component.cleanUp(folder, archive(root, "plugins/b2slegacy/plugin.cfg", "plugins/b2s/plugin.cfg", "plugins/scoreview/plugin.cfg"), log);
    component.cleanUp(folder, archive(root, "VPinballX64.exe"), log);
    assertEquals(4, new File(folder, "plugins").list().length);

    component.cleanUp(folder, archive(root, "plugins/b2s/plugin.cfg", "plugins/nixie/plugin.cfg"), log);
    assertArrayEquals(new String[]{"b2s", "custom"}, new File(folder, "plugins").list());
    assertEquals("old", Files.readString(new File(folder, "plugins.old/b2slegacy/plugin.cfg").toPath()));
    assertTrue(new File(folder, "plugins.old/scoreview").isDirectory());

    // installed separately
    assertTrue(new File(folder, "plugins/b2slegacy").mkdirs());
    Files.writeString(new File(folder, "plugins/b2slegacy/plugin.cfg").toPath(),
        "[configuration]\nid = \"B2SLegacy\"\nlink = \"https://github.com/vpinball/vpx-b2slegacy-plugin\"\n");
    component.cleanUp(folder, archive(root, "plugins/b2s/plugin.cfg", "plugins/nixie/plugin.cfg"), log);
    assertTrue(new File(folder, "plugins/b2slegacy/plugin.cfg").isFile());
  }

  private static File archive(File root, String... entries) throws Exception {
    File file = new File(root, "archive.zip");
    try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
      for (String entry : entries) {
        zip.putNextEntry(new ZipEntry(entry));
        zip.closeEntry();
      }
    }
    return file;
  }

  @Test
  void getExcludedFilenames_returnsEmptyList() {
    assertTrue(component.getExcludedFilenames().isEmpty());
  }

  @Test
  void getRootFolderInArchiveIndicators_containsExeNames() {
    var indicators = component.getRootFolderInArchiveIndicators();

    assertNotNull(indicators);
    assertTrue(indicators.contains("VPinballX64.exe"));
  }

  @Test
  @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.LINUX)
  void installsNothingOnLinux() {
    // also into a new folder
    org.assertj.core.api.Assertions.assertThat(new VpxComponent().getInstallBlocker(new java.io.File("missing"))).contains("Linux");
  }
}
