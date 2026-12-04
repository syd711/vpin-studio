package de.mephisto.vpin.server.doftester;

import de.mephisto.vpin.server.dof.DOFService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class DOFTesterServiceTest {

  @TempDir
  Path folder;

  @Mock
  private DOFService dofService;

  @InjectMocks
  private DOFTesterService service;

  @Test
  @EnabledOnOs(OS.WINDOWS)
  public void testSetupError() throws Exception {
    assertThat(service.getSetupError()).isEqualTo(ServerMessages.msg("dof.tester.error.not_configured"));

    when(dofService.getInstallationFolder()).thenReturn(folder.toFile());
    assertThat(service.getSetupError()).isEqualTo(ServerMessages.msg("dof.tester.error.not_installed"));

    when(dofService.getBinariesFolder()).thenReturn(folder.toFile());
    assertThat(service.getSetupError()).contains(folder.resolve("Config").toString());

    Files.createDirectories(folder.resolve("Config"));
    Files.createFile(folder.resolve("Config/directoutputconfig51.ini"));
    assertThat(service.getSetupError()).isNull();
  }
}
