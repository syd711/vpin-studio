package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.file.InvalidPathException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The folders set in the VPinballX.ini of a VPX installation that move the files of its plugins away from their
 * defaults, see https://github.com/vpinball/vpinball/issues/4661. A folder is only set if the plugin is enabled:
 * VPX 10.9 enables its core plugins unless {@code Enable = 0} (DOF needs {@code Enable = 1}), older versions need
 * {@code Enable = 1} for all of them.
 * <p>
 * The plugins still prefer the files next to the table, these folders are their fallback:
 * <ul>
 *   <li>{@code [Plugin.PinMAME] PinMAMEPath}: the folder with roms, nvram, cfg, ..., used for tables without
 *   pinmame/roms next to them (instead of the VPinMAME folders)</li>
 *   <li>{@code [Plugin.AltSound] Folder}: the "altsound" folder with one subfolder per ROM</li>
 *   <li>{@code [Plugin.Serum] SerumPath}, {@code [Plugin.VNI] VniPath}: one subfolder per ROM</li>
 *   <li>{@code [Plugin.PUP] PUPFolder}: the folder that holds "pupvideos"</li>
 *   <li>{@code [Plugin.DOF] DOFPath}: the folder that holds "directoutputconfig"</li>
 *   <li>{@code [Frontend] TableFolders}: the table folders of the VPX frontend (";" separated)</li>
 * </ul>
 */
public record VpxPluginFolders(@Nullable File pinMamePath,
                               @Nullable File altSoundFolder,
                               @Nullable File serumPath,
                               @Nullable File vniPath,
                               @Nullable File pupFolder,
                               @Nullable File dofPath,
                               @NonNull List<File> tableFolders) {

  private static final Logger LOG = LoggerFactory.getLogger(VpxPluginFolders.class);

  public static final VpxPluginFolders NONE = new VpxPluginFolders(null, null, null, null, null, null, List.of());

  /**
   * @param values             the values of the ini, see {@link de.mephisto.vpin.server.achievements.scoreserver.VpxIni#readValues(File)}
   * @param vpxVersion         the version of the installation, decides about the default enable state of the plugins
   * @param installationFolder relative paths are resolved against it
   */
  @NonNull
  public static VpxPluginFolders of(@NonNull Map<String, Map<String, String>> values, @Nullable String vpxVersion, @NonNull File installationFolder) {
    boolean coreEnabled = EmulatorVersion.isVpx109CommandLine(vpxVersion);
    List<File> tableFolders = new ArrayList<>();
    String tables = value(values, "frontend", "tablefolders");
    if (tables != null) {
      for (String folder : tables.split(";")) {
        File file = toFile(folder, installationFolder);
        if (file != null) {
          tableFolders.add(file);
        }
      }
    }
    return new VpxPluginFolders(
        pluginFolder(values, "PinMAME", "PinMAMEPath", coreEnabled, installationFolder),
        pluginFolder(values, "AltSound", "Folder", coreEnabled, installationFolder),
        pluginFolder(values, "Serum", "SerumPath", coreEnabled, installationFolder),
        pluginFolder(values, "VNI", "VniPath", coreEnabled, installationFolder),
        pluginFolder(values, "PUP", "PUPFolder", coreEnabled, installationFolder),
        pluginFolder(values, "DOF", "DOFPath", false, installationFolder),
        List.copyOf(tableFolders));
  }

  /**
   * The AltSound plugin looks for {@code altsound/<rom>} in the parent of its folder, so the name must be "altsound".
   */
  public static boolean isAltSoundFolderName(@NonNull File folder) {
    return "altsound".equalsIgnoreCase(folder.getName());
  }

  public boolean isEmpty() {
    return this.equals(NONE);
  }

  @Nullable
  private static File pluginFolder(@NonNull Map<String, Map<String, String>> values, @NonNull String pluginId, @NonNull String key,
                                   boolean enabledByDefault, @NonNull File installationFolder) {
    String section = "plugin." + pluginId.toLowerCase();
    return isPluginEnabled(values, pluginId, enabledByDefault) ? toFile(value(values, section, key.toLowerCase()), installationFolder) : null;
  }

  /**
   * @return whether the plugin is enabled: {@code Enable} of its section, the given default without one or for an
   * invalid value
   */
  public static boolean isPluginEnabled(@NonNull Map<String, Map<String, String>> values, @NonNull String pluginId, boolean enabledByDefault) {
    Boolean enable = VpxIni.parseBool(value(values, "plugin." + pluginId.toLowerCase(), "enable"));
    return enable != null ? enable : enabledByDefault;
  }

  /**
   * VPX 10.9 enables its core plugins unless {@code Enable = 0}, DOF and the plugins that are not part of VPX always
   * need {@code Enable = 1}, older versions need it for all plugins.
   */
  public static boolean isPluginEnabled(@NonNull Map<String, Map<String, String>> values, @NonNull String pluginId, @Nullable String vpxVersion) {
    boolean byDefault = !"DOF".equalsIgnoreCase(pluginId) && !VpxPlugins.isExternalPlugin(pluginId) && EmulatorVersion.isVpx109CommandLine(vpxVersion);
    return isPluginEnabled(values, pluginId, byDefault);
  }

  /**
   * @return true if the B2S plugin of VPX or a plugin that replaces it is enabled
   */
  public static boolean isBackglassPluginEnabled(@NonNull Map<String, Map<String, String>> values, @Nullable String vpxVersion) {
    return VpxPlugins.BACKGLASS_PLUGINS.stream().anyMatch(id -> isPluginEnabled(values, id, vpxVersion));
  }

  /**
   * Checks the plugins tables need against the VPinballX.ini of a VPX installation, see
   * {@link #isPluginEnabled(Map, String, String)}. Without an ini VPX 10.9 uses the defaults of its plugins.
   *
   * @param ini        the VPinballX.ini, may not exist yet
   * @param neededPlugins plugin id → what needs it
   * @return the entries of the disabled plugins, null if there are needed plugins but no ini and the installation
   * needs {@code Enable = 1} for them (cannot be checked)
   */
  @Nullable
  public static <T> Map<String, T> findDisabledPlugins(@Nullable File ini, @Nullable String vpxVersion, @NonNull Map<String, T> neededPlugins) {
    Map<String, T> disabled = new LinkedHashMap<>();
    if (neededPlugins.isEmpty()) {
      return disabled;
    }
    Map<String, Map<String, String>> values = Map.of();
    if (ini != null && ini.isFile()) {
      try {
        values = VpxIni.readValues(ini);
      }
      catch (Exception e) {
        LOG.warn("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage());
        return disabled;
      }
    }
    else if (!EmulatorVersion.isVpx109CommandLine(vpxVersion)) {
      return null;
    }
    for (Map.Entry<String, T> entry : neededPlugins.entrySet()) {
      boolean enabled = VpxPlugins.B2S.equalsIgnoreCase(entry.getKey())
          ? isBackglassPluginEnabled(values, vpxVersion) : isPluginEnabled(values, entry.getKey(), vpxVersion);
      if (!enabled) {
        disabled.put(entry.getKey(), entry.getValue());
      }
    }
    return disabled;
  }

  /**
   * @return the value of the given key as file, relative paths resolved against the installation folder, null if not set
   */
  @Nullable
  public static File folderValue(@NonNull Map<String, Map<String, String>> values, @NonNull String section, @NonNull String key, @NonNull File installationFolder) {
    return toFile(value(values, section.toLowerCase(), key.toLowerCase()), installationFolder);
  }

  @Nullable
  private static String value(@NonNull Map<String, Map<String, String>> values, @NonNull String section, @NonNull String key) {
    Map<String, String> s = values.get(section);
    return s != null ? s.get(key) : null;
  }

  @Nullable
  private static File toFile(@Nullable String value, @NonNull File installationFolder) {
    if (StringUtils.isBlank(value)) {
      return null;
    }
    File file = new File(value.strip());
    if (file.isAbsolute()) {
      return file;
    }
    File resolved = new File(installationFolder, value.strip());
    try {
      // e.g. "." or "../VPinMAME"
      return resolved.toPath().normalize().toFile();
    }
    catch (InvalidPathException e) {
      return resolved;
    }
  }
}
