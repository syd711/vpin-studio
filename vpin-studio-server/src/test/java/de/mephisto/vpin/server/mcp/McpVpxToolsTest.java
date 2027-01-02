package de.mephisto.vpin.server.mcp;

import de.mephisto.vpin.restclient.mcp.McpToolGroup;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Code;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.vpx.VpxPluginsService;
import de.mephisto.vpin.server.vpx.VpxSettingsCheckService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class McpVpxToolsTest {

  @Mock
  private EmulatorService emulatorService;

  @Mock
  private GameService gameService;

  @Mock
  private VpxSettingsCheckService vpxSettingsCheckService;

  @Mock
  private VpxPluginsService vpxPluginsService;

  @InjectMocks
  private McpVpxTools tools;

  private final GameEmulator emulator = mock(GameEmulator.class);
  private final VpxSettingsCheck check = new VpxSettingsCheck();

  @BeforeEach
  void setUp() {
    when(emulator.getId()).thenReturn(1);
    when(emulator.getName()).thenReturn("VPX");
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7600");
    when(emulatorService.getGameEmulator(1)).thenReturn(emulator);
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));
    when(vpxSettingsCheckService.check(eq(emulator), any())).thenReturn(check);
  }

  @Test
  void listsTheFindingsWithTheirFix() throws Exception {
    check.getFindings().add(new VpxSettingsCheck.Finding(Code.INPUT_SETTINGS_LEGACY, List.of("2", "C:\\VPinballX.ini", "Lockbar: H\nStart: 2")));
    check.getFindings().add(new VpxSettingsCheck.Finding(Code.INPUT_SENSORS_UNSET, List.of()));
    check.getFindings().add(new VpxSettingsCheck.Finding(Code.SHARED_PUP_UNUSED, List.of("3")));

    String result = String.valueOf(call("check_vpx_settings", Map.of()));
    assertThat(result).contains("INPUT_SETTINGS_LEGACY", "2 settings of C:\\VPinballX.ini", "fix=Lockbar: H\nStart: 2", "INPUT_SENSORS_UNSET", "3 tables have");
    assertThatThrownBy(() -> call("check_vpx_settings", Map.of("emulatorId", 99))).isInstanceOf(McpToolException.class);
  }

  /** all codes need a text, and only the ones with a fix may be offered */
  @Test
  void everyCodeHasATextAndMatchingFix() {
    List<String> args = List.of("1", "2", "3");
    for (Code code : Code.values()) {
      assertThat(McpVpxTools.getMessage(new VpxSettingsCheck.Finding(code, args))).as(code.name()).isNotEqualTo("1, 2, 3");
      assertThat(McpVpxTools.isFixSupported(code)).as(code.name())
          .isEqualTo(VpxSettingsCheck.getFixDescription(code, args) != null || code == Code.RENDERER_PRIORITY_TIE);
    }
  }

  @Test
  void fixesASetting() throws Exception {
    when(vpxSettingsCheckService.fix(emulator, Code.DOF_PLUGIN_OFF)).thenReturn(true);
    call("fix_vpx_setting", Map.of("emulatorId", 1, "code", "DOF_PLUGIN_OFF"));
    verify(vpxSettingsCheckService).fix(emulator, Code.DOF_PLUGIN_OFF);

    assertThatThrownBy(() -> call("fix_vpx_setting", Map.of("emulatorId", 1, "code", "SOUND_DEVICE_INVALID"))).hasMessageContaining("does not have");
    assertThatThrownBy(() -> call("fix_vpx_setting", Map.of("emulatorId", 1, "code", "INI_IGNORED"))).hasMessageContaining("no automatic fix");
    assertThatThrownBy(() -> call("fix_vpx_setting", Map.of("emulatorId", 1, "code", "NOPE"))).hasMessageContaining("Unknown code");
    when(vpxSettingsCheckService.fix(emulator, Code.INPUT_SETTINGS_LEGACY)).thenThrow(new IllegalStateException("VPX is running"));
    assertThatThrownBy(() -> call("fix_vpx_setting", Map.of("emulatorId", 1, "code", "INPUT_SETTINGS_LEGACY")))
        .isInstanceOf(McpToolException.class).hasMessage("VPX is running");
  }

  @Test
  void listsAndSwitchesPlugins() throws Exception {
    VpxPlugins plugins = new VpxPlugins();
    VpxPlugins.Plugin plugin = new VpxPlugins.Plugin();
    plugin.setId("DOF");
    plugin.setInstalled(true);
    plugin.getSettings().add(new VpxPlugins.Setting("DOFPath", "C:\\dof"));
    plugin.getSettings().add(new VpxPlugins.Setting("ApiKey", "hidden-value"));
    plugins.getPlugins().add(plugin);
    when(vpxPluginsService.getPlugins(emulator)).thenReturn(plugins);

    assertThat(String.valueOf(call("list_vpx_plugins", Map.of("emulatorId", 1)))).contains("C:\\dof", McpSecrets.MASK).doesNotContain("hidden-value");
    call("set_vpx_plugin_enabled", Map.of("emulatorId", 1, "pluginId", "DOF", "enabled", true));
    verify(vpxPluginsService).setPluginEnabled(emulator, "DOF", true);

    when(emulator.getEmulatorVersion()).thenReturn("10.8.0");
    assertThatThrownBy(() -> call("set_vpx_plugin_enabled", Map.of("emulatorId", 1, "pluginId", "DOF", "enabled", true))).hasMessageContaining("10.9");
    verify(vpxPluginsService, times(1)).setPluginEnabled(any(), anyString(), anyBoolean());
  }

  @Test
  void changesBelongToTheSettingsGroup() {
    assertThat(tools.getTools()).filteredOn(t -> t.group() != null).extracting(McpTool::name)
        .containsExactlyInAnyOrder("fix_vpx_setting", "set_vpx_plugin_enabled");
    assertThat(tools.getTools()).filteredOn(t -> t.group() != null).extracting(McpTool::group).containsOnly(McpToolGroup.SETTINGS);
  }

  private Object call(String name, Map<String, Object> args) throws Exception {
    return tools.getTools().stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow().handler().apply(new McpArguments(args));
  }
}
