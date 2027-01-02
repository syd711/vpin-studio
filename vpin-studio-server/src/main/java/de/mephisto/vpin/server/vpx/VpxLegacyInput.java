package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Converts the keys and the tilt setting of VPX 10.8 for VPX 10.9. VPX 10.9 copies the old VPinballX.ini with its first
 * start, but ignores {@code [Player] <action>Key}, a DirectInput code: it reads {@code [Input] Mapping.<action>} with SDL scan
 * codes instead. Only actions without an own mapping are converted, settings made in VPX 10.9 are never replaced.
 * <p>
 * Plunger and nudge can not be converted, the sensors are bound to the device and not only to the number of an axis.
 */
final class VpxLegacyInput {
  private static final String INPUT = "Input";
  private static final String PLAYER = "Player";
  private static final String MAPPING = "Mapping.";
  private static final int DIK_ESCAPE = 0x01;

  /**
   * @param legacyKey     the key in {@code [Player]} of VPX 10.8
   * @param legacyDefault the DirectInput code VPX 10.8 uses without a value
   * @param action        the action of VPX 10.9
   * @param defaultCode   the SDL scan code VPX 10.9 uses without a value, 0 = none
   */
  private record Key(@NonNull String legacyKey, int legacyDefault, @NonNull String action, int defaultCode) {
  }

  private static final List<Key> KEYS = List.of(
      new Key("LFlipKey", 0x2A, "LeftFlipper", 225),
      new Key("RFlipKey", 0x36, "RightFlipper", 229),
      new Key("StagedLFlipKey", 0xDB, "LeftStagedFlipper", 225),
      new Key("StagedRFlipKey", 0xB8, "RightStagedFlipper", 229),
      new Key("LMagnaSave", 0x1D, "LeftMagna", 224),
      new Key("RMagnaSave", 0x9D, "RightMagna", 228),
      new Key("PlungerKey", 0x1C, "LaunchBall", 40),
      new Key("LTiltKey", 0x2C, "LeftNudge", 29),
      new Key("RTiltKey", 0x35, "RightNudge", 56),
      new Key("CTiltKey", 0x39, "CenterNudge", 44),
      new Key("MechTilt", 0x14, "Tilt", 23),
      new Key("AddCreditKey", 0x06, "Credit1", 34),
      new Key("AddCreditKey2", 0x05, "Credit2", 33),
      new Key("StartGameKey", 0x02, "Start", 30),
      new Key("LockbarKey", 0x38, "Lockbar", 226),
      new Key("PauseKey", 0x19, "Pause", 19),
      new Key("TweakKey", 0x58, "InGameUI", 69),
      new Key("FrameCount", 0x57, "PerfOverlay", 68),
      new Key("VolumeDown", 0x0C, "VolumeDown", 45),
      new Key("VolumeUp", 0x0D, "VolumeUp", 46),
      new Key("DebugBalls", 0x18, "DebugBalls", 18),
      new Key("Debugger", 0x20, "Debugger", 7),
      new Key("JoyCustom1Key", 0xC8, "Custom1", 0),
      new Key("JoyCustom2Key", 0xD0, "Custom2", 0),
      new Key("JoyCustom3Key", 0xCB, "Custom3", 0),
      new Key("JoyCustom4Key", 0xCD, "Custom4", 0));

  private static final String EXIT_ACTION = "ExitGame";
  private static final int EXIT_LEGACY_DEFAULT = 0x10;
  private static final int EXIT_DEFAULT_CODE = 41;

  private static final Map<Integer, String> KEY_NAMES = Map.ofEntries(
      Map.entry(39, "0"), Map.entry(40, "Return"), Map.entry(41, "Escape"), Map.entry(42, "Backspace"), Map.entry(43, "Tab"),
      Map.entry(44, "Space"), Map.entry(45, "-"), Map.entry(46, "="), Map.entry(47, "["), Map.entry(48, "]"), Map.entry(49, "\\"),
      Map.entry(51, ";"), Map.entry(52, "'"), Map.entry(53, "`"), Map.entry(54, ","), Map.entry(55, "."), Map.entry(56, "/"),
      Map.entry(57, "Caps Lock"), Map.entry(70, "Print"), Map.entry(71, "Scroll Lock"), Map.entry(72, "Pause"),
      Map.entry(73, "Insert"), Map.entry(74, "Home"), Map.entry(75, "Page Up"), Map.entry(76, "Delete"), Map.entry(77, "End"),
      Map.entry(78, "Page Down"), Map.entry(79, "Right"), Map.entry(80, "Left"), Map.entry(81, "Down"), Map.entry(82, "Up"),
      Map.entry(83, "Num Lock"), Map.entry(84, "Numpad /"), Map.entry(85, "Numpad *"), Map.entry(86, "Numpad -"),
      Map.entry(87, "Numpad +"), Map.entry(88, "Numpad Enter"), Map.entry(98, "Numpad 0"), Map.entry(99, "Numpad ."),
      Map.entry(224, "Left Ctrl"), Map.entry(225, "Left Shift"), Map.entry(226, "Left Alt"), Map.entry(227, "Left Win"),
      Map.entry(228, "Right Ctrl"), Map.entry(229, "Right Shift"), Map.entry(230, "Right Alt"), Map.entry(231, "Right Win"));

  private VpxLegacyInput() {
  }

  /**
   * @param values  the values to write into the VPinballX.ini by section
   * @param preview the values with the names of the keys, one per line
   */
  record Conversion(@NonNull Map<String, Map<String, String>> values, @NonNull String preview) {
    int count() {
      return values.values().stream().mapToInt(Map::size).sum();
    }
  }

  /**
   * @return true if the ini has keys of VPX 10.8
   */
  static boolean hasKeys(@NonNull Map<String, Map<String, String>> values) {
    return KEYS.stream().anyMatch(key -> legacyValue(values, key.legacyKey()) != null) || legacyValue(values, "ExitGameKey") != null;
  }

  /**
   * @param legacy  the values of the ini with the 10.8 settings, see {@link VpxIni#readValues(java.io.File)}
   * @param current the values of the ini VPX 10.9 uses, may be the same ones
   * @return null if nothing the user has changed in VPX 10.8 is missing. The defaults of VPX 10.8 that differ from the ones of
   * VPX 10.9 are only converted together with such a setting.
   */
  @Nullable
  static Conversion convert(@NonNull Map<String, Map<String, String>> legacy, @NonNull Map<String, Map<String, String>> current) {
    Map<String, String> mappings = new LinkedHashMap<>();
    List<String> preview = new ArrayList<>();
    boolean changedByUser = false;
    for (Key key : KEYS) {
      int legacyCode = parseInt(legacyValue(legacy, key.legacyKey()));
      int code = VpxInputService.toSdlCode(legacyCode);
      if (code != 0 && code != key.defaultCode() && !isMapped(current, key.action())) {
        mappings.put(MAPPING + key.action(), "Key;" + code);
        preview.add(toPreview(key.action(), List.of(code)));
        changedByUser |= legacyCode != key.legacyDefault();
      }
    }

    List<Integer> exitCodes = getExitCodes(legacy);
    if (!exitCodes.isEmpty() && !exitCodes.equals(List.of(EXIT_DEFAULT_CODE)) && !isMapped(current, EXIT_ACTION)) {
      mappings.put(MAPPING + EXIT_ACTION, exitCodes.stream().map(code -> "Key;" + code).collect(Collectors.joining(" | ")));
      preview.add(toPreview(EXIT_ACTION, exitCodes));
      // also if it is the default: "Q" does not exit a table of VPX 10.9 anymore
      changedByUser = true;
    }
    if (!changedByUser) {
      return null;
    }

    Map<String, Map<String, String>> values = new LinkedHashMap<>();
    values.put(INPUT, mappings);
    // off by default in VPX 10.8, on in VPX 10.9
    if (Boolean.FALSE.equals(VpxIni.parseBool(legacyValue(legacy, "TiltSensCB"))) && value(current, PLAYER, "SimulatedPlumb") == null) {
      values.put(PLAYER, Map.of("SimulatedPlumb", "0"));
      preview.add("[Player] SimulatedPlumb = 0");
    }
    return new Conversion(values, String.join("\n", preview));
  }

  /**
   * VPX 10.8 exits a table with its exit key and with Escape, unless it is disabled.
   *
   * @return empty if nothing is set
   */
  @NonNull
  private static List<Integer> getExitCodes(@NonNull Map<String, Map<String, String>> legacy) {
    String exitKey = legacyValue(legacy, "ExitGameKey");
    boolean escapeDisabled = Boolean.TRUE.equals(VpxIni.parseBool(legacyValue(legacy, "DisableESC")));
    if (exitKey == null && !escapeDisabled) {
      return List.of();
    }
    List<Integer> codes = new ArrayList<>();
    codes.add(VpxInputService.toSdlCode(exitKey != null ? parseInt(exitKey) : EXIT_LEGACY_DEFAULT));
    if (!escapeDisabled) {
      String escapeKey = legacyValue(legacy, "EscapeKey");
      codes.add(VpxInputService.toSdlCode(escapeKey != null ? parseInt(escapeKey) : DIK_ESCAPE));
    }
    return codes.stream().filter(code -> code != 0).distinct().toList();
  }

  /**
   * @return true if VPX 10.8 had an analog plunger or nudge that is not set up in VPX 10.9
   */
  static boolean isSensorMissing(@NonNull Map<String, Map<String, String>> legacy, @NonNull Map<String, Map<String, String>> current) {
    boolean plunger = parseInt(legacyValue(legacy, "PlungerAxis")) > 0;
    boolean nudge = !Boolean.FALSE.equals(VpxIni.parseBool(legacyValue(legacy, "PBWEnabled")))
        && (parseInt(legacyValue(legacy, "LRAxis")) > 0 || parseInt(legacyValue(legacy, "UDAxis")) > 0);
    return (plunger && parseInt(value(current, INPUT, "PlungerSensorCount")) == 0)
        || (nudge && parseInt(value(current, INPUT, "NudgeSensorCount")) == 0);
  }

  private static boolean isMapped(@NonNull Map<String, Map<String, String>> current, @NonNull String action) {
    return value(current, INPUT, MAPPING + action) != null;
  }

  @Nullable
  private static String legacyValue(@NonNull Map<String, Map<String, String>> values, @NonNull String key) {
    return value(values, PLAYER, key);
  }

  @Nullable
  private static String value(@NonNull Map<String, Map<String, String>> values, @NonNull String section, @NonNull String key) {
    return values.getOrDefault(section.toLowerCase(Locale.ROOT), Map.of()).get(key.toLowerCase(Locale.ROOT));
  }

  private static int parseInt(@Nullable String value) {
    try {
      return value == null ? 0 : Integer.parseInt(value.strip());
    }
    catch (NumberFormatException e) {
      return 0;
    }
  }

  @NonNull
  private static String toPreview(@NonNull String action, @NonNull List<Integer> codes) {
    return action + ": " + codes.stream().map(VpxLegacyInput::getKeyName).collect(Collectors.joining(" | "));
  }

  @NonNull
  static String getKeyName(int code) {
    if (code >= 4 && code <= 29) {
      return String.valueOf((char) ('A' + code - 4));
    }
    if (code >= 30 && code <= 38) {
      return String.valueOf(code - 29);
    }
    if (code >= 58 && code <= 69) {
      return "F" + (code - 57);
    }
    if (code >= 89 && code <= 97) {
      return "Numpad " + (code - 88);
    }
    return KEY_NAMES.getOrDefault(code, "Key " + code);
  }
}
