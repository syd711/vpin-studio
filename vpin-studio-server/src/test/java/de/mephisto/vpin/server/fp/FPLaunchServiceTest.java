package de.mephisto.vpin.server.fp;

import de.mephisto.vpin.restclient.fp.FuturePinballSettings;
import de.mephisto.vpin.restclient.fp.FuturePinballSettings.DmdExtMode;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class FPLaunchServiceTest {

  @TempDir
  File folder;

  private final Map<String, Object> registry = new HashMap<>(Map.of("ArcadeMode", 1, "SecondMonitorEnable", 1));
  private final DOFLinxService dofLinxService = mock(DOFLinxService.class);
  private final SystemCommandExecutor dmdExt = mock(SystemCommandExecutor.class);
  private final FuturePinballSettings settings = new FuturePinballSettings();
  private final Game game = new Game();
  private final TableDetails details = new TableDetails();
  private List<String> dmdExtCommand;
  private File stateFile;

  private FPLaunchService service;

  @BeforeEach
  void setUp() {
    stateFile = new File(folder, "state.properties");
    service = createService();
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getInstallationFolder()).thenReturn(folder);
    game.setEmulator(emulator);
    game.setGameName("My Table");
  }

  private FPLaunchService createService() {
    FPLaunchService result = new FPLaunchService() {
      @Override
      @NonNull Map<String, Object> readRegistry() {
        return registry;
      }

      @Override
      void writeRegistry(@NonNull String name, @Nullable Integer value) {
        if (value == null) {
          registry.remove(name);
        }
        else {
          registry.put(name, value);
        }
      }

      @Override
      @NonNull SystemCommandExecutor runDmdExt(@NonNull File exe, @NonNull List<String> command) {
        dmdExtCommand = command;
        return dmdExt;
      }
    };
    PreferencesService preferencesService = mock(PreferencesService.class);
    when(preferencesService.getJsonPreference(any(), eq(FuturePinballSettings.class))).thenReturn(settings);
    ReflectionTestUtils.setField(result, "preferencesService", preferencesService);
    ReflectionTestUtils.setField(result, "dofLinxService", dofLinxService);
    ReflectionTestUtils.setField(result, "vPinMameService", mock(VPinMameService.class));
    result.setStateFile(stateFile);
    return result;
  }

  @Test
  void pinEvent_tagWins() {
    details.setLaunchCustomVar("PinEvent");
    game.setFpPinEvent(false);
    assertThat(FPLaunchService.isPinEvent(game, details, true)).isTrue();
    assertThat(FPLaunchService.isPinEvent(game, details, false)).isTrue();
  }

  @Test
  void pinEvent_pupPackIsTheDefaultWithoutPopper() {
    assertThat(FPLaunchService.isPinEvent(game, null, false)).isFalse();
    game.setPupPackName("pack");
    assertThat(FPLaunchService.isPinEvent(game, details, false)).isTrue();
    assertThat(FPLaunchService.isPinEvent(game, details, true)).isFalse();
    game.setFpPinEvent(false);
    assertThat(FPLaunchService.isPinEvent(game, details, false)).isFalse();
  }

  @Test
  void dmdExt_modes() {
    assertThat(FPLaunchService.isDmdExtEnabled(DmdExtMode.ALL, game, null)).isTrue();
    assertThat(FPLaunchService.isDmdExtEnabled(DmdExtMode.SELECTED, game, null)).isFalse();

    game.setFpDmdExt(true);
    assertThat(FPLaunchService.isDmdExtEnabled(DmdExtMode.SELECTED, game, details)).isTrue();
    assertThat(FPLaunchService.isDmdExtEnabled(DmdExtMode.OFF, game, details)).isFalse();

    details.setCustom2("NO_DMDExt");
    assertThat(FPLaunchService.isDmdExtEnabled(DmdExtMode.ALL, game, details)).isFalse();
    game.setFpDmdExt(null);
    details.setCustom2("FP_DMDExt");
    assertThat(FPLaunchService.isDmdExtEnabled(DmdExtMode.SELECTED, game, details)).isTrue();
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void pinEvent_isReverted() {
    registry.remove("ArcadeMode");
    when(dofLinxService.isRunning()).thenReturn(true);
    when(dofLinxService.killDOFLinx()).thenReturn(true);
    game.setFpPinEvent(true);

    service.prepareLaunch(game, null, false);
    assertThat(registry).containsEntry("ArcadeMode", 0).containsEntry("SecondMonitorEnable", 0);
    verify(dofLinxService).killDOFLinx();

    //also after a restart of the server
    createService().revert();
    assertThat(registry).isEqualTo(Map.of("SecondMonitorEnable", 1));
    assertThat(stateFile).doesNotExist();
    verify(dofLinxService).startDOFLinx();
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void nextLaunchRevertsThePreviousOne() {
    game.setFpPinEvent(true);
    service.prepareLaunch(game, null, false);
    service.prepareLaunch(game, null, false);
    service.revert();
    assertThat(registry).isEqualTo(Map.of("ArcadeMode", 1, "SecondMonitorEnable", 1));

    service.prepareLaunch(game, null, false);
    game.setFpPinEvent(false);
    service.prepareLaunch(game, null, false);
    assertThat(registry).isEqualTo(Map.of("ArcadeMode", 1, "SecondMonitorEnable", 1));
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void otherTablesChangeNothing() {
    registry.put("ArcadeMode", 0);
    service.prepareLaunch(game, null, false);
    assertThat(registry).isEqualTo(Map.of("ArcadeMode", 0, "SecondMonitorEnable", 1));
    assertThat(stateFile).doesNotExist();
    verify(dofLinxService, never()).killDOFLinx();
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void dmdExt_isStartedAndClosed() throws Exception {
    settings.setDmdExtMode(DmdExtMode.ALL);
    service.prepareLaunch(game, null, false);
    assertThat(dmdExtCommand).isNull();

    Files.createFile(new File(folder, "dmdext.exe").toPath());
    File ini = Files.createFile(new File(folder, "DmdDevice.ini").toPath()).toFile();
    service.prepareLaunch(game, null, false);
    assertThat(dmdExtCommand).contains("mirror", "--source=futurepinball", "My Table", "--use-ini=" + ini.getAbsolutePath());

    service.revert();
    verify(dmdExt).killProcess();
  }

  @Test
  void isFPExe() {
    assertThat(FPLaunchService.isFPExe("Future Pinball.exe")).isTrue();
    assertThat(FPLaunchService.isFPExe("FPLoader.exe")).isTrue();
    assertThat(FPLaunchService.isFPExe("VPinballX64.exe")).isFalse();
  }

  @Test
  void launchCommand() {
    File table = new File(folder, "My Table.fpt");
    assertThat(FPCommandLineService.getLaunchCommand(new File(folder, "BAM/FPLoader.exe"), table)).contains("/open", "/arcaderender", "/STAYINRAM");
    assertThat(FPCommandLineService.getLaunchCommand(new File(folder, "Future Pinball.exe"), table)).contains("-open").doesNotContain("/STAYINRAM");
  }
}
