package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class VpmuComponentTest {

  @TempDir
  Path folder;

  @Test
  void readsTheInstalledVersion() throws Exception {
    Component entity = new Component();
    entity.setTargetFolder(folder.toString());
    ComponentRepository repository = mock(ComponentRepository.class);
    when(repository.findByType(ComponentType.vpmu)).thenReturn(Optional.of(entity));
    VpmuComponent component = new VpmuComponent();
    ReflectionTestUtils.setField(component, "componentRepository", repository);

    assertThat(component.isInstalled()).isFalse();
    assertThat(component.getInstalledReleaseTag()).isNull();
    assertThat(component.getModificationDate()).isNull();

    Files.writeString(component.getExecutable().toPath(), "exe");
    Files.createDirectories(folder.resolve("plugins/vpmu"));
    Files.writeString(folder.resolve("plugins/vpmu/plugin.cfg"), "[configuration]\nid = \"VPMU\"\nversion = \"1.4.6\"\n");
    assertThat(component.isInstalled()).isTrue();
    assertThat(component.getInstalledReleaseTag()).isEqualTo("v1.4.6");
  }

  @Test
  void selectsTheArchiveOfThePlatform() {
    assertThat(VpmuComponent.getArtifactFilter(false, "amd64")).containsExactly("windows-x64", ".zip");
    assertThat(VpmuComponent.getArtifactFilter(true, "amd64")).containsExactly("linux-x64", ".tar.gz");
    assertThat(VpmuComponent.getArtifactFilter(true, "aarch64")).containsExactly("linux-aarch64", ".tar.gz");
  }

  @Test
  void blocksInstallationsDuringBuilds() {
    VpmuComponent component = new VpmuComponent();
    assertThat(component.getInstallBlocker(folder.toFile())).isNull();
    component.buildStarted();
    assertThat(component.getInstallBlocker(folder.toFile())).isNotBlank();
    component.buildFinished();
    assertThat(component.getInstallBlocker(folder.toFile())).isNull();
  }

  @Test
  void ignoresReleasesOfThirdPartyParts() {
    assertThat(VpmuComponent.isVpmuRelease("v1.4.6")).isTrue();
    assertThat(VpmuComponent.isVpmuRelease("python-3.14.11-linux-1")).isFalse();
  }
}
