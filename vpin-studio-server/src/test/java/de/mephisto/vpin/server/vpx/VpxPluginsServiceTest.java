package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

public class VpxPluginsServiceTest {

  @TempDir
  Path tempDir;

  private VpxPluginsService service;
  private GameEmulator emulator;
  private boolean vpxRunning;

  @BeforeEach
  void setUp() {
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
    service = new VpxPluginsService();
    ReflectionTestUtils.setField(service, "vpxSettingsService", settingsService);
    emulator = mock(GameEmulator.class);
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7468");
    lenient().when(emulator.getInstallationFolder()).thenReturn(tempDir.resolve("vpx").toFile());
  }

  private void write(String relative, String text) throws Exception {
    Path file = tempDir.resolve(relative);
    Files.createDirectories(file.getParent());
    Files.writeString(file, text);
  }

  @Test
  void setPluginEnabled_doesNotChangeTheIniOfAnOlderVersion() throws Exception {
    write("vpx/plugins/pup/plugin.cfg", "[configuration]\nid = \"PUP\"\nname = \"PUP\"\n");
    write("appdata/VPinballX/VPinballX.ini", "[Plugin.PUP]\nEnable = 0\n");

    assertThat(service.getPlugins(emulator).isIniExists()).isTrue();
    assertThat(service.getPlugins(emulator).isIniCreated()).isFalse();
    assertThatThrownBy(() -> service.setPluginEnabled(emulator, "PUP", true)).isInstanceOf(IllegalStateException.class).hasMessageContaining("Start VPX once");
    assertThat(Files.readString(tempDir.resolve("appdata/VPinballX/VPinballX.ini"))).isEqualTo("[Plugin.PUP]\nEnable = 0\n");
  }

  @Test
  void readsPluginsOfIni() throws Exception {
    write("vpx/plugins/pup/plugin.cfg", "[configuration]\nid = \"PUP\"\nname = \"Pin Up Player\"\ndescription = \"Videos\"\nversion = \"1.0\"\n\n[libraries]\n");
    write("vpx/plugins/dmdutil/plugin.cfg", "[configuration]\nid = \"DMDUtil\"\nname = \"DMDUtil\"\n");
    write("appdata/VPinballX/10.9/plugins/dof/plugin.cfg", "[configuration]\nid = \"DOF\"\nname = \"DOF\"\n");
    write("appdata/VPinballX/10.9/VPinballX.ini", "[Player]\r\nFoo = 1\r\n[Plugin.B2SLegacy]\r\nEnable = \r\n[Plugin.DMDUtil]\r\nEnable =\r\n"
        + "[Plugin.PUP]\r\n; comment\r\nEnable = \r\nMainVol = \r\nPUPFolder = C:\\PinUPSystem\r\n[Plugin.dof]\r\nEnable = 1\r\n");

    VpxPlugins plugins = service.getPlugins(emulator);

    assertThat(plugins.isIniExists()).isTrue();
    // enabled, disabled, not installed
    assertThat(plugins.getPlugins()).extracting(VpxPlugins.Plugin::getId).containsExactly("dof", "PUP", "DMDUtil", "B2SLegacy");
    assertThat(plugins.getPlugins()).extracting(VpxPlugins.Plugin::isEnabled).containsExactly(true, true, false, false);
    assertThat(plugins.getPlugins()).extracting(VpxPlugins.Plugin::isInstalled).containsExactly(true, true, true, false);

    VpxPlugins.Plugin pup = plugins.getPlugins().get(1);
    assertThat(pup.getName()).isEqualTo("Pin Up Player");
    assertThat(pup.getDescription()).isEqualTo("Videos");
    assertThat(pup.getSettings()).extracting(VpxPlugins.Setting::getKey).containsExactly("Enable", "MainVol", "PUPFolder");
    assertThat(pup.getSettings()).extracting(VpxPlugins.Setting::getValue).containsExactly("", "", "C:\\PinUPSystem");
  }

  @Test
  void enablesAndDisablesPlugins() throws Exception {
    String ini = "appdata/VPinballX/10.9/VPinballX.ini";
    write("vpx/plugins/pup/plugin.cfg", "[configuration]\nid = \"PUP\"\nname = \"PUP\"\n");
    write("vpx/plugins/dof/plugin.cfg", "[configuration]\nid = \"DOF\"\nname = \"DOF\"\n");
    write(ini, "[Plugin.PUP]\r\nEnable = \r\nMainVol = 5\r\n[Plugin.DOF]\r\nDOFPath = x\r\n[Plugin.Old]\r\nEnable = 0\r\n");

    // already the default of VPX, nothing is written
    service.setPluginEnabled(emulator, "PUP", true);
    assertThat(Files.readString(tempDir.resolve(ini))).startsWith("[Plugin.PUP]\r\nEnable = \r\n");

    service.setPluginEnabled(emulator, "pup", false);
    service.setPluginEnabled(emulator, "DOF", true);
    assertThat(Files.readString(tempDir.resolve(ini)))
        .isEqualTo("[Plugin.PUP]\r\nEnable = 0\r\nMainVol = 5\r\n[Plugin.DOF]\r\nDOFPath = x\r\nEnable = 1\r\n[Plugin.Old]\r\nEnable = 0\r\n");
    assertThat(service.getPlugins(emulator).getPlugins()).filteredOn(VpxPlugins.Plugin::isEnabled)
        .extracting(VpxPlugins.Plugin::getId).containsExactly("DOF");

    assertThatThrownBy(() -> service.setPluginEnabled(emulator, "Old", true)).isInstanceOf(IllegalArgumentException.class);
    vpxRunning = true;
    assertThatThrownBy(() -> service.setPluginEnabled(emulator, "PUP", true)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void listsAndEnablesInstalledPluginsWithoutSection() throws Exception {
    String ini = "appdata/VPinballX/10.9/VPinballX.ini";
    write("vpx/plugins/dof/plugin.cfg", "[configuration]\nid = \"DOF\"\nname = \"DOF\"\n");
    write("vpx/plugins/b2s/plugin.cfg", "[configuration]\nid = \"B2S\"\nname = \"B2S\"\n");
    write(ini, "[Player]\r\nFoo = 1\r\n");

    assertThat(service.getPlugins(emulator).getPlugins()).extracting(p -> p.getId() + p.isEnabled() + p.isInstalled())
        .containsExactly("B2Struetrue", "DOFfalsetrue");

    service.setPluginEnabled(emulator, "DOF", true);
    assertThat(Files.readString(tempDir.resolve(ini))).startsWith("[Player]\r\nFoo = 1\r\n").contains("[Plugin.DOF]\r\nEnable = 1\r\n");
    assertThat(service.getPlugins(emulator).getPlugins()).allMatch(VpxPlugins.Plugin::isEnabled);
  }

  @Test
  void withoutIni() throws Exception {
    VpxPlugins plugins = service.getPlugins(emulator);
    assertThat(plugins.isIniExists()).isFalse();
    assertThat(plugins.getIniPath()).endsWith("VPinballX.ini");
    assertThat(plugins.getPlugins()).isEmpty();
  }

  @Test
  void pluginsTabVersions() {
    assertThat(VpxVersions.isVpx109("10.9.0.7468")).isTrue();
    assertThat(VpxVersions.isVpx109("10.10.0")).isTrue();
    assertThat(VpxVersions.isVpx109("10.8.1.3788")).isFalse();
    assertThat(VpxVersions.isVpx109(null)).isFalse();
  }
}
