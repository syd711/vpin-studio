package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.server.VPinStudioException;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;

import static de.mephisto.vpin.server.VPinStudioServer.Features;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The table settings of backglasses that are shown by the B2S plugin of VPX 10.9 or, if it is disabled, by the B2S server.
 */
class BackglassServicePluginSettingsTest {
  private static final String XML = "<B2STableSettings><rom1><HideGrill>0</HideGrill><DualMode>1</DualMode></rom1></B2STableSettings>";

  @TempDir
  Path folder;

  private final BackglassService service = new BackglassService();
  private final VpxSettingsService vpxSettingsService = mock(VpxSettingsService.class);
  private final GameEmulator emulator = mock(GameEmulator.class);
  private final Game game = mock(Game.class);
  private File ini;
  private File xml;

  @BeforeEach
  void setUp() throws Exception {
    ini = folder.resolve("table.ini").toFile();
    xml = folder.resolve("B2STableSettings.xml").toFile();
    Files.writeString(xml.toPath(), XML);

    EmulatorService emulatorService = mock(EmulatorService.class);
    when(emulatorService.getGameEmulator(anyInt())).thenReturn(emulator);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    when(emulator.getBackglassDirectory()).thenReturn(folder.toString());
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getEffectiveIniFile()).thenReturn(ini);
    when(game.prepareTableIniFile()).thenReturn(ini);
    ReflectionTestUtils.setField(service, "emulatorService", emulatorService);
    ReflectionTestUtils.setField(service, "vpxSettingsService", vpxSettingsService);
    ReflectionTestUtils.setField(service, "backglassServerFolder", folder.toFile());

    DirectB2STableSettings entry = new DirectB2STableSettings();
    entry.setRom("rom1");
    entry.setHideGrill(0);
    entry.setHideB2SBackglass(true);
    entry.setHideB2SDMD(true);
    ReflectionTestUtils.setField(service, "cacheB2STableSettings", new java.util.concurrent.ConcurrentHashMap<>(Map.of("rom1", entry)));
    pluginEnabled(true);
  }

  private void pluginEnabled(boolean enabled) {
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(enabled);
  }

  @Test
  void thePluginSettingsAreOnlySavedInTheTableIni() throws Exception {
    when(game.getRom()).thenReturn("rom1");
    DirectB2STableSettings settings = service.getTableSettings(game);
    assertThat(settings.isPluginUsed()).isTrue();
    assertThat(settings.getHideGrill()).isEqualTo(2);

    settings.setDualMode(2);
    service.saveTableSettings(game, settings);

    // shared with the tables of older VPX versions
    assertThat(Files.readString(xml.toPath())).isEqualTo(XML);
    assertThat(service.getTableSettings(game).getDualMode()).isEqualTo(2);

    settings.setDualMode(0);
    service.saveTableSettings(game, settings);
    assertThat(Files.readString(ini.toPath())).doesNotContain("DualMode");
  }

  @Test
  void theTableIniIsNotWritableWhileVpxIsRunning() throws Exception {
    service.checkTableSettingsWritable(game);
    when(vpxSettingsService.isVpxRunning()).thenReturn(true);
    assertThatThrownBy(() -> service.checkTableSettingsWritable(game)).isInstanceOf(VPinStudioException.class);

    // the B2S server reads its own file
    pluginEnabled(false);
    service.checkTableSettingsWritable(game);
  }

  @Test
  void theStandaloneServerSettingsAreNotSavedWhileVpxIsRunning() {
    boolean standalone = Features.IS_STANDALONE;
    Features.IS_STANDALONE = true;
    try {
      when(vpxSettingsService.isVpxRunning()).thenReturn(true);
      assertThatThrownBy(() -> service.saveServerSettings(new DirectB2ServerSettings())).isInstanceOf(VPinStudioException.class).hasMessageContaining("VPX is running");
    }
    finally {
      Features.IS_STANDALONE = standalone;
    }
  }

  @Test
  void thePluginIgnoresTheHiddenStatesOfTheServer() {
    when(game.getRom()).thenReturn("rom1");
    assertThat(service.getTableSettings(game).isHideB2SBackglass()).isFalse();
    assertThat(service.getTableSettings(game).isHideB2SDMD()).isFalse();
    assertThat(service.getStoredTableSettings(game).isHideB2SBackglass()).isTrue();
  }

  @Test
  void aDisabledPluginLeavesTheBackglassToTheServer() throws Exception {
    when(game.getRom()).thenReturn("rom1");
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = 0\nShowGrill = 0\n", StandardCharsets.UTF_8);
    String before = Files.readString(ini.toPath());

    DirectB2STableSettings settings = service.getTableSettings(game);
    assertThat(settings.isPluginUsed()).isFalse();
    assertThat(settings.getHideGrill()).isEqualTo(0);
    assertThat(settings.isHideB2SBackglass()).isTrue();
    assertThat(Files.readString(ini.toPath())).isEqualTo(before);
  }

  @Test
  void onlyThePluginSupportsTablesWithoutRom() throws Exception {
    DirectB2STableSettings settings = service.getTableSettings(game);
    settings.setHideGrill(0);
    service.saveTableSettings(game, settings);
    assertThat(service.getTableSettings(game).getHideGrill()).isEqualTo(0);

    pluginEnabled(false);
    assertThat(service.getTableSettings(game)).isNull();
    assertThatThrownBy(() -> service.saveTableSettings(game, settings)).isInstanceOf(VPinStudioException.class);
    assertThat(Files.readString(xml.toPath())).isEqualTo(XML);
  }

  @Test
  void thePreviewCropsTheGrillLikeThePlugin() throws Exception {
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", png);
    String image = Base64.getEncoder().encodeToString(png.toByteArray());
    Files.writeString(folder.resolve("table.directb2s"), "<DirectB2SData Version=\"1.27\"><Name Value=\"Test\"/>"
        + "<GrillHeight Value=\"10\"/><Images><BackglassImage Value=\"" + image + "\"/></Images></DirectB2SData>");
    DirectB2SData data = service.getDirectB2SData(1, "table.directb2s");
    assertThat(data.getGrillHeight()).isEqualTo(10);

    // the default of the plugin
    assertThat(previewHeight(data)).isEqualTo(20);

    when(vpxSettingsService.getCachedIniValues(emulator)).thenReturn(Map.of("plugin.b2s", Map.of("showgrill", "1")));
    assertThat(previewHeight(data)).isEqualTo(30);

    // the table ini wins
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nShowGrill = 0\n", StandardCharsets.UTF_8);
    assertThat(previewHeight(data)).isEqualTo(20);
  }

  private int previewHeight(DirectB2SData data) throws Exception {
    return ImageIO.read(new ByteArrayInputStream(service.getPreviewBackground(data, game, true))).getHeight();
  }

  @Test
  void b2sProFilesNeedTheProPlugin() {
    assertThat(isB2SProUnsupported()).isTrue();
    when(vpxSettingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(true);
    assertThat(isB2SProUnsupported()).isFalse();
  }

  @Test
  void theProPluginReplacesTheB2SPlugin() throws Exception {
    pluginEnabled(false);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(true);
    when(game.getRom()).thenReturn("rom1");
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nDualMode = 1\n", StandardCharsets.UTF_8);

    assertThat(service.isB2SPluginUsed(1, game)).isTrue();
    assertThat(isB2SProUnsupported()).isFalse();
    DirectB2STableSettings settings = service.getTableSettings(game);
    assertThat(settings.isPluginUsed()).isTrue();
    assertThat(settings.getDualMode()).isEqualTo(0);

    settings.setDualMode(2);
    service.saveTableSettings(game, settings);
    assertThat(Files.readString(ini.toPath())).containsSubsequence("[Plugin.B2S]", "DualMode = 1", "[Plugin.B2SPro]", "DualMode = 2");
    assertThat(service.getTableSettings(game).getDualMode()).isEqualTo(2);
  }

  @Test
  void theLegacyPluginReplacesTheB2SPlugin() throws Exception {
    pluginEnabled(false);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2SLegacy")).thenReturn(true);
    when(game.getRom()).thenReturn("rom1");

    assertThat(service.isB2SPluginUsed(1, game)).isTrue();
    assertThat(isB2SProUnsupported()).isTrue();
    DirectB2STableSettings settings = service.getTableSettings(game);
    assertThat(settings.isPluginUsed()).isTrue();
    assertThat(settings.isLedTypeSupported()).isFalse();

    settings.setHideGrill(1);
    service.saveTableSettings(game, settings);
    assertThat(Files.readString(ini.toPath())).contains("[Plugin.B2SLegacy]", "B2SHideGrill = 1").doesNotContain("ShowGrill");
    assertThat(service.getTableSettings(game).getHideGrill()).isEqualTo(1);

    // inactive as long as the B2S plugin is enabled
    pluginEnabled(true);
    assertThat(service.getTableSettings(game).isLedTypeSupported()).isTrue();
  }

  private boolean isB2SProUnsupported() {
    return Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(service, "isB2SProUnsupported", emulator, game));
  }
}
