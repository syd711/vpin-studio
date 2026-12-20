package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.util.FileUpdateWriter;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The window settings of a table ini that was written by VPX 10.8.x. VPX 10.9 builds its windows from the table settings
 * (a table ini overrides the VPinballX.ini), and it selects the display of a window by its name ("SDL name [x, y]",
 * vpinball {@code Window::GetDisplayConfig}). Older versions wrote a display index into the same keys
 * ({@code PlayfieldDisplay = 1}) and window positions on the desktop: VPX 10.9 does not find such a display and puts
 * the window on the primary display, whatever the VPinballX.ini says.
 */
public class VpxTableIniWindows {
  private final static Logger LOG = LoggerFactory.getLogger(VpxTableIniWindows.class);

  /**
   * The display id of VPX 10.9: the display name with its position, e.g. "\\.\DISPLAY2 [1920, 0]".
   */
  private static final Pattern DISPLAY_ID = Pattern.compile(".*\\[\\s*-?\\d+\\s*,\\s*-?\\d+\\s*]\\s*");

  /**
   * Section and key prefix of the playfield, backglass, score view and topper window.
   */
  private static final String[][] WINDOWS = {{"Player", "Playfield"}, {"Backglass", "Backglass"}, {"ScoreView", "ScoreView"}, {"Topper", "Topper"}};

  /**
   * Removes the display and position of every window whose display is set in an older format, so that the ones of the
   * VPinballX.ini apply. Other settings of the ini are kept.
   *
   * @return the removed keys, empty if nothing was changed
   */
  @NonNull
  public static List<String> removeLegacyDisplayKeys(@NonNull File ini) throws IOException {
    List<String> removed = new ArrayList<>();
    if (!ini.isFile()) {
      return removed;
    }
    Map<String, Map<String, String>> values = VpxIni.readValues(ini);
    FileUpdateWriter writer = null;
    for (String[] window : WINDOWS) {
      String section = window[0];
      String prefix = window[1];
      Map<String, String> sectionValues = values.getOrDefault(section.toLowerCase(Locale.ROOT), Map.of());
      String display = sectionValues.get((prefix + "Display").toLowerCase(Locale.ROOT));
      if (display == null || display.isBlank() || DISPLAY_ID.matcher(display).matches()) {
        continue;
      }
      if (writer == null) {
        writer = new FileUpdateWriter();
        writer.read(ini.toPath());
      }
      for (String key : new String[]{prefix + "Display", prefix + "WndX", prefix + "WndY"}) {
        if (sectionValues.containsKey(key.toLowerCase(Locale.ROOT)) && writer.removeLine(key, section)) {
          removed.add("[" + section + "] " + key);
        }
      }
    }
    if (writer != null && !removed.isEmpty()) {
      writer.write(ini.toPath());
      LOG.info("Removed the window settings of VPX 10.8 {} from {}, the ones of the VPinballX.ini apply", removed, ini.getAbsolutePath());
    }
    return removed;
  }
}
