package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Plugin;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Logs the installed and enabled plugins of the VPX 10.9 emulators once the server is started, e.g. for bug reports.
 */
@Component
public class VpxPluginsStartupLogger {
  private final static Logger LOG = LoggerFactory.getLogger(VpxPluginsStartupLogger.class);

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private VpxPluginsService vpxPluginsService;

  @EventListener(ApplicationReadyEvent.class)
  public void logPlugins() {
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      try {
        if (VpxVersions.isVpx109(emulator.getEmulatorVersion())) {
          LOG.info("VPX plugins of \"{}\" ({}): {}", emulator.getName(), emulator.getEmulatorVersion(), format(vpxPluginsService.getPlugins(emulator)));
        }
      }
      catch (Exception e) {
        LOG.warn("Failed to read the VPX plugins of \"{}\": {}", emulator.getName(), e.getMessage());
      }
    }
  }

  @NonNull
  static String format(@NonNull VpxPlugins plugins) {
    if (!plugins.isIniExists()) {
      return "no VPinballX.ini found, expected " + plugins.getIniPath();
    }
    List<Plugin> all = plugins.getPlugins();
    return plugins.getIniPath() + (plugins.isIniCreated() ? "" : " (VPX has not created its own ini yet)")
        + "\n  enabled:       " + join(all, p -> p.isInstalled() && p.isEnabled())
        + "\n  disabled:      " + join(all, p -> p.isInstalled() && !p.isEnabled())
        + "\n  not installed: " + join(all, p -> !p.isInstalled());
  }

  @NonNull
  private static String join(@NonNull List<Plugin> plugins, @NonNull Predicate<Plugin> filter) {
    String result = plugins.stream().filter(filter).map(VpxPluginsStartupLogger::format).collect(Collectors.joining(", "));
    return result.isEmpty() ? "-" : result;
  }

  @NonNull
  private static String format(@NonNull Plugin plugin) {
    if (!plugin.isInstalled()) {
      // only the section in the ini is left
      return plugin.getId() + (plugin.isEnabled() ? " (enabled in the ini)" : "");
    }
    String version = plugin.getVersion();
    return plugin.getId() + (version != null && !version.isBlank() ? " " + version : "");
  }
}
