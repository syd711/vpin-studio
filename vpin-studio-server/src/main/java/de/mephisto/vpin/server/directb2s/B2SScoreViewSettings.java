package de.mephisto.vpin.server.directb2s;

import org.jspecify.annotations.NonNull;

import java.util.Map;

/**
 * The score view settings of the VPinballX.ini of VPX 10.9 that decide if the B2S plugin draws the score view window.
 * <ul>
 *   <li>{@code [ScoreView] ScoreViewOutput}: 0 disabled (default), 1 floating window, 2 embedded in the playfield</li>
 *   <li>{@code [ScoreView] Priority.<renderer id>}: the renderer with the highest value draws the window (default 0),
 *   a negative value removes the renderer (vpinball {@code Player::OnAuxRendererChanged}). Ids: B2S, Nixie, PUP,
 *   VPX.Frontend.</li>
 * </ul>
 * A table ini can override these values, this is not checked here.
 */
public class B2SScoreViewSettings {

  private static final String SECTION = "scoreview";
  private static final String OUTPUT = "scoreviewoutput";
  private static final String PRIORITY_PREFIX = "priority.";
  private static final String B2S_PRIORITY = PRIORITY_PREFIX + "b2s";

  private B2SScoreViewSettings() {
  }

  /**
   * @param iniValues the values of the VPinballX.ini, sections and keys in lower case
   * @return true if the score view is enabled and the B2S plugin is the renderer with the highest priority (on equal
   * priorities B2S is assumed to win, as it does for backglasses with a DMD image)
   */
  public static boolean isB2SScoreView(@NonNull Map<String, Map<String, String>> iniValues) {
    Map<String, String> section = iniValues.getOrDefault(SECTION, Map.of());
    if (parseInt(section.get(OUTPUT), 0) == 0) {
      return false;
    }
    int b2sPriority = parseInt(section.get(B2S_PRIORITY), 0);
    if (b2sPriority < 0) {
      return false;
    }
    for (Map.Entry<String, String> entry : section.entrySet()) {
      String key = entry.getKey();
      if (key.startsWith(PRIORITY_PREFIX) && !key.equals(B2S_PRIORITY) && parseInt(entry.getValue(), 0) > b2sPriority) {
        return false;
      }
    }
    return true;
  }

  private static int parseInt(String value, int defaultValue) {
    if (value == null) {
      return defaultValue;
    }
    try {
      return Integer.parseInt(value.trim());
    }
    catch (NumberFormatException e) {
      return defaultValue;
    }
  }
}
