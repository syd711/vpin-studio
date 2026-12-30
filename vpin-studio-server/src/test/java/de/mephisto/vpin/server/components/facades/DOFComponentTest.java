package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.dof.DOFService;
import de.mephisto.vpin.server.doftester.DOFTesterService;
import de.mephisto.vpin.server.frontend.FrontendService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class DOFComponentTest {

  @Mock
  private DOFService dofService;

  @Mock
  private FrontendService frontendService;

  @Mock
  private DOFTesterService dofTesterService;

  @InjectMocks
  private DOFComponent component;

  @Test
  void getDiffList_containsDll() {
    assertArrayEquals(new String[]{".dll"}, component.getDiffList());
  }

  @Test
  void getReleasesUrl_isOriginalRepository() {
    assertEquals("https://github.com/DirectOutput/DirectOutput/releases", component.getReleasesUrl());
  }

  @Test
  void ignoredArtifacts_containInstallersOnly() {
    List<String> artifacts = List.of(
        "DirectOutput-3.3.39-82537e9-Release-x64.exe.zip",
        "DirectOutput-3.3.39-82537e9-Release-x64.zip",
        "DirectOutput-3.3.39-82537e9-Release-x86.exe.zip",
        "DirectOutput-3.3.39-82537e9-Release-x86.zip",
        "DirectOutput-x64-Release-20261217-059ef9d.exe",
        "DirectOutput-mjr-x64-release-20251028.msi");

    assertEquals(List.of("DirectOutput-3.3.39-82537e9-Release-x64.zip", "DirectOutput-3.3.39-82537e9-Release-x86.zip"),
        artifacts.stream().filter(a -> DOFComponent.IGNORED_ARTIFACTS.stream().noneMatch(a::contains)).toList());
  }

  @Test
  void installedForkVersion_isOutdated() {
    ComponentRepresentation representation = new ComponentRepresentation();
    representation.setType(ComponentType.dof);
    representation.setInstalledVersion("v3.2");
    representation.setLatestReleaseVersion("v3.3-pspico-mx-fix");
    assertTrue(representation.isVersionDiff());
  }

  @Test
  void getTargetFolder_delegatesToDofService() {
    File installFolder = new File("C:/dof");
    when(dofService.getInstallationFolder()).thenReturn(installFolder);

    assertSame(installFolder, component.getTargetFolder());
  }

  @Test
  void getModificationDate_returnsNull_whenInstallationFolderIsNull() {
    when(dofService.getInstallationFolder()).thenReturn(null);

    assertNull(component.getModificationDate());
  }

  @Test
  void getModificationDate_returnsNull_whenTableMappingsXmlDoesNotExist() {
    File tempDir = new File(System.getProperty("java.io.tmpdir"), "dof-test-" + System.nanoTime());
    when(dofService.getInstallationFolder()).thenReturn(tempDir);

    assertNull(component.getModificationDate());
  }

  @Test
  void isInstalled_delegatesToDofService() {
    when(dofService.isValid()).thenReturn(true);
    assertTrue(component.isInstalled());

    when(dofService.isValid()).thenReturn(false);
    assertFalse(component.isInstalled());
  }

  @Test
  void getExcludedFilenames_isNotEmpty() {
    assertFalse(component.getExcludedFilenames().isEmpty());
  }

  @Test
  void getRootFolderInArchiveIndicators_containsDirectOutputDll() {
    var indicators = component.getRootFolderInArchiveIndicators();

    assertNotNull(indicators);
    assertTrue(indicators.contains("DirectOutput.dll"));
  }

  @Test
  void getExtractionFolder_usesPlatformFolderOfMsiInstallations(@TempDir File folder) throws Exception {
    assertEquals(folder, component.getExtractionFolder(folder, "DirectOutput-mjr-x64-release.zip"));

    File x64 = new File(folder, "x64");
    assertTrue(x64.mkdirs() && new File(x64, "DirectOutputComObject.dll").createNewFile());
    assertEquals(x64, component.getExtractionFolder(folder, "DirectOutput-mjr-x64-release.zip"));
    assertEquals(new File(folder, "x86"), component.getExtractionFolder(folder, "DirectOutput-mjr-x86-release.zip"));
  }

  @Test
  void preProcess_killsFrontend() {
    component.preProcess(null, null);

    verify(frontendService).killFrontend();
  }
}
