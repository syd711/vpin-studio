package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.VpxPluginSettings;
import de.mephisto.vpin.restclient.vpx.VpxPluginSettings.Setting;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VpxPluginSettingsServiceTest {
  private static final String URL = "ws://127.0.0.1:8089/dmd";

  @TempDir
  Path tempDir;

  private final VpxSettingsService settingsService = mock(VpxSettingsService.class);
  private final VPXService vpxService = mock(VPXService.class);
  private final VpxPluginsService pluginsService = mock(VpxPluginsService.class);
  private final DMDDeviceIniService dmdDeviceIniService = mock(DMDDeviceIniService.class);
  private final GameEmulator emulator = mock(GameEmulator.class);
  private final VpxPlugins.Plugin dmdUtil = new VpxPlugins.Plugin();
  private final VpxPluginSettingsService service = new VpxPluginSettingsService();
  private Path ini;

  @BeforeEach
  void setUp() throws Exception {
    ReflectionTestUtils.setField(service, "vpxSettingsService", settingsService);
    ReflectionTestUtils.setField(service, "vpxPluginsService", pluginsService);
    ReflectionTestUtils.setField(service, "vpxService", vpxService);
    ReflectionTestUtils.setField(service, "dmdDeviceIniService", dmdDeviceIniService);
    ReflectionTestUtils.setField(service, "systemService", mock(SystemService.class));
    ini = tempDir.resolve("VPinballX.ini");
    // VPX writes the keys without a value until they are changed
    Files.writeString(ini, "[Player]\r\nVolume = 50\r\n\r\n[Plugin.DMDUtil]\r\nEnable = \r\n\r\n[Plugin.PinMAME]\r\nCheat = \r\n");
    when(settingsService.findIniFile(emulator)).thenReturn(ini.toFile());
    when(vpxService.getVPXFile()).thenReturn(ini.toFile());
    when(dmdDeviceIniService.getWebSocketUrl()).thenReturn(URL);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    dmdUtil.setId("DMDUtil");
    dmdUtil.setInstalled(true);
    VpxPlugins plugins = new VpxPlugins();
    plugins.getPlugins().add(dmdUtil);
    when(pluginsService.getPlugins(emulator)).thenReturn(plugins);
  }

  @Test
  void defaultsOfThePlugins() throws Exception {
    VpxPluginSettings settings = service.getSettings(emulator);
    assertThat(settings.isB2sEnabled()).isTrue();
    assertThat(settings.isHideGrill()).isTrue();
    assertThat(settings.getDualMode()).isEqualTo(1);
    assertThat(settings.getUsedLedType()).isZero();
    assertThat(settings.isPinMameEnabled()).isTrue();
    assertThat(settings.isCheat()).isFalse();
    assertThat(settings.isDmdUtilInstalled()).isTrue();
    assertThat(settings.isDmdStream()).isFalse();
  }

  @Test
  void updatesTheSections() throws Exception {
    assertThat(service.update(emulator, Setting.HideGrill, 0).isHideGrill()).isFalse();
    assertThat(service.update(emulator, Setting.DualMode, 2).getDualMode()).isEqualTo(2);
    assertThat(service.update(emulator, Setting.UsedLedType, 1).getUsedLedType()).isEqualTo(1);
    assertThat(service.update(emulator, Setting.Cheat, 1).isCheat()).isTrue();
    assertThat(Files.readString(ini)).contains("Volume = 50", "[Plugin.B2S]", "ShowGrill = 1", "DualMode = 2", "UsedLEDType = 1", "Cheat = 1");
  }

  @Test
  void theProPluginHasItsOwnSection() throws Exception {
    Files.writeString(ini, "[Plugin.B2S]\nEnable = 0\nDualMode = 2\n");
    assertThat(service.getSettings(emulator).isB2sEnabled()).isFalse();

    when(settingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(true);
    VpxPluginSettings settings = service.update(emulator, Setting.HideGrill, 0);
    assertThat(settings.isB2sEnabled()).isTrue();
    assertThat(settings.isHideGrill()).isFalse();
    assertThat(settings.getDualMode()).isEqualTo(1);
    assertThat(Files.readString(ini)).containsSubsequence("[Plugin.B2S]", "DualMode = 2", "[Plugin.B2SPro]", "ShowGrill = 1");
  }

  @Test
  void theLegacyPluginHasItsOwnKeys() throws Exception {
    Files.writeString(ini, "[Plugin.B2S]\nEnable = 0\n");
    when(settingsService.isPluginEnabled(emulator, "B2SLegacy")).thenReturn(true);
    VpxPluginSettings settings = service.getSettings(emulator);
    assertThat(settings.isB2sEnabled()).isTrue();
    assertThat(settings.isHideGrill()).isFalse();
    assertThat(settings.isLedTypeSupported()).isFalse();

    assertThat(service.update(emulator, Setting.HideGrill, 1).isHideGrill()).isTrue();
    assertThat(service.update(emulator, Setting.DualMode, 2).getDualMode()).isEqualTo(2);
    assertThat(Files.readString(ini)).containsSubsequence("[Plugin.B2SLegacy]", "B2SHideGrill = 1").contains("B2SDualMode = 2");
    assertThatThrownBy(() -> service.update(emulator, Setting.UsedLedType, 1)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void dmdStream() throws Exception {
    VpxPluginSettings settings = service.update(emulator, Setting.DmdStream, 1);
    assertThat(settings.isDmdStream()).isTrue();
    assertThat(settings.getDmdStreamUrl()).isEqualTo(URL);
    assertThat(settings.isDmdStreamUrlInvalid()).isFalse();
    assertThat(Files.readString(ini)).contains("Enable = 1", "DMDExtStream = 1", "DMDExtStreamUrl = " + URL);

    settings = service.update(emulator, Setting.DmdStream, 0);
    assertThat(settings.isDmdStream()).isFalse();
    assertThat(Files.readString(ini)).contains("Enable = 1", "DMDExtStream = 0");
  }

  @Test
  void dmdStreamToAnotherReceiver() throws Exception {
    Files.writeString(ini, "[Plugin.DMDUtil]\nEnable = 1\nDMDExtStream = 1\n");
    VpxPluginSettings settings = service.getSettings(emulator);
    assertThat(settings.isDmdStream()).isTrue();
    assertThat(settings.getDmdStreamUrl()).isEqualTo("ws://127.0.0.1/dmd");
    assertThat(settings.isDmdStreamUrlInvalid()).isTrue();
  }

  @Test
  void nothingIsChangedIfNotPossible() throws Exception {
    String before = Files.readString(ini);
    dmdUtil.setInstalled(false);
    assertThatThrownBy(() -> service.update(emulator, Setting.DmdStream, 1)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> service.update(emulator, Setting.DualMode, 0)).isInstanceOf(IllegalArgumentException.class);
    when(settingsService.isVpxRunning()).thenReturn(true);
    assertThatThrownBy(() -> service.update(emulator, Setting.Cheat, 1)).isInstanceOf(IllegalStateException.class);
    assertThat(Files.readString(ini)).isEqualTo(before);

    when(settingsService.isVpxRunning()).thenReturn(false);
    Files.delete(ini);
    assertThat(service.getSettings(emulator).getIniFile()).isNull();
    assertThatThrownBy(() -> service.update(emulator, Setting.Cheat, 1)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void rejectsOlderVersions() {
    when(emulator.getEmulatorVersion()).thenReturn("10.8.0");
    assertThatThrownBy(() -> service.getSettings(emulator)).isInstanceOf(IllegalArgumentException.class);
  }
}
