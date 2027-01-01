package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Plugin;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxPluginsStartupLoggerTest {

  @Test
  void format_groupsThePlugins() {
    VpxPlugins plugins = new VpxPlugins();
    plugins.setIniPath("VPinballX.ini");
    plugins.setIniExists(true);
    plugins.setIniCreated(true);
    plugins.getPlugins().add(plugin("B2SPro", "1.2.0", true, true));
    plugins.getPlugins().add(plugin("PUP", null, true, true));
    plugins.getPlugins().add(plugin("VPMU", null, false, true));

    assertThat(VpxPluginsStartupLogger.format(plugins)).isEqualTo("""
        VPinballX.ini
          enabled:       B2SPro 1.2.0, PUP
          disabled:      -
          not installed: VPMU (enabled in the ini)""");
  }

  @Test
  void format_withoutIni() {
    VpxPlugins plugins = new VpxPlugins();
    plugins.setIniPath("VPinballX.ini");
    assertThat(VpxPluginsStartupLogger.format(plugins)).isEqualTo("no VPinballX.ini found, expected VPinballX.ini");
  }

  private static Plugin plugin(String id, String version, boolean installed, boolean enabled) {
    Plugin plugin = new Plugin();
    plugin.setId(id);
    plugin.setVersion(version);
    plugin.setInstalled(installed);
    plugin.setEnabled(enabled);
    return plugin;
  }
}
