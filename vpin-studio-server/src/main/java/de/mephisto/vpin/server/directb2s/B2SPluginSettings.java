package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.util.FileUpdateWriter;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The settings of the B2S plugin of VPX 10.9, which shows the backglasses instead of the B2S server, in the section
 * {@code [Plugin.B2S]} of the VPinballX.ini, overridden per table in the table ini ({@code <table>.ini}).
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

  public static final String SHOW_GRILL = "ShowGrill";
  public static final String DUAL_MODE = "DualMode";
  public static final String USED_LED_TYPE = "UsedLEDType";
  static final String ALL_ANIMATION_SLOW_DOWN = "AllAnimationSlowDown";
  static final String ANIMATION_SLOW_DOWNS = "AnimationSlowDowns";

  /**
   * Applies the {@code [Plugin.B2S]} values of the given ini to the settings.
   *
   * @param global true for the VPinballX.ini, a missing value is the default of the plugin then; false for a table ini,
   *               a missing value is the "standard" value, i.e. the one of the VPinballX.ini applies
   */
  public static void read(@NonNull File ini, @NonNull DirectB2STableSettings settings, boolean global) {
    Map<String, String> values = Map.of();
    if (ini.isFile()) {
      try {
        values = VpxIni.readValues(ini).getOrDefault(SECTION.toLowerCase(Locale.ROOT), Map.of());
      }
      catch (IOException e) {
        LOG.error("Failed to read the B2S plugin settings of {}: {}", ini.getAbsolutePath(), e.getMessage());
      }
    }
    apply(values, settings, global);
  }

  /**
   * @param values the values of the section, keys in lowercase, see {@link VpxIni#readValues(File)}
   */
  public static void apply(@NonNull Map<String, String> values, @NonNull DirectB2STableSettings settings, boolean global) {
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
   * Writes the settings into the {@code [Plugin.B2S]} section of the given ini. For a table ini, the "standard" values
   * are removed so that the ones of the VPinballX.ini apply. A table ini is not created if there is nothing to write.
   *
   * @param global true for the VPinballX.ini, false for a table ini
   * @return true if the file was written
   */
  public static boolean write(@NonNull File ini, @NonNull DirectB2STableSettings settings, boolean global) throws IOException {
    Map<String, String> values = toValues(settings, global);
    if (!ini.exists() && values.values().stream().allMatch(v -> v == null)) {
      return false;
    }

    FileUpdateWriter writer = new FileUpdateWriter();
    if (ini.exists()) {
      writer.read(ini.toPath());
    }
    if (!writer.updateLines(values, SECTION)) {
      return false;
    }
    writer.write(ini.toPath());
    LOG.info("Wrote B2S plugin settings {} to {}", values, ini.getAbsolutePath());
    return true;
  }

  /**
   * Writes the B2STableSettings.xml entry of a table into the {@code [Plugin.B2S]} section of its table ini, for a table
   * that is moved from the B2S server to the B2S plugin of VPX 10.9. Only the values that differ from the "standard"
   * are written, other keys of the section are kept.
   *
   * @param animationValues the animation slow downs of the entry, see
   *                        {@link B2STableSettingsParser#readAnimationSlowDowns(File, String)}
   * @return true if the file was written
   */
  public static boolean migrate(@NonNull File ini, @NonNull DirectB2STableSettings settings, @NonNull Map<String, String> animationValues) throws IOException {
    Map<String, String> values = new LinkedHashMap<>();
    toValues(settings, false).forEach((key, value) -> {
      if (value != null) {
        values.put(key, value);
      }
    });
    values.putAll(animationValues);
    if (values.isEmpty()) {
      return false;
    }

    FileUpdateWriter writer = new FileUpdateWriter();
    if (ini.exists()) {
      writer.read(ini.toPath());
    }
    if (!writer.updateLines(values, SECTION)) {
      return false;
    }
    writer.write(ini.toPath());
    LOG.info("Migrated the B2STableSettings.xml entry {} of {} to {}", values, settings.getRom(), ini.getAbsolutePath());
    return true;
  }

  /**
   * Writes the animation slowdowns of a B2STableSettings.xml entry into the {@code [Plugin.B2S]} section of a table ini,
   * unless the section already has one of them (the ini comes from a VPX 10.9 table then and wins).
   *
   * @param animationValues see {@link B2STableSettingsParser#readAnimationSlowDowns(File, String)}
   * @return true if the file was written
   */
  public static boolean addAnimationSlowDowns(@NonNull File ini, @NonNull Map<String, String> animationValues) throws IOException {
    if (animationValues.isEmpty()) {
      return false;
    }
    if (ini.isFile()) {
      Map<String, String> existing = VpxIni.readValues(ini).getOrDefault(SECTION.toLowerCase(Locale.ROOT), Map.of());
      if (existing.containsKey(ALL_ANIMATION_SLOW_DOWN.toLowerCase(Locale.ROOT)) || existing.containsKey(ANIMATION_SLOW_DOWNS.toLowerCase(Locale.ROOT))) {
        return false;
      }
    }
    FileUpdateWriter writer = new FileUpdateWriter();
    if (ini.exists()) {
      writer.read(ini.toPath());
    }
    if (!writer.updateLines(animationValues, SECTION)) {
      return false;
    }
    writer.write(ini.toPath());
    LOG.info("Wrote the B2S animation slowdowns {} to {}", animationValues, ini.getAbsolutePath());
    return true;
  }

  /**
   * @return the values by key, null for a key to remove
   */
  @NonNull
  static Map<String, String> toValues(@NonNull DirectB2STableSettings settings, boolean global) {
    Map<String, String> values = new LinkedHashMap<>();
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
