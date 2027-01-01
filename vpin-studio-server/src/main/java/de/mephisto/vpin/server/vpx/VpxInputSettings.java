package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Finds plunger, nudge, lockbar and button settings that have been saved into a VPinballX.ini the frontend does not use: VPX
 * 10.9 saves them into the AppData folder if it is started without the launch options (-PrefPath, -Ini) of the frontend.
 */
final class VpxInputSettings {
  private final static Logger LOG = LoggerFactory.getLogger(VpxInputSettings.class);

  private static final Pattern PLAYER_KEYS = Pattern.compile("(lockbar|nudge|tilt|plunger).*", Pattern.CASE_INSENSITIVE);
  /** the elements of a device: "code;type;label", the label differs between VPX builds */
  private static final String DEVICE_PREFIX = "device.";
  private static final Pattern DEVICE_ELEMENT = Pattern.compile("(-?\\d+;[^;]*);.*");

  private VpxInputSettings() {
  }

  /**
   * @param source the file with the settings
   * @param values the differing values by section
   */
  record Difference(@NonNull File source, @NonNull Map<String, Map<String, String>> values) {
    int count() {
      return values.values().stream().mapToInt(Map::size).sum();
    }
  }

  /**
   * @param unused the ini VPX uses without launch options
   * @param used   the ini of the frontend
   * @return null if the files are the same one, the used one has been saved later or the settings do not differ
   */
  @Nullable
  static Difference findNewer(@Nullable File unused, @Nullable File used) {
    if (unused == null || used == null || !unused.isFile() || !used.isFile()
        || unused.getAbsoluteFile().equals(used.getAbsoluteFile()) || unused.lastModified() <= used.lastModified()) {
      return null;
    }
    try {
      Map<String, Map<String, String>> values = getDifferences(VpxIni.readSections(unused), VpxIni.readSections(used));
      return values.isEmpty() ? null : new Difference(unused, values);
    }
    catch (IOException e) {
      LOG.warn("Failed to compare {} with {}: {}", unused.getAbsolutePath(), used.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  @NonNull
  static Map<String, Map<String, String>> getDifferences(@NonNull Map<String, Map<String, String>> unused, @NonNull Map<String, Map<String, String>> used) {
    Map<String, String> usedValues = new HashMap<>();
    used.forEach((section, keys) -> keys.forEach((key, value) -> usedValues.put(toKey(section, key), value)));

    Map<String, Map<String, String>> result = new LinkedHashMap<>();
    unused.forEach((section, keys) -> keys.forEach((key, value) -> {
      if (!"input".equalsIgnoreCase(section) && !("player".equalsIgnoreCase(section) && PLAYER_KEYS.matcher(key).matches())) {
        return;
      }
      String current = usedValues.getOrDefault(toKey(section, key), "");
      if (!normalize(key, current).equals(normalize(key, value))) {
        result.computeIfAbsent(section, s -> new LinkedHashMap<>()).put(key, value);
      }
    }));
    return result;
  }

  private static String toKey(String section, String key) {
    return (section + "/" + key).toLowerCase(Locale.ROOT);
  }

  private static String normalize(String key, String value) {
    return key.toLowerCase(Locale.ROOT).startsWith(DEVICE_PREFIX) ? DEVICE_ELEMENT.matcher(value).replaceFirst("$1") : value;
  }
}
