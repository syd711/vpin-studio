package de.mephisto.vpin.server.directb2s;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A size or position of a .res file: pixels, or a percentage of the screen size (e.g. "100%") as supported by the B2S
 * servers.
 */
class ScreenResValue {

  static boolean isPercent(@Nullable String raw) {
    return raw != null && raw.trim().endsWith("%");
  }

  /**
   * @param screenSize the width or height of the screen in pixels, 0 if unknown
   * @return the value in pixels, 0 if it is invalid
   */
  static int parse(@Nullable String raw, int screenSize) {
    if (!isPercent(raw)) {
      return BackglassService.parseIntSafe(raw);
    }
    try {
      String value = raw.trim();
      // B2S rounds half to even too
      return (int) Math.rint(screenSize * Double.parseDouble(value.substring(0, value.length() - 1).trim()) / 100);
    }
    catch (NumberFormatException e) {
      return 0;
    }
  }

  /**
   * @param raw the value of the existing file, a percentage is kept as long as it still results in the given pixels
   */
  @NonNull
  static String format(int pixels, @Nullable String raw, int screenSize) {
    return isPercent(raw) && parse(raw, screenSize) == pixels ? raw.trim() : Integer.toString(pixels);
  }
}
