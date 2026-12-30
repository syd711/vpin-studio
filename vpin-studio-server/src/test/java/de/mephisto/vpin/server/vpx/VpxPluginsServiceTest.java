package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.directb2s.TableBackglassPlugin;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class VpxPluginsServiceTest {

  @TempDir
  Path tempDir;

  private VpxPluginsService service;
  private VpxSettingsService settingsService;
  private GameEmulator emulator;
  private final FrontendService frontendService = mock(FrontendService.class);
  private boolean vpxRunning;

  @BeforeEach
  void setUp() {
    settingsService = new VpxSettingsService() {
      @Override
      File appData() {
        return tempDir.resolve("appdata").toFile();
      }

      @Override
      public boolean isVpxRunning() {
        return vpxRunning;
      }
    };
    ReflectionTestUtils.setField(settingsService, "frontendService", frontendService);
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
  void hidesTheCoreOfVpx() throws Exception {
    write("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.vpx]\nEnable = \n[Plugin.PUP]\nEnable = \n");
    assertThat(service.getPlugins(emulator).getPlugins()).extracting(VpxPlugins.Plugin::getId).containsExactly("PUP");
  }

  @Test
  void findsRenamedPlugins() throws Exception {
    write("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.ScoreView]\nEnable = 1\n[Plugin.Old]\nEnable = 1\n");
    assertThat(findRenamedPlugin("ScoreView")).isNull();

    write("vpx/plugins/nixie/plugin.cfg", "[configuration]\nid = \"Nixie\"\nname = \"Nixie\"\n");
    assertThat(findRenamedPlugin("ScoreView").getId()).isEqualTo("Nixie");
    assertThat(findRenamedPlugin("Old")).isNull();
    assertThat(findRenamedPlugin("Nixie")).isNull();

    // an older VPX version
    write("vpx/plugins/scoreview/plugin.cfg", "[configuration]\nid = \"ScoreView\"\nname = \"ScoreView\"\n");
    assertThat(findRenamedPlugin("ScoreView")).isNull();
  }

  @Test
  void findsTheReplacementOfRemovedPlugins() throws Exception {
    write("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.PinUpEvents]\nEnable = \n");
    assertThat(VpxPlugins.getReplacementOfRemovedPlugin(service.getPlugins(emulator).getPlugins().getFirst())).isEqualTo("PUP");

    // an older VPX version
    write("vpx/plugins/pinup-events/plugin.cfg", "[configuration]\nid = \"PinUpEvents\"\n");
    assertThat(VpxPlugins.getReplacementOfRemovedPlugin(service.getPlugins(emulator).getPlugins().getFirst())).isNull();
  }

  private VpxPlugins.Plugin findRenamedPlugin(String id) throws Exception {
    VpxPlugins plugins = service.getPlugins(emulator);
    return plugins.findRenamedPlugin(plugins.getPlugins().stream().filter(p -> p.getId().equals(id)).findFirst().orElseThrow());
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
  void theBackglassPluginsReplaceEachOther() throws Exception {
    String ini = "appdata/VPinballX/10.9/VPinballX.ini";
    write("vpx/plugins/b2s/plugin.cfg", "[configuration]\nid = \"B2S\"\nname = \"B2S\"\n");
    write("vpx/plugins/b2spro/plugin.cfg", "[configuration]\nid = \"B2SPro\"\nname = \"B2S Pro\"\n");
    write(ini, "[Plugin.B2S]\nEnable = \n[Plugin.B2SPro]\nEnable = \n");
    assertThat(enabledPlugins()).containsExactly("B2S");

    service.setPluginEnabled(emulator, "B2SPro", true);
    assertThat(enabledPlugins()).containsExactly("B2SPro");
    service.setPluginEnabled(emulator, "B2S", true);
    assertThat(enabledPlugins()).containsExactly("B2S");

    // both enabled in VPX
    write(ini, "[Plugin.B2SPro]\nEnable = 1\n");
    assertThat(service.getPlugins(emulator).hasBackglassPluginConflict()).isTrue();
    service.setPluginEnabled(emulator, "B2S", false);
    assertThat(enabledPlugins()).containsExactly("B2SPro");
    assertThat(service.getPlugins(emulator).hasBackglassPluginConflict()).isFalse();
    assertThat(service.getPlugins(emulator).findDisabledPlugins(java.util.List.of("B2S"))).isEmpty();
  }

  @Test
  void switchingToB2SProCopiesTheTableSettings() throws Exception {
    String ini = "appdata/VPinballX/10.9/VPinballX.ini";
    write("vpx/plugins/b2s/plugin.cfg", "[configuration]\nid = \"B2S\"\n");
    write("vpx/plugins/b2spro/plugin.cfg", "[configuration]\nid = \"B2SPro\"\n");
    write(ini, "[Plugin.B2S]\nEnable = 1\n");
    write("tables/a.ini", "[Plugin.B2S]\nDualMode = 2\n");
    Game a = game("tables/a.ini");
    Game sameFolder = game("tables/a.ini");
    Game withoutIni = game("tables/b.ini");
    when(frontendService.getGamesByEmulator(anyInt())).thenReturn(java.util.List.of(a, sameFolder, withoutIni));

    service.setPluginEnabled(emulator, "B2SPro", true);
    assertThat(VpxIni.readValues(tempDir.resolve("tables/a.ini").toFile())).containsEntry("plugin.b2spro", Map.of("dualmode", "2"));
    assertThat(tempDir.resolve("tables/b.ini")).doesNotExist();

    // both enabled in VPX, the switch is completed here
    write(ini, "[Plugin.B2S]\nEnable = 1\n[Plugin.B2SPro]\nEnable = 1\n");
    write("tables/a.ini", "[Plugin.B2S]\nShowGrill = 1\n");
    service.setPluginEnabled(emulator, "B2S", false);
    assertThat(VpxIni.readValues(tempDir.resolve("tables/a.ini").toFile())).containsEntry("plugin.b2spro", Map.of("showgrill", "1"));

    // nothing is copied back
    write("tables/a.ini", "[Plugin.B2SPro]\nShowGrill = 1\n");
    service.setPluginEnabled(emulator, "B2S", true);
    assertThat(Files.readString(tempDir.resolve("tables/a.ini"))).isEqualTo("[Plugin.B2SPro]\nShowGrill = 1\n");

    // nothing is changed while VPX is running
    write("tables/a.ini", "[Plugin.B2S]\nShowGrill = 1\n");
    vpxRunning = true;
    assertThatThrownBy(() -> service.setPluginEnabled(emulator, "B2SPro", true)).isInstanceOf(IllegalStateException.class);
    assertThat(Files.readString(tempDir.resolve("tables/a.ini"))).isEqualTo("[Plugin.B2S]\nShowGrill = 1\n");
  }

  @Test
  void theLegacyPluginReplacesTheOthers() throws Exception {
    String ini = "appdata/VPinballX/10.9/VPinballX.ini";
    write("vpx/plugins/b2s/plugin.cfg", "[configuration]\nid = \"B2S\"\n");
    write("vpx/plugins/b2spro/plugin.cfg", "[configuration]\nid = \"B2SPro\"\n");
    write("vpx/plugins/b2slegacy/plugin.cfg", "[configuration]\nid = \"B2SLegacy\"\n");
    write(ini, "[Plugin.B2S]\nEnable = \n[Plugin.B2SPro]\nEnable = 1\n");
    write("tables/a.ini", "[Plugin.B2S]\nShowGrill = 0\n[Plugin.B2SPro]\nDualMode = 2\n");
    Game a = game("tables/a.ini");
    when(frontendService.getGamesByEmulator(anyInt())).thenReturn(java.util.List.of(a));
    assertThat(enabledPlugins()).containsExactlyInAnyOrder("B2S", "B2SPro");

    service.setPluginEnabled(emulator, "B2S", false);
    service.setPluginEnabled(emulator, "B2SLegacy", true);
    assertThat(enabledPlugins()).containsExactly("B2SLegacy");
    // of the plugin used before, which has got the ones of the B2S plugin
    assertThat(VpxIni.readValues(tempDir.resolve("tables/a.ini").toFile())).containsEntry("plugin.b2slegacy", Map.of("b2shidegrill", "1", "b2sdualmode", "2"));
    assertThat(service.getPlugins(emulator).hasBackglassPluginConflict()).isFalse();
    assertThat(service.getPlugins(emulator).findDisabledPlugins(java.util.List.of("B2S"))).isEmpty();
    assertThat(service.getPlugins(emulator).findDisabledPlugins(java.util.List.of("B2S", "B2SPro"))).containsExactly("B2SPro");

    service.setPluginEnabled(emulator, "B2S", true);
    assertThat(enabledPlugins()).containsExactly("B2S");
  }

  private Game game(String ini) {
    Game game = mock(Game.class);
    when(game.getEffectiveIniFile()).thenReturn(tempDir.resolve(ini).toFile());
    return game;
  }

  private Game tableGame(String table) throws Exception {
    write("tables/" + table + ".vpx", "");
    Game game = new Game();
    game.setGameFile(tempDir.resolve("tables/" + table + ".vpx").toFile());
    game.setEmulator(emulator);
    return game;
  }

  private String enabledByTable(String table) throws Exception {
    Map<String, Map<String, String>> values = VpxIni.readValues(tempDir.resolve("tables/" + table + ".ini").toFile());
    return VpxPlugins.BACKGLASS_PLUGINS.stream()
        .map(id -> values.getOrDefault("plugin." + id.toLowerCase(), Map.of()).getOrDefault("enable", "-"))
        .collect(java.util.stream.Collectors.joining());
  }

  @Test
  void aTableUsesAnotherBackglassPlugin() throws Exception {
    String ini = "appdata/VPinballX/10.9/VPinballX.ini";
    write("vpx/plugins/b2s/plugin.cfg", "[configuration]\nid = \"B2S\"\n");
    write("vpx/plugins/b2spro/plugin.cfg", "[configuration]\nid = \"B2SPro\"\n");
    write(ini, "[Plugin.B2S]\nEnable = 1\n[Plugin.B2SPro]\nEnable = 0\n");
    write("tables/a.ini", "[Plugin.B2S]\nDualMode = 2\n");
    Game a = tableGame("a");
    Game b = tableGame("b");
    when(frontendService.getGamesByEmulator(anyInt())).thenReturn(java.util.List.of(a, b));

    TableBackglassPlugin plugin = settingsService.getTableBackglassPlugin(a);
    assertThat(plugin.hasChoice()).isTrue();
    assertThat(plugin.getInstalledPlugins()).containsExactly("B2S", "B2SPro");
    assertThat(plugin.getDefaultPlugin()).isEqualTo("B2S");
    assertThat(plugin.getSelectedPlugin()).isNull();

    // all plugins get a value, the settings are copied
    settingsService.setTableBackglassPlugin(a, "B2SPro");
    assertThat(enabledByTable("a")).isEqualTo("010");
    assertThat(VpxIni.readValues(tempDir.resolve("tables/a.ini").toFile()).get("plugin.b2spro")).containsEntry("dualmode", "2");
    assertThat(settingsService.getTableBackglassPlugin(a).getSelectedPlugin()).isEqualTo("B2SPro");
    assertThat(settingsService.getTableBackglassPlugin(a).isConflict()).isFalse();

    // without an ini
    settingsService.setTableBackglassPlugin(b, null);
    assertThat(tempDir.resolve("tables/b.ini")).doesNotExist();
    settingsService.setTableBackglassPlugin(b, "B2S");
    assertThat(enabledByTable("b")).isEqualTo("100");

    // the selection survives a switch of the emulator in both directions
    service.setPluginEnabled(emulator, "B2SPro", true);
    assertThat(enabledByTable("a") + enabledByTable("b")).isEqualTo("010100");
    service.setPluginEnabled(emulator, "B2S", true);
    assertThat(enabledByTable("a") + enabledByTable("b")).isEqualTo("010100");

    settingsService.setTableBackglassPlugin(b, null);
    assertThat(enabledByTable("b")).isEqualTo("---");
    assertThat(settingsService.getTableBackglassPlugin(b).getSelectedPlugin()).isNull();

    assertThatThrownBy(() -> settingsService.setTableBackglassPlugin(b, "B2SLegacy")).isInstanceOf(IllegalArgumentException.class);
    vpxRunning = true;
    assertThatThrownBy(() -> settingsService.setTableBackglassPlugin(b, "B2SPro")).isInstanceOf(IllegalStateException.class);
    assertThat(enabledByTable("b")).isEqualTo("---");
  }

  @Test
  void severalBackglassPluginsOfATable() throws Exception {
    write("vpx/plugins/b2s/plugin.cfg", "[configuration]\nid = \"B2S\"\n");
    write("vpx/plugins/b2spro/plugin.cfg", "[configuration]\nid = \"B2SPro\"\n");
    write("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.B2SPro]\nEnable = 1\n[Plugin.B2S]\nEnable = 0\n");
    // enabled in VPX, which does not disable the other one
    write("tables/a.ini", "[Plugin.B2S]\nEnable = 1\n");
    write("tables/c.ini", "[Plugin.B2SPro]\nEnable = 1\n");
    Game a = tableGame("a");
    Game c = tableGame("c");
    when(frontendService.getGamesByEmulator(anyInt())).thenReturn(java.util.List.of(c));
    assertThat(settingsService.getTableBackglassPlugin(a).isConflict()).isTrue();
    settingsService.setTableBackglassPlugin(a, "B2S");
    assertThat(settingsService.getTableBackglassPlugin(a).isConflict()).isFalse();
    assertThat(enabledByTable("a")).isEqualTo("100");

    // was the plugin of the emulator anyway
    service.setPluginEnabled(emulator, "B2S", true);
    assertThat(enabledByTable("c")).isEqualTo("---");
    assertThat(settingsService.getTableBackglassPlugin(c).isConflict()).isFalse();
  }

  @Test
  void aTableIniWithABackglassPluginThatIsNotInstalled() throws Exception {
    write("vpx/plugins/b2s/plugin.cfg", "[configuration]\nid = \"B2S\"\n");
    write("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.B2S]\nEnable = 1\n");
    write("tables/a.ini", "[Plugin.B2S]\nEnable = 0\n[Plugin.B2SPro]\nEnable = 1\nDualMode = 2\n");
    Game a = tableGame("a");
    TableBackglassPlugin plugin = settingsService.getTableBackglassPlugin(a);
    assertThat(plugin.getMissingPlugin()).isEqualTo("B2SPro");
    assertThat(plugin.getSelectedPlugin()).isEqualTo(TableBackglassPlugin.NONE);
    assertThat(plugin.hasChoice()).isTrue();

    assertThat(settingsService.resetMissingBackglassPlugin(tempDir.resolve("tables/a.ini").toFile(), emulator)).isTrue();
    assertThat(enabledByTable("a")).isEqualTo("---");
    assertThat(VpxIni.readValues(tempDir.resolve("tables/a.ini").toFile()).get("plugin.b2s")).containsEntry("dualmode", "2");
    assertThat(settingsService.getTableBackglassPlugin(a).hasChoice()).isFalse();
    assertThat(settingsService.resetMissingBackglassPlugin(tempDir.resolve("tables/a.ini").toFile(), emulator)).isFalse();
  }

  private java.util.List<String> enabledPlugins() throws Exception {
    return service.getPlugins(emulator).getPlugins().stream().filter(VpxPlugins.Plugin::isEnabled).map(VpxPlugins.Plugin::getId).toList();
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
