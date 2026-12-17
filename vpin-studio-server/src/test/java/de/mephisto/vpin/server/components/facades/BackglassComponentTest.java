package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.ReleaseArtifact;
import de.mephisto.vpin.connectors.github.ReleaseArtifactActionLog;
import de.mephisto.vpin.restclient.components.B2SServerVariant;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.server.directb2s.BackglassService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class BackglassComponentTest {

  @Mock
  private BackglassService backglassService;

  @Mock
  private ComponentRepository componentRepository;

  @InjectMocks
  private BackglassComponent component;

  @Test
  void getDiffList_containsExpectedExtensions() {
    String[] diffList = component.getDiffList();

    assertNotNull(diffList);
    assertTrue(diffList.length > 0);
  }

  @Test
  void getReleasesUrl_containsB2sBackglass() {
    String url = component.getReleasesUrl();

    assertNotNull(url);
    assertTrue(url.contains("b2s-backglass"));
  }

  @Test
  void getTargetFolder_delegatesToBackglassService() {
    File serverFolder = new File("C:/backglass");
    when(backglassService.getBackglassServerFolder()).thenReturn(serverFolder);

    assertSame(serverFolder, component.getTargetFolder());
  }

  @Test
  void getModificationDate_returnsNull_whenExeDoesNotExist() {
    File tempDir = new File(System.getProperty("java.io.tmpdir"), "backglass-test-" + System.nanoTime());
    when(backglassService.getBackglassServerFolder()).thenReturn(tempDir);

    assertNull(component.getModificationDate());
  }

  @Test
  void getExcludedFilenames_isNotEmpty() {
    assertFalse(component.getExcludedFilenames().isEmpty());
  }

  @Test
  void getRootFolderInArchiveIndicators_containsReadme() {
    var indicators = component.getRootFolderInArchiveIndicators();

    assertNotNull(indicators);
    assertTrue(indicators.contains("README.txt"));
  }

  @Test
  void getReleasesUrl_detectsB2SProServer(@TempDir Path folder) throws Exception {
    when(backglassService.getBackglassServerFolder()).thenReturn(folder.toFile());
    Path dll = folder.resolve("B2SBackglassServer.dll");

    Files.write(dll, "..Display directb2s Backglass files for Visual Pinball..".getBytes(StandardCharsets.UTF_16LE));
    assertTrue(component.getReleasesUrl().contains("vpinball/b2s-backglass"));

    Files.write(dll, "..Display B2S Pro and legacy directB2S backglass files for Visual Pinball..".getBytes(StandardCharsets.UTF_16LE));
    assertTrue(component.getReleasesUrl().contains("KWildman69/B2S-Pro"));
  }

  @Test
  void getReleasesUrl_usesTargetFolderOverride(@TempDir Path folder) throws Exception {
    Component entity = new Component();
    entity.setTargetFolder(folder.toString());
    when(componentRepository.findByType(ComponentType.b2sbackglass)).thenReturn(Optional.of(entity));

    Files.write(folder.resolve("B2SBackglassServer.dll"), "Display B2S Pro".getBytes(StandardCharsets.UTF_16LE));
    assertTrue(component.getReleasesUrl().contains("KWildman69/B2S-Pro"));
  }

  @Test
  void filterB2SProReleases_keepsFirstReleaseOfEachServerVersion() {
    List<GithubRelease> releases = List.of(
        release("v2.6.0", "B2S-Pro-Server-3.0.18.zip"),
        release("v2.5.0", "B2S-Pro-Server-3.0.18.zip"),
        release("v2.4.1", null),
        release("v3.0.17-server", "B2S-Pro-Server-3.0.17.zip"));

    // named after the server version, the tags contain the version of the designer
    assertEquals(List.of("3.0.18", "3.0.17"),
        BackglassComponent.filterB2SProReleases(releases).stream().map(GithubRelease::getTag).toList());
  }

  @Test
  void variant_isSelectedUntilInstalled(@TempDir Path folder) throws Exception {
    when(backglassService.getBackglassServerFolder()).thenReturn(folder.toFile());
    Path dll = folder.resolve("B2SBackglassServer.dll");
    assertNull(component.getInstalledVariant());
    assertEquals(B2SServerVariant.STANDARD, component.getVariant());

    Files.write(dll, "standard".getBytes(StandardCharsets.UTF_16LE));
    component.setVariant(B2SServerVariant.PRO);
    assertEquals(B2SServerVariant.STANDARD, component.getInstalledVariant());
    assertEquals(B2SServerVariant.PRO, component.getVariant());
    assertTrue(component.getReleasesUrl().contains("KWildman69/B2S-Pro"));
    assertNull(component.getInstalledReleaseTag());

    // VS_FIXEDFILEINFO with version 3.0.18.0
    ByteBuffer data = ByteBuffer.allocate(100).order(ByteOrder.LITTLE_ENDIAN);
    data.putInt(0xFEEF04BD).putInt(0x10000).putInt(3 << 16).putInt(18 << 16);
    data.put("Display B2S Pro".getBytes(StandardCharsets.UTF_16LE));
    Files.write(dll, data.array());
    component.postProcess(mock(ReleaseArtifact.class), mock(ReleaseArtifactActionLog.class));
    assertEquals(B2SServerVariant.PRO, component.getInstalledVariant());
    assertEquals("3.0.18.0", component.getInstalledFileVersion());
    assertEquals("3.0.18", component.getInstalledReleaseTag());

    // not selected anymore, so an external change is detected
    Files.write(dll, "standard".getBytes(StandardCharsets.UTF_16LE));
    assertEquals(B2SServerVariant.STANDARD, component.getVariant());
  }

  private static GithubRelease release(String tag, String artifactName) {
    GithubRelease release = new GithubRelease();
    release.setTag(tag);
    if (artifactName != null) {
      ReleaseArtifact artifact = new ReleaseArtifact(release);
      artifact.setName(artifactName);
      release.getArtifacts().add(artifact);
    }
    return release;
  }
}
