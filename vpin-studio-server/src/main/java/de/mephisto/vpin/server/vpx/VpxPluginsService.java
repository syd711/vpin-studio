package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Plugin;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.games.GameEmulator;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The plugins of a VPX 10.9 emulator: the ones configured in the {@code [Plugin.<id>]} sections of its VPinballX.ini and
 * the installed ones ({@code plugins/<folder>/plugin.cfg}).
 */
@Service
public class VpxPluginsService {
  private final static Logger LOG = LoggerFactory.getLogger(VpxPluginsService.class);

  private static final String SECTION_PREFIX = "plugin.";

  /** VPX registers itself as plugin, it hides the entry in its own settings too: VPX would crash if it is disabled */
  private static final String CORE_PLUGIN = "vpx";

  /** the plugins VPX 10.9 loads without an Enable value (vpinball Settings_properties.inl), all others are off */
  private static final Set<String> ENABLED_BY_DEFAULT = Set.of("altsound", "b2s", "flexdmd", "pinmame", "pup", "nixie", "serum", "wmp", "vni");

  @Autowired
  private VpxSettingsService vpxSettingsService;

  /**
   * @throws IOException if the ini can not be read
   */
  @NonNull
  public VpxPlugins getPlugins(@NonNull GameEmulator emulator) throws IOException {
    VpxPlugins result = new VpxPlugins();
    result.setEmulatorId(emulator.getId());

    File ini = vpxSettingsService.findIniFile(emulator);
    if (ini == null) {
      VpxIni.Location expected = vpxSettingsService.getExpectedIniFile(emulator);
      result.setIniPath(expected != null ? expected.file().getAbsolutePath() : null);
      return result;
    }
    result.setIniPath(ini.getAbsolutePath());
    result.setIniExists(true);
    result.setIniCreated(vpxSettingsService.isIniCreated(emulator));

    Map<String, Map<String, String>> installed = readInstalledPlugins(emulator);
    for (Map.Entry<String, Map<String, String>> section : VpxIni.readSections(ini).entrySet()) {
      if (section.getKey().toLowerCase(Locale.ROOT).startsWith(SECTION_PREFIX)) {
        String id = section.getKey().substring(SECTION_PREFIX.length());
        if (!CORE_PLUGIN.equalsIgnoreCase(id)) {
          result.getPlugins().add(createPlugin(id, section.getValue(), installed.remove(id)));
        }
      }
    }
    // VPX adds the section with its next start, e.g. after an update
    installed.forEach((id, config) -> result.getPlugins().add(createPlugin(id, Map.of(), config)));
    result.getPlugins().sort(Comparator.comparing((Plugin p) -> !p.isInstalled())
        .thenComparing(p -> !p.isEnabled())
        .thenComparing(Plugin::getName, String.CASE_INSENSITIVE_ORDER));
    return result;
  }

  /**
   * Writes the {@code Enable} value of an installed plugin into the VPinballX.ini. The backglass plugins replace each
   * other, so enabling one of them disables the others. A switch to B2S Pro or B2SLegacy copies the B2S settings of the
   * tables.
   *
   * @throws IllegalArgumentException if the plugin is not installed
   * @throws IllegalStateException    if VPX is running or has not created its ini yet
   */
  public synchronized void setPluginEnabled(@NonNull GameEmulator emulator, @NonNull String pluginId, boolean enabled) throws IOException {
    List<Plugin> plugins = getPlugins(emulator).getPlugins();
    Plugin plugin = plugins.stream()
        .filter(p -> p.isInstalled() && p.getId().equalsIgnoreCase(pluginId))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("No installed plugin \"" + pluginId + "\" found for \"" + emulator.getName() + "\"."));
    if (plugin.isEnabled() != enabled) {
      vpxSettingsService.checkIniCreated(emulator);
      vpxSettingsService.setIniValue(emulator, "Plugin." + plugin.getId(), "Enable", enabled ? "1" : "0");
    }
    if (enabled && VpxPlugins.VPMU.equalsIgnoreCase(pluginId)) {
      copyPinMamePath(emulator, plugin.getId());
    }
    if (!VpxPlugins.isBackglassPlugin(pluginId)) {
      return;
    }

    // the other backglass plugins VPX loads, B2S first
    List<String> others = VpxPlugins.BACKGLASS_PLUGINS.stream()
        .filter(id -> !id.equalsIgnoreCase(pluginId))
        .filter(id -> plugins.stream().anyMatch(p -> p.isInstalled() && p.isEnabled() && id.equalsIgnoreCase(p.getId())))
        .toList();
    if (enabled) {
      for (String replaced : others) {
        vpxSettingsService.checkIniCreated(emulator);
        vpxSettingsService.setIniValue(emulator, "Plugin." + replaced, "Enable", "0");
        LOG.info("Disabled the {} plugin of \"{}\", it is replaced by {}", replaced, emulator.getName(), plugin.getId());
      }
      if (VpxPlugins.isExternalBackglassPlugin(pluginId)) {
        vpxSettingsService.copyBackglassPluginSettings(emulator, others.isEmpty() ? VpxPlugins.B2S : others.getFirst(), pluginId);
      }
      for (String replaced : others) {
        vpxSettingsService.clearReplacedBackglassPlugin(emulator, replaced, pluginId);
      }
    }
    else if (plugin.isEnabled() && !others.isEmpty() && VpxPlugins.isExternalBackglassPlugin(others.getFirst())) {
      // several have been enabled in VPX, the switch is completed here
      vpxSettingsService.copyBackglassPluginSettings(emulator, pluginId, others.getFirst());
    }
  }

  /**
   * VPMU has its own setting for the folder with the ROMs, it has to be the one of the PinMAME plugin.
   */
  private void copyPinMamePath(@NonNull GameEmulator emulator, @NonNull String pluginId) throws IOException {
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    String path = values.getOrDefault("plugin.pinmame", Map.of()).getOrDefault("pinmamepath", "");
    String current = values.getOrDefault("plugin." + pluginId.toLowerCase(Locale.ROOT), Map.of()).getOrDefault("pinmamepath", "");
    if (!path.isBlank() && current.isBlank()) {
      vpxSettingsService.setIniValue(emulator, "Plugin." + pluginId, "PinMAMEPath", path);
    }
  }

  @NonNull
  private static Plugin createPlugin(@NonNull String id, @NonNull Map<String, String> values, @Nullable Map<String, String> config) {
    Plugin plugin = new Plugin();
    plugin.setId(id);
    plugin.setName(id);
    plugin.setInstalled(config != null);
    if (config != null) {
      if (!config.getOrDefault("name", "").isBlank()) {
        plugin.setName(config.get("name"));
      }
      plugin.setDescription(config.get("description"));
      plugin.setVersion(config.get("version"));
    }
    Boolean enable = null;
    for (Map.Entry<String, String> value : values.entrySet()) {
      plugin.getSettings().add(new VpxPlugins.Setting(value.getKey(), value.getValue()));
      if (value.getKey().equalsIgnoreCase("Enable")) {
        enable = VpxIni.parseBool(value.getValue());
      }
    }
    plugin.setEnabled(enable != null ? enable : ENABLED_BY_DEFAULT.contains(id.toLowerCase(Locale.ROOT)));
    return plugin;
  }

  /**
   * The plugins of the folders VPX scans: "plugins" next to the executable, then in its preference folder.
   *
   * @return plugin id (case-insensitive) → the [configuration] section of its plugin.cfg
   */
  @NonNull
  private Map<String, Map<String, String>> readInstalledPlugins(@NonNull GameEmulator emulator) {
    Map<String, Map<String, String>> plugins = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    readPluginFolder(emulator.getInstallationFolder(), plugins);
    readPluginFolder(vpxSettingsService.getPrefFolder(emulator), plugins);
    return plugins;
  }

  private static void readPluginFolder(@Nullable File parent, @NonNull Map<String, Map<String, String>> plugins) {
    File[] folders = parent != null ? new File(parent, "plugins").listFiles(File::isDirectory) : null;
    if (folders == null) {
      return;
    }
    for (File folder : folders) {
      File cfg = new File(folder, "plugin.cfg");
      if (!cfg.isFile()) {
        continue;
      }
      try {
        Map<String, String> config = VpxIni.readSections(cfg).get("configuration");
        String id = config != null ? config.get("id") : null;
        if (id != null && !id.isBlank()) {
          plugins.putIfAbsent(id, config);
        }
      }
      catch (Exception e) {
        LOG.warn("Failed to read {}: {}", cfg.getAbsolutePath(), e.getMessage());
      }
    }
  }
}
