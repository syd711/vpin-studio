package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.util.FileUpdateWriter;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The settings of the B2S plugin of VPX 10.9, which shows the backglasses instead of the B2S server, in the section
 * {@code [Plugin.B2S]} of the VPinballX.ini, overridden per table in the table ini ({@code <table>.ini}). The B2S Pro
 * plugin that can replace it is based on its sources and has the same settings in {@code [Plugin.B2SPro]}. The B2SLegacy
 * plugin has its own keys in {@code [Plugin.B2SLegacy]}: {@code B2SHideGrill} (bool, default 0, as in the B2S server)
 * and {@code B2SDualMode}. It has no LED type and no animation slowdowns.
 * <p>
 * The plugin only knows three of the B2S server settings (vpinball plugins/b2s, B2SRenderer.cpp and B2SServer.cpp):
 * <ul>
 *   <li>{@code ShowGrill}: bool, default 0 (the grill is cropped), the inverse of the B2S server's HideGrill</li>
 *   <li>{@code DualMode}: 1 = authentic (default), 2 = fantasy, as in the B2S server</li>
 *   <li>{@code UsedLEDType}: 0 = as declared by the backglass (default), 1 = rendered, 2 = Dream7, as in the B2S server</li>
 * </ul>
 * VPX stores enums and bools as numbers. In the table ini a missing key means "use the VPinballX.ini value", which is
 * the "standard" value of the B2S table settings. The B2S server settings of the old {@code [Standalone]} section are
 * still read by the B2SLegacy plugin, see {@link B2STableSettingsSerializer}.
 */
public class B2SPluginSettings {
  private final static Logger LOG = LoggerFactory.getLogger(B2SPluginSettings.class);

  public static final String SECTION = "Plugin.B2S";
  public static final String PRO_SECTION = "Plugin.B2SPro";
  public static final String LEGACY_SECTION = "Plugin.B2SLegacy";

  public static final String SHOW_GRILL = "ShowGrill";
  public static final String DUAL_MODE = "DualMode";
  public static final String USED_LED_TYPE = "UsedLEDType";
  static final String LEGACY_HIDE_GRILL = "B2SHideGrill";
  static final String LEGACY_DUAL_MODE = "B2SDualMode";
  static final String ALL_ANIMATION_SLOW_DOWN = "AllAnimationSlowDown";
  static final String ANIMATION_SLOW_DOWNS = "AnimationSlowDowns";

  /**
   * Only one of the plugins shows the backglass: B2SLegacy is inactive as long as the B2S plugin is enabled.
   *
   * @param enabled whether the plugin with the given id is enabled
   * @return the section of the plugin that shows the backglass, {@link #SECTION} if none is enabled
   */
  @NonNull
  public static String getSection(@NonNull Predicate<String> enabled) {
    if (enabled.test(VpxPlugins.B2S_PRO)) {
      return PRO_SECTION;
    }
    return !enabled.test(VpxPlugins.B2S) && enabled.test(VpxPlugins.B2S_LEGACY) ? LEGACY_SECTION : SECTION;
  }

  public static boolean isLegacy(@NonNull String section) {
    return LEGACY_SECTION.equalsIgnoreCase(section);
  }

  /**
   * Applies the values of the given ini to the settings.
   *
   * @param section {@link #SECTION}, {@link #PRO_SECTION} or {@link #LEGACY_SECTION}
   * @param global true for the VPinballX.ini, a missing value is the default of the plugin then; false for a table ini,
   *               a missing value is the "standard" value, i.e. the one of the VPinballX.ini applies
   */
  public static void read(@NonNull File ini, @NonNull String section, @NonNull DirectB2STableSettings settings, boolean global) {
    Map<String, String> values = Map.of();
    if (ini.isFile()) {
      try {
        values = VpxIni.readValues(ini).getOrDefault(section.toLowerCase(Locale.ROOT), Map.of());
      }
      catch (IOException e) {
        LOG.error("Failed to read the B2S plugin settings of {}: {}", ini.getAbsolutePath(), e.getMessage());
      }
    }
    apply(values, section, settings, global);
  }

  /**
   * @param values the values of the section, keys in lowercase, see {@link VpxIni#readValues(File)}
   */
  public static void apply(@NonNull Map<String, String> values, @NonNull String section, @NonNull DirectB2STableSettings settings, boolean global) {
    settings.setLedTypeSupported(!isLegacy(section));
    if (isLegacy(section)) {
      Boolean hideGrill = parseBool(values.get(LEGACY_HIDE_GRILL.toLowerCase(Locale.ROOT)));
      settings.setHideGrill(hideGrill != null ? (hideGrill ? 1 : 0) : (global ? 0 : 2));
      Integer dualMode = parseInt(values.get(LEGACY_DUAL_MODE.toLowerCase(Locale.ROOT)), 1, 2);
      settings.setDualMode(dualMode != null ? dualMode : (global ? 1 : 0));
      settings.setUsedLEDType(0);
      return;
    }

    Boolean showGrill = parseBool(values.get(SHOW_GRILL.toLowerCase(Locale.ROOT)));
    if (showGrill != null) {
      settings.setHideGrill(showGrill ? 0 : 1);
    }
    else {
      settings.setHideGrill(global ? 1 : 2);
    }

    Integer dualMode = parseInt(values.get(DUAL_MODE.toLowerCase(Locale.ROOT)), 1, 2);
    settings.setDualMode(dualMode != null ? dualMode : (global ? 1 : 0));

    Integer usedLEDType = parseInt(values.get(USED_LED_TYPE.toLowerCase(Locale.ROOT)), 0, 2);
    settings.setUsedLEDType(usedLEDType != null ? usedLEDType : 0);
  }

  /**
   * Writes the settings into the section of the plugin in the given ini. For a table ini, the "standard" values
   * are removed so that the ones of the VPinballX.ini apply. A table ini is not created if there is nothing to write.
   *
   * @param global true for the VPinballX.ini, false for a table ini
   * @return true if the file was written
   */
  public static boolean write(@NonNull File ini, @NonNull String section, @NonNull DirectB2STableSettings settings, boolean global) throws IOException {
    Map<String, String> values = toValues(settings, section, global);
    if (!ini.exists() && values.values().stream().allMatch(v -> v == null)) {
      return false;
    }

    FileUpdateWriter writer = new FileUpdateWriter();
    if (ini.exists()) {
      writer.read(ini.toPath());
    }
    if (!writer.updateLines(values, section)) {
      return false;
    }
    writer.write(ini.toPath());
    LOG.info("Wrote B2S plugin settings {} to {}", values, ini.getAbsolutePath());
    return true;
  }

  /**
   * Writes the B2STableSettings.xml entry of a table into the plugin section of its table ini, for a table
   * that is moved from the B2S server to the B2S plugin of VPX 10.9. Only the values that differ from the "standard"
   * are written, other keys of the section are kept.
   *
   * @param animationValues the animation slow downs of the entry, see
   *                        {@link B2STableSettingsParser#readAnimationSlowDowns(File, String)}
   * @return true if the file was written
   */
  public static boolean migrate(@NonNull File ini, @NonNull String section, @NonNull DirectB2STableSettings settings, @NonNull Map<String, String> animationValues) throws IOException {
    Map<String, String> values = new LinkedHashMap<>();
    putAllNonNull(toValues(settings, section, false), values);
    if (!isLegacy(section)) {
      values.putAll(animationValues);
    }
    if (values.isEmpty()) {
      return false;
    }

    FileUpdateWriter writer = new FileUpdateWriter();
    if (ini.exists()) {
      writer.read(ini.toPath());
    }
    if (!writer.updateLines(values, section)) {
      return false;
    }
    writer.write(ini.toPath());
    LOG.info("Migrated the B2STableSettings.xml entry {} of {} to {}", values, settings.getRom(), ini.getAbsolutePath());
    return true;
  }

  /**
   * Writes the animation slowdowns of a B2STableSettings.xml entry into the plugin section of a table ini,
   * unless the section already has one of them (the ini comes from a VPX 10.9 table then and wins).
   *
   * @param animationValues see {@link B2STableSettingsParser#readAnimationSlowDowns(File, String)}
   * @return true if the file was written
   */
  public static boolean addAnimationSlowDowns(@NonNull File ini, @NonNull String section, @NonNull Map<String, String> animationValues) throws IOException {
    if (animationValues.isEmpty() || isLegacy(section)) {
      return false;
    }
    if (ini.isFile()) {
      Map<String, String> existing = VpxIni.readValues(ini).getOrDefault(section.toLowerCase(Locale.ROOT), Map.of());
      if (existing.containsKey(ALL_ANIMATION_SLOW_DOWN.toLowerCase(Locale.ROOT)) || existing.containsKey(ANIMATION_SLOW_DOWNS.toLowerCase(Locale.ROOT))) {
        return false;
      }
    }
    FileUpdateWriter writer = new FileUpdateWriter();
    if (ini.exists()) {
      writer.read(ini.toPath());
    }
    if (!writer.updateLines(animationValues, section)) {
      return false;
    }
    writer.write(ini.toPath());
    LOG.info("Wrote the B2S animation slowdowns {} to {}", animationValues, ini.getAbsolutePath());
    return true;
  }

  /**
   * Copies the settings of a table to the section of the backglass plugin that replaces the one used before. Values the
   * new section already has are kept. A disabled plugin (the table uses the B2S server) is copied too, but if the table
   * enables the former plugin, that value is cleared: VPX would load both plugins for the table otherwise. It is kept if
   * the table disables the new plugin, see {@link #selectPlugin(File, String, String, String)}. Only the settings the new plugin supports are copied from or to B2SLegacy.
   *
   * @param ini  a table ini
   * @param from the section of the former plugin
   * @param to   the section of the new plugin
   * @return true if the file was changed
   */
  public static boolean copySettings(@NonNull File ini, @NonNull String from, @NonNull String to) throws IOException {
    Map<String, Map<String, String>> sections = VpxIni.readValues(ini);
    Map<String, String> source = new LinkedHashMap<>();
    if (isLegacy(from) || isLegacy(to)) {
      Map<String, String> fromValues = sections.getOrDefault(from.toLowerCase(Locale.ROOT), Map.of());
      DirectB2STableSettings settings = new DirectB2STableSettings();
      apply(fromValues, from, settings, false);
      putAllNonNull(toValues(settings, to, false), source);
      if (fromValues.get("enable") != null) {
        source.put("Enable", fromValues.get("enable"));
      }
    }
    else {
      VpxIni.readSections(ini).forEach((name, section) -> {
        if (from.equalsIgnoreCase(name)) {
          source.putAll(section);
        }
      });
    }

    Map<String, String> existing = sections.getOrDefault(to.toLowerCase(Locale.ROOT), Map.of());
    Map<String, String> values = new LinkedHashMap<>();
    boolean pluginEnabled = false;
    for (Map.Entry<String, String> value : source.entrySet()) {
      if ("Enable".equalsIgnoreCase(value.getKey()) && Boolean.TRUE.equals(parseBool(value.getValue()))) {
        pluginEnabled = true;
      }
      else if (!value.getValue().isBlank() && StringUtils.isBlank(existing.get(value.getKey().toLowerCase(Locale.ROOT)))) {
        values.put(value.getKey(), value.getValue());
      }
    }
    boolean changed = !values.isEmpty() && VpxIni.setValues(ini, to, values);
    if (pluginEnabled) {
      changed |= clearReplacedPlugin(ini, from, to);
    }
    return changed;
  }

  /**
   * If the table enables a plugin that is replaced by another one in the VPinballX.ini, VPX would load both for the
   * table: the value of the table is cleared, so that the one of the VPinballX.ini is used. Nothing is changed if the
   * table disables the new plugin, it has been selected for the table then.
   *
   * @return true if the file was changed
   */
  public static boolean clearReplacedPlugin(@NonNull File ini, @NonNull String replaced, @NonNull String replacement) throws IOException {
    if (!Boolean.TRUE.equals(getEnabled(ini, replaced)) || Boolean.FALSE.equals(getEnabled(ini, replacement))) {
      return false;
    }
    return VpxIni.setValues(ini, replaced, Map.of("Enable", ""));
  }

  /**
   * @return whether the ini enables the plugin of the section, null if it has no value
   */
  @Nullable
  public static Boolean getEnabled(@NonNull File ini, @NonNull String section) throws IOException {
    return ini.isFile() ? VpxIni.parseBool(VpxIni.readValues(ini).getOrDefault(section.toLowerCase(Locale.ROOT), Map.of()).get("enable")) : null;
  }

  /**
   * Selects the plugin that shows the backglass of a table. All backglass plugins get a value, also the ones that are not
   * installed (yet): whatever is enabled in the VPinballX.ini later, VPX never loads two of them for the table.
   *
   * @param ini      a table ini, created if a plugin is selected
   * @param pluginId one of {@link VpxPlugins#BACKGLASS_PLUGINS}, null to use the one of the VPinballX.ini
   * @param from     the section of the plugin used before, null if there was none
   * @param to       the section of the plugin used now, gets the settings of the former one; null if there is none
   * @return true if the file was changed
   */
  public static boolean selectPlugin(@NonNull File ini, @Nullable String pluginId, @Nullable String from, @Nullable String to) throws IOException {
    if (!ini.isFile()) {
      if (pluginId == null) {
        return false;
      }
      StringBuilder text = new StringBuilder();
      for (String id : VpxPlugins.BACKGLASS_PLUGINS) {
        text.append("[Plugin.").append(id).append("]\r\nEnable = ").append(id.equalsIgnoreCase(pluginId) ? "1" : "0").append("\r\n\r\n");
      }
      Files.writeString(ini.toPath(), text.toString(), StandardCharsets.UTF_8);
      return true;
    }

    boolean changed = from != null && to != null && !from.equalsIgnoreCase(to) && copySettings(ini, from, to);
    for (String id : VpxPlugins.BACKGLASS_PLUGINS) {
      String section = "Plugin." + id;
      changed |= pluginId == null
          ? VpxIni.removeValues(ini, section, List.of("Enable"))
          : VpxIni.setValues(ini, section, Map.of("Enable", id.equalsIgnoreCase(pluginId) ? "1" : "0"));
    }
    return changed;
  }

  private static void putAllNonNull(@NonNull Map<String, String> source, @NonNull Map<String, String> target) {
    source.forEach((key, value) -> {
      if (value != null) {
        target.put(key, value);
      }
    });
  }

  /**
   * @return the ini values for the given grill setting of a plugin
   */
  @NonNull
  public static Map<String, String> toHideGrillValue(@NonNull String section, boolean hideGrill) {
    return isLegacy(section) ? Map.of(LEGACY_HIDE_GRILL, hideGrill ? "1" : "0") : Map.of(SHOW_GRILL, hideGrill ? "0" : "1");
  }

  /**
   * @return the ini values for the given dual mode of a plugin
   */
  @NonNull
  public static Map<String, String> toDualModeValue(@NonNull String section, int dualMode) {
    return Map.of(isLegacy(section) ? LEGACY_DUAL_MODE : DUAL_MODE, String.valueOf(dualMode));
  }

  /**
   * @return the values by key, null for a key to remove
   */
  @NonNull
  static Map<String, String> toValues(@NonNull DirectB2STableSettings settings, @NonNull String section, boolean global) {
    Map<String, String> values = new LinkedHashMap<>();
    if (isLegacy(section)) {
      int hideGrill = settings.getHideGrill();
      values.put(LEGACY_HIDE_GRILL, hideGrill == 0 || hideGrill == 1 ? String.valueOf(hideGrill) : null);
      int mode = settings.getDualMode();
      values.put(LEGACY_DUAL_MODE, mode == 1 || mode == 2 ? String.valueOf(mode) : null);
      return values;
    }
    values.put(SHOW_GRILL, switch (settings.getHideGrill()) {
      case 0 -> "1";
      case 1 -> "0";
      default -> null;
    });
    int dualMode = settings.getDualMode();
    values.put(DUAL_MODE, dualMode == 1 || dualMode == 2 ? String.valueOf(dualMode) : null);
    int usedLEDType = settings.getUsedLEDType();
    values.put(USED_LED_TYPE, usedLEDType == 1 || usedLEDType == 2 || (global && usedLEDType == 0) ? String.valueOf(usedLEDType) : null);
    return values;
  }

  /**
   * VPX writes bools as 0/1 and also reads true/on/enable and false/off/disable.
   */
  @Nullable
  static Boolean parseBool(@Nullable String value) {
    if (value == null) {
      return null;
    }
    return switch (value.trim().toLowerCase(Locale.ROOT)) {
      case "1", "true", "on", "enable" -> true;
      case "0", "false", "off", "disable" -> false;
      default -> null;
    };
  }

  @Nullable
  private static Integer parseInt(@Nullable String value, int min, int max) {
    if (value == null) {
      return null;
    }
    try {
      int v = Integer.parseInt(value.trim());
      return v >= min && v <= max ? v : null;
    }
    catch (NumberFormatException e) {
      return null;
    }
  }
}
