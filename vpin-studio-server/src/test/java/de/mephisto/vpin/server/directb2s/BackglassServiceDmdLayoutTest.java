package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.B2SDmdDisplay;
import de.mephisto.vpin.restclient.directb2s.B2SDmdLayout;
import de.mephisto.vpin.restclient.directb2s.DirectB2SDetail;
import de.mephisto.vpin.server.VPinStudioException;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BackglassServiceDmdLayoutTest {
  private static final String NAME = "table.directb2s";
  private static final String ORIGINAL = "<DirectB2SData Version=\"1.27\"><Name Value=\"Test\"/></DirectB2SData>";

  @TempDir
  Path folder;

  private final BackglassService service = new BackglassService();
  private final VpxSettingsService vpxSettingsService = mock(VpxSettingsService.class);
  private final GameEmulator emulator = mock(GameEmulator.class);
  private final Game table = mock(Game.class);
  private File file;
  private File backup;

  @BeforeEach
  void setUp() throws Exception {
    file = folder.resolve(NAME).toFile();
    backup = folder.resolve(NAME + ".backup").toFile();
    Files.writeString(file.toPath(), ORIGINAL, StandardCharsets.UTF_8);

    EmulatorService emulatorService = mock(EmulatorService.class);
    when(emulatorService.getGameEmulator(anyInt())).thenReturn(emulator);
    lenient().when(emulator.getBackglassDirectory()).thenReturn(folder.toString());
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    ReflectionTestUtils.setField(service, "emulatorService", emulatorService);
    ReflectionTestUtils.setField(service, "vpxSettingsService", vpxSettingsService);
  }

  private B2SDmdLayout layout(B2SDmdDisplay... displays) {
    B2SDmdLayout layout = new B2SDmdLayout();
    layout.setEmulatorId(1);
    layout.setFileName(NAME);
    layout.setLastModified(file.lastModified());
    layout.setDisplays(List.of(displays));
    return layout;
  }

  @Test
  void theBackupKeepsTheFileWithoutDmds() throws Exception {
    // left over from another backglass
    Files.writeString(backup.toPath(), "older backup", StandardCharsets.UTF_8);

    service.saveDmdLayout(table, layout(new B2SDmdDisplay(B2SDmdDisplay.NEW, true, 1, 2, 128, 32)));
    assertThat(Files.readString(backup.toPath())).isEqualTo(ORIGINAL);

    service.saveDmdLayout(table, layout(new B2SDmdDisplay(0, true, 10, 20, 256, 64)));
    assertThat(Files.readString(backup.toPath())).isEqualTo(ORIGINAL);
    assertThat(service.getDirectB2SData(1, NAME).getDmdDisplayList()).extracting(B2SDmdDisplay::toString)
        .containsExactly("ScoreView[0: 10,20 256x64]");
  }

  @Test
  void aFileChangedMeanwhileIsNotOverwritten() throws Exception {
    B2SDmdLayout layout = layout(new B2SDmdDisplay(B2SDmdDisplay.NEW, true, 1, 2, 128, 32));
    assertThat(file.setLastModified(file.lastModified() - 10_000)).isTrue();

    assertThatThrownBy(() -> service.saveDmdLayout(table, layout)).isInstanceOf(VPinStudioException.class);
    assertThat(Files.readString(file.toPath())).isEqualTo(ORIGINAL);
    assertThat(backup).doesNotExist();
  }

  @Test
  void hidingTheScoreViewOnlyChangesTheTableIni() throws Exception {
    B2SDmdLayout layout = layout();
    layout.setScoreViewHidden(true);

    when(vpxSettingsService.isVpxRunning()).thenReturn(true);
    assertThatThrownBy(() -> service.saveDmdLayout(table, layout)).isInstanceOf(VPinStudioException.class);
    verify(vpxSettingsService, never()).setTableIniValue(any(), any(), any(), any());

    when(vpxSettingsService.isVpxRunning()).thenReturn(false);
    service.saveDmdLayout(table, layout);
    verify(vpxSettingsService).setTableIniValue(table, "ScoreView", "ScoreViewOutput", "0");
    assertThat(Files.readString(file.toPath())).isEqualTo(ORIGINAL);
    assertThat(backup).doesNotExist();

    when(vpxSettingsService.getTableIniValue(table, "ScoreView", "ScoreViewOutput")).thenReturn("0");
    service.saveDmdLayout(table, layout());
    verify(vpxSettingsService).setTableIniValue(table, "ScoreView", "ScoreViewOutput", null);
  }

  @Test
  void theTableIniDecidesIfTheScoreViewIsChecked() {
    DirectB2SDetail detail = new DirectB2SDetail();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(true);
    when(vpxSettingsService.getCachedIniValues(emulator))
        .thenReturn(Map.of("scoreview", Map.of("scoreviewoutput", "1", "priority.nixie", "20", "priority.b2s", "10")));

    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, emulator, table);
    assertThat(detail.isB2sScoreViewHidden()).isTrue();

    detail = new DirectB2SDetail();
    when(vpxSettingsService.getTableIniValue(table, "ScoreView", "ScoreViewOutput")).thenReturn("0");
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, emulator, table);
    assertThat(detail.isB2sScoreViewHidden()).isFalse();
    assertThat(detail.isB2sScoreView()).isFalse();
  }

  @Test
  void pluginDmdNeedsVpx109AndBothPlugins() {
    Game game = mock(Game.class);
    when(vpxSettingsService.isPluginEnabled(any(), any())).thenReturn(true);

    when(emulator.getEmulatorVersion()).thenReturn("10.8.0");
    assertThat(service.isPluginDmd(game)).isFalse();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    assertThat(service.isPluginDmd(game)).isTrue();
    when(vpxSettingsService.isPluginEnabled(emulator, "PinMAME")).thenReturn(false);
    assertThat(service.isPluginDmd(game)).isFalse();
    assertThat(service.isPluginDmd(null)).isFalse();
  }

  @Test
  void screenResIsIgnoredByTheB2SPlugin() throws Exception {
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.8.0");
    assertThat(service.isScreenResIgnored(1, null)).isFalse();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    assertThat(service.isScreenResIgnored(1, null)).isTrue();

    // the table ini wins
    Game game = mock(Game.class);
    File ini = folder.resolve("table.ini").toFile();
    when(game.getEffectiveIniFile()).thenReturn(ini);
    assertThat(service.isScreenResIgnored(1, game)).isTrue();
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = 0\n", StandardCharsets.UTF_8);
    assertThat(service.isScreenResIgnored(1, game)).isFalse();

    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = 1\n", StandardCharsets.UTF_8);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(false);
    assertThat(service.isScreenResIgnored(1, null)).isFalse();
    assertThat(service.isScreenResIgnored(1, game)).isTrue();
  }
}
