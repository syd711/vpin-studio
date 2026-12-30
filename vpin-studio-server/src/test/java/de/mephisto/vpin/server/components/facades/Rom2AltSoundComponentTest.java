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

public class Rom2AltSoundComponentTest {

  @TempDir
  Path folder;

  @Test
  void usesTheFolderOfTheUser() throws Exception {
    Component entity = new Component();
    entity.setTargetFolder(folder.toString());
    ComponentRepository repository = mock(ComponentRepository.class);
    when(repository.findByType(ComponentType.rom2altsound)).thenReturn(Optional.of(entity));
    Rom2AltSoundComponent component = new Rom2AltSoundComponent();
    ReflectionTestUtils.setField(component, "componentRepository", repository);

    assertThat(component.isInstalled()).isFalse();
    assertThat(component.getInstalledReleaseTag()).isNull();
    assertThat(component.getModificationDate()).isNull();

    Files.writeString(folder.resolve("rom2altsound.exe"), "exe");
    assertThat(component.isInstalled()).isTrue();
    assertThat(component.getModificationDate()).isNotNull();
  }

  @Test
  void parsesTheVersion() {
    assertThat(Rom2AltSoundComponent.parseVersion("rom2altsound 0.10.2\r\n")).isEqualTo("0.10.2");
    assertThat(Rom2AltSoundComponent.parseVersion("v0.9.0")).isEqualTo("0.9.0");
    assertThat(Rom2AltSoundComponent.parseVersion("error: unknown option --version")).isNull();
    assertThat(Rom2AltSoundComponent.parseVersion("")).isNull();
  }

  @Test
  void blocksInstallationsDuringJobs() {
    Rom2AltSoundComponent component = new Rom2AltSoundComponent();
    assertThat(component.getInstallBlocker(folder.toFile())).isNull();
    component.jobStarted();
    assertThat(component.getInstallBlocker(folder.toFile())).isNotBlank();
    component.jobFinished();
    assertThat(component.getInstallBlocker(folder.toFile())).isNull();
  }
}
