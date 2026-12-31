package de.mephisto.vpin.server.components;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.ReleaseArtifact;
import de.mephisto.vpin.restclient.components.B2SServerVariant;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.components.NewVpxFolder;
import de.mephisto.vpin.server.VPinStudioServer;
import de.mephisto.vpin.server.components.facades.*;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class ComponentServiceTest {

  @Mock
  private ComponentRepository componentRepository;
  @Mock
  private SystemService systemService;
  @Mock
  private de.mephisto.vpin.server.emulators.EmulatorService emulatorService;
  @Mock
  private VPinMAMEComponent vPinMAMEComponent;
  @Mock
  private VpxComponent vpxComponent;
  @Mock
  private BackglassComponent backglassComponent;
  @Mock
  private FlexDMDComponent flexDMDComponent;
  @Mock
  private FreezyComponent freezyComponent;
  @Mock
  private SerumComponent serumComponent;
  @Mock
  private DOFLinxComponent dofLinxComponent;
  @Mock
  private DOFComponent dofComponent;
  @Mock
  private ComponentArchiveCache archiveCache;

  @InjectMocks
  private ComponentService service;

  @Test
  void install_refusesComponentsOfOtherSystems() {
    boolean enabled = VPinStudioServer.Features.WINDOWS_COMPONENTS_ENABLED;
    VPinStudioServer.Features.WINDOWS_COMPONENTS_ENABLED = false;
    try {
      for (boolean simulate : new boolean[]{false, true}) {
        assertTrue(service.install(ComponentType.vpinmame, "v1", "a.zip", "missing", simulate).getStatus().contains("VPin MAME"));
      }
      verifyNoInteractions(vPinMAMEComponent, archiveCache, componentRepository);
    }
    finally {
      VPinStudioServer.Features.WINDOWS_COMPONENTS_ENABLED = enabled;
    }
  }

  // ---- setVersion ----

  @Test
  void setVersion_returnsTrue_whenComponentFound() {
    Component component = componentWithType(ComponentType.vpinball);
    when(componentRepository.findByType(ComponentType.vpinball)).thenReturn(Optional.of(component));

    boolean result = service.setVersion(ComponentType.vpinball, "10.8.0");

    assertTrue(result);
    assertEquals("10.8.0", component.getInstalledVersion());
    verify(componentRepository).saveAndFlush(component);
  }

  @Test
  void setVersion_returnsFalse_whenComponentNotFound() {
    when(componentRepository.findByType(ComponentType.vpinball)).thenReturn(Optional.empty());

    assertFalse(service.setVersion(ComponentType.vpinball, "10.8.0"));
  }

  @Test
  void setVersion_setsNull_whenDashProvided() {
    Component component = componentWithType(ComponentType.vpinball);
    when(componentRepository.findByType(ComponentType.vpinball)).thenReturn(Optional.of(component));

    service.setVersion(ComponentType.vpinball, "-");

    assertNull(component.getInstalledVersion());
  }

  @Test
  void setVersion_setsNull_whenEmptyStringProvided() {
    Component component = componentWithType(ComponentType.vpinball);
    when(componentRepository.findByType(ComponentType.vpinball)).thenReturn(Optional.of(component));

    service.setVersion(ComponentType.vpinball, "");

    assertNull(component.getInstalledVersion());
  }

  // ---- setTargetFolder ----

  @Test
  void setTargetFolder_persistsOverride_whenComponentFound() {
    Component component = componentWithType(ComponentType.vpinmame);
    when(componentRepository.findByType(ComponentType.vpinmame)).thenReturn(Optional.of(component));

    boolean result = service.setTargetFolder(ComponentType.vpinmame, "C:/MTCPincab/VisualPinball/VPinMAME");

    assertTrue(result);
    assertEquals("C:/MTCPincab/VisualPinball/VPinMAME", component.getTargetFolder());
    verify(componentRepository).saveAndFlush(component);
  }

  @Test
  void setTargetFolder_clearsOverride_whenEmptyProvided() {
    Component component = componentWithType(ComponentType.vpinmame);
    component.setTargetFolder("C:/old/override");
    when(componentRepository.findByType(ComponentType.vpinmame)).thenReturn(Optional.of(component));

    service.setTargetFolder(ComponentType.vpinmame, "");

    assertNull(component.getTargetFolder());
  }

  @Test
  void setTargetFolder_returnsFalse_whenComponentNotFound() {
    when(componentRepository.findByType(ComponentType.vpinmame)).thenReturn(Optional.empty());

    assertFalse(service.setTargetFolder(ComponentType.vpinmame, "C:/somewhere"));
  }

  // ---- getEffectiveTargetFolder ----

  @Test
  void getEffectiveTargetFolder_prefersOverride_whenSet() {
    Component component = componentWithType(ComponentType.vpinmame);
    component.setTargetFolder("C:/MTCPincab/VisualPinball/VPinMAME");
    when(componentRepository.findByType(ComponentType.vpinmame)).thenReturn(Optional.of(component));

    File result = service.getEffectiveTargetFolder(ComponentType.vpinmame);

    assertEquals(new File("C:/MTCPincab/VisualPinball/VPinMAME"), result);
    verify(vPinMAMEComponent, never()).getTargetFolder();
  }

  @Test
  void getEffectiveTargetFolder_fallsBackToFacade_whenNoOverride() {
    Component component = componentWithType(ComponentType.vpinmame);
    when(componentRepository.findByType(ComponentType.vpinmame)).thenReturn(Optional.of(component));
    File autoDetected = new File("C:/vPinball/VisualPinball/VPinMAME");
    when(vPinMAMEComponent.getTargetFolder()).thenReturn(autoDetected);

    File result = service.getEffectiveTargetFolder(ComponentType.vpinmame);

    assertEquals(autoDetected, result);
  }

  // ---- ignoreVersion ----

  @Test
  void ignoreVersion_appendsVersion_whenNoExistingIgnored() throws IOException {
    Component component = componentWithType(ComponentType.freezy);
    component.setIgnoredVersions(null);
    when(componentRepository.findByType(ComponentType.freezy)).thenReturn(Optional.of(component));
    when(freezyComponent.loadReleases()).thenReturn(List.of());

    boolean result = service.ignoreVersion(ComponentType.freezy, "1.9.0");

    assertTrue(result);
    assertTrue(component.getIgnoredVersions().contains("1.9.0"));
  }

  @Test
  void ignoreVersion_deduplicates_whenVersionAlreadyPresent() throws IOException {
    Component component = componentWithType(ComponentType.freezy);
    component.setIgnoredVersions("1.9.0");
    when(componentRepository.findByType(ComponentType.freezy)).thenReturn(Optional.of(component));
    when(freezyComponent.loadReleases()).thenReturn(List.of());

    service.ignoreVersion(ComponentType.freezy, "1.9.0");

    long count = java.util.Arrays.stream(component.getIgnoredVersions().split(","))
        .filter("1.9.0"::equals).count();
    assertEquals(1, count);
  }

  @Test
  void ignoreVersion_returnsFalse_whenComponentNotFound() {
    when(componentRepository.findByType(ComponentType.freezy)).thenReturn(Optional.empty());

    assertFalse(service.ignoreVersion(ComponentType.freezy, "1.9.0"));
  }

  @Test
  void ignoredVersion_staysInTheReleases_andCanBeReset() throws IOException {
    Component component = componentWithType(ComponentType.freezy);
    when(componentRepository.findByType(ComponentType.freezy)).thenReturn(Optional.of(component));
    GithubRelease latest = mock(GithubRelease.class);
    when(latest.getTag()).thenReturn("v3.0.0");
    GithubRelease previous = mock(GithubRelease.class);
    when(previous.getTag()).thenReturn("v2.5.0");
    when(freezyComponent.loadReleases()).thenReturn(List.of(latest, previous));

    service.ignoreVersion(ComponentType.freezy, "v3.0.0");
    assertEquals("v2.5.0", component.getLatestReleaseVersion());
    assertEquals(List.of(latest, previous), service.getReleases(ComponentType.freezy));

    assertTrue(service.resetIgnoredVersions(ComponentType.freezy));
    assertNull(component.getIgnoredVersions());
    assertEquals("v3.0.0", component.getLatestReleaseVersion());
  }

  // ---- getReleases ----

  @Test
  void getReleases_returnsNull_whenCacheNotPopulated() {
    assertNull(service.getReleases(ComponentType.vpinball));
  }

  // ---- getComponentFacade ----

  @Test
  void getComponentFacade_returnsCorrectFacade_forEachType() {
    assertSame(vPinMAMEComponent, service.getComponentFacade(ComponentType.vpinmame));
    assertSame(vpxComponent, service.getComponentFacade(ComponentType.vpinball));
    assertSame(backglassComponent, service.getComponentFacade(ComponentType.b2sbackglass));
    assertSame(freezyComponent, service.getComponentFacade(ComponentType.freezy));
    assertSame(flexDMDComponent, service.getComponentFacade(ComponentType.flexdmd));
    assertSame(serumComponent, service.getComponentFacade(ComponentType.serum));
    assertSame(dofLinxComponent, service.getComponentFacade(ComponentType.doflinx));
    assertSame(dofComponent, service.getComponentFacade(ComponentType.dof));
  }

  // ---- detected versions ----

  @Test
  void getComponent_storesDetectedVersion() {
    Component component = componentWithType(ComponentType.freezy);
    when(componentRepository.findByType(ComponentType.freezy)).thenReturn(Optional.of(component));
    when(freezyComponent.getInstalledReleaseTag()).thenReturn("v3.0.0", "v3.0.0", null);
    when(freezyComponent.isInstalled()).thenReturn(true);

    assertEquals("v3.0.0", service.getComponent(ComponentType.freezy).getInstalledVersion());
    service.getComponent(ComponentType.freezy);
    verify(componentRepository, times(1)).saveAndFlush(component);

    // a manually set version is kept if nothing is detected
    component.setInstalledVersion("v2.0.0");
    assertEquals("v2.0.0", service.getComponent(ComponentType.freezy).getInstalledVersion());
  }

  @Test
  void getComponent_resetsVersion_whenNotInstalledAnymore() {
    Component component = componentWithType(ComponentType.vpinmame);
    component.setInstalledVersion("v3.6.0-1227-ecd032e");
    when(componentRepository.findByType(ComponentType.vpinmame)).thenReturn(Optional.of(component));
    when(vPinMAMEComponent.isInstalled()).thenReturn(false);

    assertEquals("?", service.getComponent(ComponentType.vpinmame).getInstalledVersion());
    service.getComponent(ComponentType.vpinmame);
    verify(componentRepository, times(1)).saveAndFlush(component);
  }

  // ---- B2S server variants ----

  @Test
  void getComponent_resetsVersions_whenVariantChanged() {
    Component component = componentWithType(ComponentType.b2sbackglass);
    component.setInstalledVersion("2.1.6");
    component.setLatestReleaseVersion("2.1.7");
    when(componentRepository.findByType(ComponentType.b2sbackglass)).thenReturn(Optional.of(component));

    // the first call only stores the variant
    when(backglassComponent.isInstalled()).thenReturn(true);
    when(backglassComponent.getVariant()).thenReturn(B2SServerVariant.STANDARD);
    when(backglassComponent.getInstalledVariant()).thenReturn(B2SServerVariant.STANDARD);
    when(backglassComponent.getReleasesUrl()).thenReturn("standard");
    service.getComponent(ComponentType.b2sbackglass);
    assertEquals("2.1.6", component.getInstalledVersion());
    assertEquals("2.1.7", component.getLatestReleaseVersion());

    // the other variant is selected, but not installed yet
    when(backglassComponent.getVariant()).thenReturn(B2SServerVariant.PRO);
    when(backglassComponent.getReleasesUrl()).thenReturn("pro");
    service.getComponent(ComponentType.b2sbackglass);
    assertEquals("2.1.6", component.getInstalledVersion());
    assertNull(component.getLatestReleaseVersion());

    when(backglassComponent.getInstalledVariant()).thenReturn(B2SServerVariant.PRO);
    service.getComponent(ComponentType.b2sbackglass);
    assertEquals("?", component.getInstalledVersion());

    when(backglassComponent.getInstalledReleaseTag()).thenReturn("3.0.18");
    service.getComponent(ComponentType.b2sbackglass);
    assertEquals("3.0.18", component.getInstalledVersion());
  }

  // ---- side by side VPX installation ----

  private static final String TAG = "v10.9.0-7468-24fe1d6c7";

  /**
   * An archive like the ones of the VPX releases, installed by the real archive handler.
   */
  private File setUpVpxRelease(File root, String exeName) throws Exception {
    File vpx108 = new File(root, "VisualPinball");
    assertTrue(vpx108.mkdirs());
    Files.writeString(new File(vpx108, "VPinballX64.exe").toPath(), "10.8");

    File archive = new File(root, "archive.zip");
    try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
      zip.putNextEntry(new ZipEntry(exeName));
      zip.write("10.9".getBytes());
      zip.closeEntry();
      zip.putNextEntry(new ZipEntry("scripts/core.vbs"));
      zip.closeEntry();
    }

    GithubRelease release = mock(GithubRelease.class);
    when(release.getTag()).thenReturn(TAG);
    ReleaseArtifact artifact = new ReleaseArtifact(release);
    artifact.setName("vpx.zip");
    when(release.getArtifacts()).thenReturn(List.of(artifact));

    Component component = componentWithType(ComponentType.vpinball);
    component.setInstalledVersion("v10.8.0-2051-28dd6c3");
    when(componentRepository.findByType(ComponentType.vpinball)).thenReturn(Optional.of(component));
    when(vpxComponent.loadReleases()).thenReturn(List.of(release));
    when(vpxComponent.getExtractionFolder(any(), any())).thenAnswer(i -> i.getArgument(0));
    lenient().when(vpxComponent.getRootFolderInArchiveIndicators()).thenReturn(List.of("VPinballX64.exe"));
    lenient().when(vpxComponent.getTargetFolder()).thenReturn(vpx108);
    when(archiveCache.supplier(any(), any(), any())).thenReturn(log -> archive);
    return vpx108;
  }

  @Test
  void installVpxEmulator_installsNextToTheExistingInstallation(@TempDir File root) throws Exception {
    File vpx108 = setUpVpxRelease(root, "VPinballX_BGFX64.exe");
    File exe = new File(root, "VisualPinball109/VPinballX_BGFX64.exe");
    GameEmulator emulator = new GameEmulator();
    when(emulatorService.createVpxEmulator("10.9", exe, vpx108)).thenReturn(emulator);

    ComponentService.VpxEmulatorInstallation result = service.installVpxEmulator(TAG, "vpx.zip", vpx108.getAbsolutePath(), null);

    assertNull(result.log().getStatus());
    assertSame(emulator, result.emulator());
    assertTrue(exe.exists());
    assertArrayEquals(new String[]{"VPinballX64.exe"}, vpx108.list());
    // the version is the one of the component folder
    assertEquals("v10.8.0-2051-28dd6c3", service.getComponent(ComponentType.vpinball).getInstalledVersion());
  }

  @Test
  void installVpxEmulator_deletesTheFiles_whenArtifactHasNoExecutable(@TempDir File root) throws Exception {
    File vpx108 = setUpVpxRelease(root, "index.html");

    ComponentService.VpxEmulatorInstallation result = service.installVpxEmulator(TAG, "vpx.zip", vpx108.getAbsolutePath(), null);

    assertNotNull(result.log().getStatus());
    assertNull(result.emulator());
    assertFalse(new File(root, "VisualPinball109").exists());
    verify(emulatorService, never()).createVpxEmulator(any(), any(), any());
  }

  @Test
  void installVpxEmulator_keepsTheFiles_whenEmulatorCreationFails(@TempDir File root) throws Exception {
    File vpx108 = setUpVpxRelease(root, "VPinballX_BGFX64.exe");
    when(emulatorService.createVpxEmulator(any(), any(), any())).thenThrow(new IllegalStateException("locked"));

    ComponentService.VpxEmulatorInstallation result = service.installVpxEmulator(TAG, "vpx.zip", vpx108.getAbsolutePath(), null);

    assertTrue(result.log().getStatus().contains("locked"));
    assertNull(result.emulator());
    assertTrue(new File(root, "VisualPinball109/VPinballX_BGFX64.exe").exists());
  }

  @Test
  void installVpxEmulator_usesTheSelectedFolder(@TempDir File root) throws Exception {
    File vpx108 = setUpVpxRelease(root, "VPinballX_BGFX64.exe");
    File folder = new File(root, "games/vpx");
    File exe = new File(folder, "VPinballX_BGFX64.exe");
    GameEmulator emulator = new GameEmulator();
    when(emulatorService.createVpxEmulator("10.9", exe, vpx108)).thenReturn(emulator);

    assertSame(emulator, service.installVpxEmulator(TAG, "vpx.zip", vpx108.getAbsolutePath(), folder.getAbsolutePath()).emulator());
    assertTrue(exe.exists());
    assertFalse(new File(root, "VisualPinball109").exists());
  }

  @Test
  void installVpxEmulator_keepsTheFilesOfAUsedFolder(@TempDir File root) throws Exception {
    File source = new File(root, "VisualPinball");
    File used = new File(root, "used");
    assertTrue(used.mkdirs());
    Files.writeString(new File(used, "table.vpx").toPath(), "");

    assertNotNull(service.installVpxEmulator(TAG, "vpx.zip", source.getAbsolutePath(), used.getAbsolutePath()).log().getStatus());
    assertArrayEquals(new String[]{"table.vpx"}, used.list());
  }

  @Test
  void checkNewVpxFolder(@TempDir File root) throws Exception {
    File source = new File(root, "VisualPinball");
    File used = new File(root, "used");
    assertTrue(used.mkdirs());
    File file = new File(used, "table.vpx");
    Files.writeString(file.toPath(), "");
    String src = source.getAbsolutePath();

    NewVpxFolder check = service.checkNewVpxFolder(TAG, src, null);
    assertNull(check.getError());
    assertEquals(new File(root, "VisualPinball109").getAbsolutePath(), check.getFolder());
    assertNull(service.checkNewVpxFolder(TAG, src, new File(root, "a/b").getAbsolutePath()).getError());

    check = service.checkNewVpxFolder(TAG, src, used.getAbsolutePath());
    assertEquals(NewVpxFolder.Error.NOT_EMPTY, check.getError());
    assertEquals(new File(used, "VisualPinball109").getAbsolutePath(), check.getSuggestion());

    assertEquals(NewVpxFolder.Error.INSIDE_INSTALLATION, service.checkNewVpxFolder(TAG, src, src).getError());
    assertEquals(NewVpxFolder.Error.INSIDE_INSTALLATION, service.checkNewVpxFolder(TAG, src, new File(source, "new").getAbsolutePath()).getError());
    assertEquals(NewVpxFolder.Error.INVALID, service.checkNewVpxFolder(TAG, src, "VisualPinball109").getError());
    assertEquals(NewVpxFolder.Error.INVALID, service.checkNewVpxFolder(TAG, src, file.getAbsolutePath()).getError());
    assertEquals(NewVpxFolder.Error.INVALID, service.checkNewVpxFolder(TAG, src, new File(file, "sub").getAbsolutePath()).getError());
  }

  @Test
  void resolveNewVpxFolder_neverUsesAFolderWithFiles(@TempDir File root) throws Exception {
    File source = new File(root, "VisualPinball");
    File folder = new File(root, "VisualPinball109");
    assertEquals(folder, ComponentService.resolveNewVpxFolder(source, "10.9"));
    assertTrue(folder.mkdirs());
    assertEquals(folder, ComponentService.resolveNewVpxFolder(source, "10.9"));
    Files.writeString(new File(folder, "table.vpx").toPath(), "");
    assertEquals(new File(root, "VisualPinball109_2"), ComponentService.resolveNewVpxFolder(source, "10.9"));
  }

  // ---- helper ----

  @Test
  void install_nothingIsChanged_whenVpxIsRunning(@TempDir File root) throws Exception {
    File vpx108 = setUpVpxRelease(root, "VPinballX_BGFX64.exe");
    // the first check is done before the download, the second one after it
    when(vpxComponent.getInstallBlocker(vpx108)).thenReturn(null, "running");

    assertEquals("running", service.install(ComponentType.vpinball, TAG, "vpx.zip", vpx108.getAbsolutePath(), false).getStatus());
    assertArrayEquals(new String[]{"VPinballX64.exe"}, vpx108.list());
    verify(vpxComponent, never()).cleanUp(any(), any(), any());
  }

  @Test
  void check_latestVpxRelease_isThePreReleaseForNewerInstallationsOnly(@TempDir File folder) throws Exception {
    GithubRelease rc = new GithubRelease();
    rc.setTag("v10.9.0-7477-001ea6b4f");
    rc.setPreRelease(true);
    GithubRelease stable = new GithubRelease();
    stable.setTag("v10.8.0-2051-28dd6c3");
    Component component = componentWithType(ComponentType.vpinball);
    when(componentRepository.findByType(ComponentType.vpinball)).thenReturn(Optional.of(component));
    when(vpxComponent.loadReleases()).thenReturn(List.of(rc, stable));
    when(vpxComponent.getTargetFolder()).thenReturn(folder);

    service.check(ComponentType.vpinball, "-latest-", "-latest-", ComponentService.ANY_TARGET_FOLDER, true);
    assertEquals(stable.getTag(), component.getLatestReleaseVersion());

    service.setVersion(ComponentType.vpinball, "v10.9.0-7468-24fe1d6c7");
    assertEquals(rc.getTag(), component.getLatestReleaseVersion());
  }

  @Test
  void emulatorUpdates_containTheOutdatedEmulatorsOfOtherFolders(@TempDir File folder) throws Exception {
    GithubRelease rc = new GithubRelease();
    rc.setTag("v10.9.0-7500-001ea6b4f");
    rc.setPreRelease(true);
    GithubRelease stable = new GithubRelease();
    stable.setTag("v10.8.0-2051-28dd6c3");
    Component component = componentWithType(ComponentType.vpinball);
    when(componentRepository.findByType(ComponentType.vpinball)).thenReturn(Optional.of(component));
    when(vpxComponent.loadReleases()).thenReturn(List.of(rc, stable));
    File vpx108 = new File(folder, "vpx108");
    when(vpxComponent.getTargetFolder()).thenReturn(vpx108);
    GameEmulator emulator108 = vpxEmulator(vpx108, "10.8.0.1000");
    GameEmulator emulator109 = vpxEmulator(new File(folder, "vpx109"), "10.9.0.7482");
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator108, emulator109));

    // loads the releases, the emulator in the component folder is tracked by the component
    var updates = service.getEmulatorUpdates();
    assertEquals(1, updates.size());
    assertEquals("10.9.0.7482", updates.getFirst().getInstalledVersion());
    assertEquals(rc.getTag(), updates.getFirst().getLatestVersion());

    when(emulator109.getEmulatorVersion()).thenReturn("10.9.0.7500");
    assertTrue(service.getEmulatorUpdates().isEmpty());
    verify(vpxComponent, times(1)).loadReleases();
  }

  private static GameEmulator vpxEmulator(File folder, String version) {
    GameEmulator emulator = mock(GameEmulator.class);
    lenient().when(emulator.getInstallationFolder()).thenReturn(folder);
    lenient().when(emulator.getEmulatorVersion()).thenReturn(version);
    return emulator;
  }

  @Test
  void latestVPinMameRelease_isThePreReleaseForNewerInstallationsOnly() throws Exception {
    GithubRelease rc = new GithubRelease();
    rc.setTag("v3.7.0-1262-22e78fd");
    rc.setPreRelease(true);
    GithubRelease stable = new GithubRelease();
    stable.setTag("v3.6.0-1227-ecd032e");
    Component component = componentWithType(ComponentType.vpinmame);
    when(componentRepository.findByType(ComponentType.vpinmame)).thenReturn(Optional.of(component));
    when(vPinMAMEComponent.loadReleases()).thenReturn(List.of(rc, stable));
    service.getCached(component);
    assertEquals(stable.getTag(), component.getLatestReleaseVersion());

    when(vPinMAMEComponent.getInstalledReleaseTag()).thenReturn("v3.7.0-222-8133307");
    assertEquals(rc.getTag(), service.getComponent(ComponentType.vpinmame).getLatestReleaseVersion());

    when(vPinMAMEComponent.getInstalledReleaseTag()).thenReturn("v3.5-217-bd54096");
    assertEquals(stable.getTag(), service.getComponent(ComponentType.vpinmame).getLatestReleaseVersion());
  }

  private Component componentWithType(ComponentType type) {
    Component c = new Component();
    c.setType(type);
    c.setInstalledVersion("?");
    return c;
  }
}
