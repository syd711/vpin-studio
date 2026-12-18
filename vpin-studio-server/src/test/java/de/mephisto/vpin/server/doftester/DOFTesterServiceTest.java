package de.mephisto.vpin.server.doftester;

import de.mephisto.vpin.restclient.doftester.DOFCustomEvent;
import de.mephisto.vpin.restclient.doftester.ServerEventType;
import de.mephisto.vpin.server.dof.DOFService;
import de.mephisto.vpin.server.dof.VpxDofTarget;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class DOFTesterServiceTest {

  @TempDir
  Path folder;

  @Mock
  private DOFService dofService;

  @Mock
  private GameService gameService;

  @Mock
  private GameStatusService gameStatusService;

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

  @Test
  @EnabledOnOs(OS.WINDOWS)
  public void testTablesOfVpxWithDofPluginUseLibDof() throws Exception {
    // DirectOutput Framework installed and configured
    Files.createDirectories(folder.resolve("DirectOutput/Config"));
    Files.createFile(folder.resolve("DirectOutput/Config/directoutputconfig51.ini"));
    when(dofService.getInstallationFolder()).thenReturn(folder.resolve("DirectOutput").toFile());
    when(dofService.getBinariesFolder()).thenReturn(folder.resolve("DirectOutput").toFile());

    GameEmulator vpx109 = new GameEmulator();
    vpx109.setId(2);
    vpx109.setName("VPX 10.9");
    vpx109.setInstallationDirectory(folder.resolve("VPX").toString());
    VpxDofTarget target = new VpxDofTarget(vpx109, folder.resolve("AppData/VPinballX/10.9/directoutputconfig").toFile(), false);
    when(dofService.getVpxDofTarget(vpx109)).thenReturn(target);

    Game game = new Game();
    game.setEmulator(vpx109);
    DOFEngine engine = service.getEngine(game, null);
    assertThat(engine.isLibDof()).isTrue();
    assertThat(engine.configFolder()).isEqualTo(target.configFolder());
    assertThat(engine.dllFile()).isEqualTo(folder.resolve("VPX/plugins/dof/dof64.dll").toFile());
    assertThat(service.getSetupError(engine)).contains(engine.dllFile().getAbsolutePath());

    Files.createDirectories(folder.resolve("VPX/plugins/dof"));
    Files.createFile(folder.resolve("VPX/plugins/dof/dof64.dll"));
    assertThat(service.getSetupError(engine)).contains(target.configFolder().getAbsolutePath());

    Files.createDirectories(target.configFolder().toPath());
    Files.createFile(target.configFolder().toPath().resolve("directoutputconfig51.ini"));
    assertThat(service.getSetupError(engine)).isNull();

    // named elements can't be sent through the DOF class of libdof
    when(gameService.getGame(7)).thenReturn(game);
    DOFCustomEvent event = new DOFCustomEvent();
    event.setEventType(ServerEventType.TABLE_EXITED);
    event.setTrigger("$Knocker");
    event.setRomName("afm");
    event.setGameId(7);
    assertThat(service.testCustomEvent(event).getMessage()).isEqualTo(ServerMessages.msg("dof.tester.error.named_element_unsupported", "$KNOCKER"));

    // the other tables keep the DirectOutput Framework
    GameEmulator vpx108 = new GameEmulator();
    vpx108.setId(1);
    Game other = new Game();
    other.setEmulator(vpx108);
    assertThat(service.getEngine(other, null).isLibDof()).isFalse();
    assertThat(service.getDefaultEngine().isLibDof()).isFalse();
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  public void testDefaultEngineIsLibDofWithoutDirectOutput() throws Exception {
    GameEmulator vpx109 = new GameEmulator();
    vpx109.setId(2);
    vpx109.setName("VPX 10.9");
    vpx109.setInstallationDirectory(folder.resolve("VPX").toString());
    VpxDofTarget target = new VpxDofTarget(vpx109, folder.resolve("10.9/directoutputconfig").toFile(), false);
    Files.createDirectories(folder.resolve("VPX/plugins/dof"));
    Files.createFile(folder.resolve("VPX/plugins/dof/dof64.dll"));
    Files.createDirectories(target.configFolder().toPath());
    Files.createFile(target.configFolder().toPath().resolve("directoutputconfig51.ini"));
    when(dofService.getVpxDofTargets()).thenReturn(List.of(target));

    assertThat(service.getDefaultEngine().isLibDof()).isTrue();
    assertThat(service.getSetupError()).isNull();
  }
}
