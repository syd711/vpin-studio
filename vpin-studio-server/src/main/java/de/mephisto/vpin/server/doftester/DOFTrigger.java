package de.mephisto.vpin.server.doftester;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The table elements (e.g. "S24", "$Name") and their values that activate a toy.
 *
 * @param inverted the toy is switched off by the trigger instead of on
 */
record DOFTrigger(@NonNull Map<String, Integer> elements, boolean inverted) {
  private static final int VALUE_ON = 255;

  // the letters of DOF's TableElementTypeEnum
  private static final String ELEMENT = "(?:[LWSGMNEDCB]\\d{1,9}|\\$\\w+)";
  private static final Pattern ELEMENT_PATTERN = Pattern.compile(ELEMENT, Pattern.CASE_INSENSITIVE);
  private static final Pattern TRIGGER_PATTERN = Pattern.compile("^[^|\\s]+(?:\\s*\\|\\s*[^|\\s]+)*");
  private static final Pattern ELEMENT_VALUE_PATTERN = Pattern.compile("(" + ELEMENT + ")(?:\\s*=\\s*(\\d{1,3}))?", Pattern.CASE_INSENSITIVE);
  private static final Pattern COMPARISON_PATTERN = Pattern.compile("(" + ELEMENT + ")\\s*(<>|>=|<=|=|>|<)\\s*(\\d{1,9})", Pattern.CASE_INSENSITIVE);

  // everything that consists of letters only, but is no color (TableConfigSetting.ParseSettingData)
  private static final Pattern COLOR_PATTERN = Pattern.compile("#[0-9A-F]+|(?!(?:BLINK|INVERT|NOBOOL|SHP.+|APC.+|ASD.|AAD.|AAB.|AD.)$)[A-Z_]{3,}", Pattern.CASE_INSENSITIVE);

  /**
   * Returns true if the setting belongs to an RGB toy, e.g. "S24 Red".
   */
  static boolean isRgb(@NonNull String setting) {
    String value = setting.trim();
    String parameters = value.startsWith("(") ? value.substring(value.lastIndexOf(')') + 1) : TRIGGER_PATTERN.matcher(value).replaceFirst("");
    return Arrays.stream(parameters.trim().split("\\s+")).anyMatch(parameter -> COLOR_PATTERN.matcher(parameter).matches());
  }

  /**
   * Parses a single setting of a toy, e.g. "S24 I60", "W49|W50 60" or "(W8 = 0 and S14 = 1) 300".
   *
   * @return the alternatives that activate the toy, empty for static settings like "ON"
   */
  @NonNull
  static List<DOFTrigger> parse(@NonNull String setting) {
    String value = setting.trim();
    boolean inverted = value.toLowerCase().contains(" invert");
    if (value.startsWith("(")) {
      Map<String, Integer> elements = parseCondition(value);
      return elements.isEmpty() ? Collections.emptyList() : List.of(new DOFTrigger(elements, inverted));
    }

    List<DOFTrigger> result = new ArrayList<>();
    Matcher matcher = TRIGGER_PATTERN.matcher(value);
    if (matcher.find()) {
      for (String element : matcher.group().split("\\|")) {
        if (ELEMENT_PATTERN.matcher(element.trim()).matches()) {
          result.add(new DOFTrigger(Map.of(element.trim().toUpperCase(), VALUE_ON), inverted));
        }
      }
    }
    return result;
  }

  /**
   * Parses the trigger of a custom event: table elements separated by "+", "|" or ",", each with an optional value,
   * e.g. "E900", "S24 + W5" or "L88=128". All elements are set at the same time.
   *
   * @return the trigger or null if the value contains anything else than table elements
   */
  @Nullable
  static DOFTrigger parseElements(@Nullable String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    Map<String, Integer> elements = new LinkedHashMap<>();
    for (String token : value.trim().split("[+|,]", -1)) {
      Matcher matcher = ELEMENT_VALUE_PATTERN.matcher(token.trim());
      if (!matcher.matches()) {
        return null;
      }
      int elementValue = matcher.group(2) != null ? Math.clamp(Integer.parseInt(matcher.group(2)), 1, VALUE_ON) : VALUE_ON;
      elements.put(matcher.group(1).toUpperCase(), elementValue);
    }
    return new DOFTrigger(elements, false);
  }

  /**
   * Returns the values that fulfill all comparisons. Elements that have to be 0 are skipped, because that is their initial value.
   */
  private static Map<String, Integer> parseCondition(@NonNull String condition) {
    Map<String, Integer> elements = new LinkedHashMap<>();
    Matcher matcher = COMPARISON_PATTERN.matcher(condition);
    while (matcher.find()) {
      int number = Integer.parseInt(matcher.group(3));
      int value = switch (matcher.group(2)) {
        case "=", ">=" -> number;
        case ">" -> number + 1;
        case "<>" -> number == 0 ? 1 : 0;
        default -> 0;
      };
      if (value > 0) {
        elements.put(matcher.group(1).toUpperCase(), value);
      }
    }
    return elements;
  }

  @Override
  public String toString() {
    return String.join(" + ", elements.keySet());
  }
}
