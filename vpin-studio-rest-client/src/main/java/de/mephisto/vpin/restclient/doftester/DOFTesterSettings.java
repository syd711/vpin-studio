package de.mephisto.vpin.restclient.doftester;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class DOFTesterSettings extends JsonSettings {
  // coils must not be powered for long
  public static final int MIN_DURATION = 10;
  public static final int MAX_DURATION = 2000;

  public static final int DEFAULT_DURATION = 200;
  // slow toys that need some time to spin up
  public static final int DEFAULT_SLOW_TOY_DURATION = 2000;

  /**
   * The test duration per toy name (the column name of the DOF config), case-insensitive.
   */
  private Map<String, Integer> toyDurations = new HashMap<>();

  public Map<String, Integer> getToyDurations() {
    return toyDurations;
  }

  public void setToyDurations(Map<String, Integer> toyDurations) {
    this.toyDurations = toyDurations;
  }

  public int getToyDuration(String toyName) {
    Integer duration = toyDurations.get(toKey(toyName));
    if (duration != null) {
      return Math.clamp(duration, MIN_DURATION, MAX_DURATION);
    }
    return getDefaultDuration(toyName);
  }

  public void setToyDuration(String toyName, int duration) {
    toyDurations.put(toKey(toyName), Math.clamp(duration, MIN_DURATION, MAX_DURATION));
  }

  public static int getDefaultDuration(String toyName) {
    String key = toKey(toyName);
    return key.contains("shaker") || key.contains("beacon") ? DEFAULT_SLOW_TOY_DURATION : DEFAULT_DURATION;
  }

  private static String toKey(String toyName) {
    return toyName == null ? "" : toyName.trim().toLowerCase(Locale.ROOT);
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.DOF_TESTER_SETTINGS;
  }
}
