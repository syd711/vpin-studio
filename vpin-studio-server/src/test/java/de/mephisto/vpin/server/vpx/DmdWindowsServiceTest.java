package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.dmd.DMDPackageTypes;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.restclient.vpx.DmdWindows;
import de.mephisto.vpin.restclient.vpx.DmdWindows.Target;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameValidationService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static de.mephisto.vpin.server.VPinStudioServer.Features;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class DmdWindowsServiceTest {
  @TempDir
  Path tempDir;

  private final GameValidationService validationService = mock(GameValidationService.class);
  private final VPinMameService vPinMameService = mock(VPinMameService.class);
  private final DMDDeviceIniService dmdDeviceIniService = mock(DMDDeviceIniService.class);
  private final GameEmulator emulator = mock(GameEmulator.class);
  private final VPinMameOptions options = new VPinMameOptions();

  private boolean vpxRunning;
  private boolean vpinMameFeature;
  private boolean dmdDeviceFeature;
  private DmdWindowsService service;
  private Path ini;
  private Path tableIni;
  private Game game;

  @BeforeEach
  void setUp() throws Exception {
    vpinMameFeature = Features.VPINMAME_OPTIONS;
    dmdDeviceFeature = Features.DMD_DEVICE_INI;
    Features.VPINMAME_OPTIONS = true;
    Features.DMD_DEVICE_INI = true;

    VpxSettingsService settingsService = new VpxSettingsService() {
      @Override
      File appData() {
        return tempDir.resolve("appdata").toFile();
      }

      @Override
      public boolean isVpxRunning() {
        return vpxRunning;
      }
    };
    service = new DmdWindowsService();
    ReflectionTestUtils.setField(service, "vpxSettingsService", settingsService);
    ReflectionTestUtils.setField(service, "gameValidationService", validationService);
    ReflectionTestUtils.setField(service, "vPinMameService", vPinMameService);
    ReflectionTestUtils.setField(service, "dmdDeviceIniService", dmdDeviceIniService);
    ReflectionTestUtils.setField(service, "systemService", mock(de.mephisto.vpin.server.system.SystemService.class));

    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7468");
    when(emulator.getInstallationFolder()).thenReturn(tempDir.resolve("vpx").toFile());

    ini = tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini");
    Files.createDirectories(ini.getParent());
    Files.writeString(ini, "[ScoreView]\r\nScoreViewOutput = 2\r\nScoreViewWndX = 1322\r\n");
    Path table = tempDir.resolve("tables/AFM/AFM.vpx");
    Files.createDirectories(table.getParent());
    Files.writeString(table, "vpx");
    tableIni = table.resolveSibling("AFM.ini");
    game = new Game();
    game.setGameFile(table.toFile());
    game.setGameFileName("AFM.vpx");
    when(dmdDeviceIniService.getRom(game)).thenReturn("afm_113b");
    when(vPinMameService.getOptions("afm_113b")).thenReturn(options);
  }

  @AfterEach
  void tearDown() {
    Features.VPINMAME_OPTIONS = vpinMameFeature;
    Features.DMD_DEVICE_INI = dmdDeviceFeature;
  }

  @Test
  void scoreViewOfAllTables() throws Exception {
    DmdWindows windows = service.getDmdWindows(emulator, null);
    assertThat(windows.getScoreViewOutput()).isEqualTo(DmdWindows.OUTPUT_EMBEDDED);
    assertThat(windows.getTableScoreViewOutput()).isNull();

    service.update(emulator, null, Target.ScoreView, DmdWindows.OUTPUT_DISABLED);
    assertThat(Files.readString(ini)).isEqualTo("[ScoreView]\r\nScoreViewOutput = 0\r\nScoreViewWndX = 1322\r\n");
    assertThat(service.getDmdWindows(emulator, null).getScoreViewOutput()).isEqualTo(DmdWindows.OUTPUT_DISABLED);
  }

  @Test
  void scoreViewOfTable() throws Exception {
    when(validationService.isPinMamePluginUsed(game, emulator)).thenReturn(true);
    assertThat(service.getDmdWindows(emulator, game).getTableScoreViewOutput()).isEqualTo(DmdWindows.INHERITED);

    service.update(emulator, game, Target.TableScoreView, DmdWindows.OUTPUT_DISABLED);
    assertThat(Files.readString(tableIni)).contains("ScoreViewOutput = 0");
    DmdWindows windows = service.getDmdWindows(emulator, game);
    assertThat(windows.getTableScoreViewOutput()).isEqualTo(DmdWindows.OUTPUT_DISABLED);
    assertThat(windows.getScoreViewOutput()).isEqualTo(DmdWindows.OUTPUT_EMBEDDED);

    service.update(emulator, game, Target.TableScoreView, DmdWindows.INHERITED);
    assertThat(service.getDmdWindows(emulator, game).getTableScoreViewOutput()).isEqualTo(DmdWindows.INHERITED);
  }

  @Test
  void nothingIsChangedWhileVpxIsRunning() throws Exception {
    vpxRunning = true;
    assertThatThrownBy(() -> service.update(emulator, null, Target.ScoreView, 0)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> service.update(emulator, game, Target.TableScoreView, 0)).isInstanceOf(IllegalStateException.class);
    assertThat(Files.readString(ini)).contains("ScoreViewOutput = 2");
    assertThat(tableIni).doesNotExist();
  }

  @Test
  void rejectsInvalidValues() {
    assertThatThrownBy(() -> service.update(emulator, null, Target.ScoreView, DmdWindows.INHERITED)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.update(emulator, game, Target.VPinMame, 2)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.update(emulator, null, Target.TableScoreView, 0)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void legacyWindowsAreHiddenIfThePluginsAreUsed() {
    options.setUseExternalDmd(true);
    when(validationService.isPinMamePluginUsed(game, emulator)).thenReturn(true);
    when(dmdDeviceIniService.getVirtualDmdEnabled(game)).thenReturn(true);
    DmdWindows windows = service.getDmdWindows(emulator, game);
    assertThat(windows.getVpinMameWindow()).isNull();
    assertThat(windows.getVirtualDmd()).isNull();
    assertThat(windows.isLegacyVPinMameUsed()).isFalse();
    assertThat(windows.isDmdDeviceUsed()).isFalse();
    assertThat(service.getDmdWindows(emulator, null).isDmdDeviceUsed()).isFalse();
  }

  @Test
  void legacyVPinMame() throws Exception {
    options.setShowDmd(true);
    when(dmdDeviceIniService.getVirtualDmdEnabled(game)).thenReturn(true);
    assertThat(service.getDmdWindows(emulator, game).getVpinMameWindow()).isTrue();
    // without the external DMD, VPinMAME does not load the DmdDevice.dll
    assertThat(service.getDmdWindows(emulator, game).getVirtualDmd()).isNull();
    assertThat(service.getDmdWindows(emulator, game).isLegacyVPinMameUsed()).isTrue();
    assertThat(service.getDmdWindows(emulator, game).isLegacyFlexDmdUsed()).isFalse();
    assertThat(service.getDmdWindows(emulator, game).isDmdDeviceUsed()).isTrue();
    options.setUseExternalDmd(true);
    assertThat(service.getDmdWindows(emulator, game).getVirtualDmd()).isTrue();

    service.update(emulator, game, Target.VPinMame, 1);
    verify(vPinMameService, never()).saveOptions(any());
    service.update(emulator, game, Target.VPinMame, 0);
    verify(vPinMameService).saveOptions(options);
    assertThat(options.isShowDmd()).isFalse();
    assertThat(options.isUseExternalDmd()).isTrue();
  }

  @Test
  void legacyFlexDmd() {
    game.setDMDType(DMDPackageTypes.FlexDMD);
    when(validationService.isPinMamePluginUsed(game, emulator)).thenReturn(true);
    when(dmdDeviceIniService.getVirtualDmdEnabled(game)).thenReturn(false);
    when(validationService.isPluginEnabled(game, emulator, "FlexDMD")).thenReturn(true);
    assertThat(service.getDmdWindows(emulator, game).getVirtualDmd()).isNull();
    assertThat(service.getDmdWindows(emulator, game).isDmdDeviceUsed()).isFalse();
    when(validationService.isPluginEnabled(game, emulator, "FlexDMD")).thenReturn(false);
    assertThat(service.getDmdWindows(emulator, game).getVirtualDmd()).isFalse();
    assertThat(service.getDmdWindows(emulator, game).isLegacyFlexDmdUsed()).isTrue();
    assertThat(service.getDmdWindows(emulator, game).isLegacyVPinMameUsed()).isFalse();
  }
}
