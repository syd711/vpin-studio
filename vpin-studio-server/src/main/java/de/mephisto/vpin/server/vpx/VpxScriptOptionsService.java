package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.TableScriptOption;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class VpxScriptOptionsService {

  private static final Logger LOG = LoggerFactory.getLogger(VpxScriptOptionsService.class);

  /**
   * VPX build that derives the ini key from the option name (vpinball dcf0a0714): the trimmed name with all characters
   * except ASCII letters and digits replaced by "_". The values below the plain name are not read anymore.
   */
  private static final int OPTION_ID_BUILD = 4085;

  /**
   * VPX build that stores On/Off, Show/Hide and True/False options as logical value, i.e. 1 is always "On" (vpinball
   * 0ec60922b). Between both builds, 1 was the second entry.
   */
  private static final int LOGICAL_TOGGLE_BUILD = 6221;

  private static final Set<String> TOGGLES = Set.of("off|on", "hide|show", "false|true");
  private static final Set<String> REVERSED_TOGGLES = Set.of("on|off", "show|hide", "true|false");

  /* VPX uses TableOption to store data (not TableOptions) */
  static final String INI_SECTION = "TableOption";

  private static final Pattern OPTION_PATTERN = Pattern.compile(
      "^[^'\n]*\\w+\\.Option\\s*\\(\\s*" +
          "\"([^\"]+)\"\\s*,\\s*" +
          "([+-]?[\\d]*\\.?[\\d]+(?:[eE][+-]?[\\d]+)?)\\s*,\\s*" +
          "([+-]?[\\d]*\\.?[\\d]+(?:[eE][+-]?[\\d]+)?)\\s*,\\s*" +
          "([+-]?[\\d]*\\.?[\\d]+(?:[eE][+-]?[\\d]+)?)\\s*,\\s*" +
          "([+-]?[\\d]*\\.?[\\d]+(?:[eE][+-]?[\\d]+)?)\\s*,\\s*" +
          "([012])" +
          "(?:\\s*,\\s*Array\\s*\\((.*?)\\))?" +
          "\\s*\\)",
      Pattern.CASE_INSENSITIVE | Pattern.MULTILINE
  );

  private static final Pattern ARRAY_STRING_PATTERN = Pattern.compile("\"([^\"]+)\"");

  @Autowired
  private GameService gameService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  // ── Public API ────────────────────────────────────────────────────────────

  public List<TableScriptOption> getOptions(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      LOG.warn("getOptions: game {} not found", gameId);
      return new ArrayList<>();
    }

    // the script VPX runs, i.e. a .vbs override if there is one
    if (game.getGameFile().exists()) {
      String script = vpxService.getScript(game);
      if (script == null || script.isBlank()) {
        LOG.debug("getOptions: no script content for game {}", gameId);
        return new ArrayList<>();
      }

      List<TableScriptOption> options = parseOptions(script);
      populateCurrentValues(options, game);
      return options;
    }

    return Collections.emptyList();
  }

  /**
   * Writes the changed options into the ini of the table, the other values of the ini are kept. Options that are set to
   * their default are removed, VPX uses the default of the script then.
   */
  public boolean saveOptions(int gameId, List<TableScriptOption> options) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      LOG.warn("saveOptions: game {} not found", gameId);
      return false;
    }

    try {
      String version = getVersion(game);
      Map<String, String> section = readSection(game);
      Map<String, String> changed = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      Set<String> removed = new HashSet<>();
      for (TableScriptOption option : options) {
        String key = getKey(option, version);
        String existing = section.get(key.toLowerCase(Locale.ROOT));
        if (isSame(option.getCurrentValue(), toScriptValue(option, existing, version))) {
          continue;
        }
        if (isSame(option.getCurrentValue(), option.getDefaultValue())) {
          removed.add(key);
        }
        else {
          changed.put(key, toIniValue(option, version));
        }
      }
      if (changed.isEmpty() && removed.isEmpty()) {
        return true;
      }
      if (vpxSettingsService.isVpxRunning()) {
        LOG.warn("saveOptions: VPX is running and overwrites the ini of the table when it exits, the options of game {} have not been saved", gameId);
        return false;
      }

      game.updateTableIni(ini -> {
        if (!ini.isFile()) {
          StringBuilder text = new StringBuilder("[" + INI_SECTION + "]\r\n");
          changed.forEach((key, value) -> text.append(key).append(" = ").append(value).append("\r\n"));
          Files.writeString(ini.toPath(), text.toString(), StandardCharsets.UTF_8);
          return true;
        }
        boolean updated = !changed.isEmpty() && VpxIni.setValues(ini, INI_SECTION, changed);
        updated |= !removed.isEmpty() && VpxIni.removeValues(ini, INI_SECTION, removed);
        return updated;
      });
      LOG.info("saveOptions: changed {} and reset {} options for game {} in {}", changed.size(), removed.size(), gameId, game.getTableIniFile());
      return true;
    }
    catch (Exception e) {
      LOG.error("saveOptions: failed to write INI for game {}: {}", gameId, e.getMessage(), e);
      return false;
    }
  }

  // ── Private helpers ───────────────────────────────────────────────────────

  List<TableScriptOption> parseOptions(String script) {
    List<TableScriptOption> result = new ArrayList<>();
    Matcher m = OPTION_PATTERN.matcher(script);

    while (m.find()) {
      String name = m.group(1).trim();
      if (result.stream().anyMatch(o -> o.getName().equalsIgnoreCase(name))) {
        continue;
      }

      try {
        double min = Double.parseDouble(m.group(2));
        double max = Double.parseDouble(m.group(3));
        double step = Double.parseDouble(m.group(4));
        double def = Double.parseDouble(m.group(5));
        int unit = Integer.parseInt(m.group(6));

        TableScriptOption option = new TableScriptOption(name, min, max, step, def, unit);

        String arrayContent = m.group(7);
        if (arrayContent != null) {
          List<String> labels = new ArrayList<>();
          Matcher am = ARRAY_STRING_PATTERN.matcher(arrayContent);
          while (am.find()) {
            labels.add(am.group(1));
          }
          option.setLiteralOptions(labels);
        }

        result.add(option);
      }
      catch (NumberFormatException e) {
        LOG.warn("parseOptions: could not parse numeric arguments for option '{}': {}", name, e.getMessage());
      }
    }

    result.sort(Comparator.comparing(TableScriptOption::getName));
    LOG.info("parseOptions: found {} options", result.size());
    return result;
  }

  private void populateCurrentValues(List<TableScriptOption> options, Game game) {
    if (options.isEmpty()) {
      return;
    }
    Map<String, String> section = Map.of();
    try {
      section = readSection(game);
    }
    catch (Exception e) {
      LOG.warn("populateCurrentValues: could not read the ini of {}: {}", game.getGameDisplayName(), e.getMessage());
    }
    String version = getVersion(game);
    for (TableScriptOption option : options) {
      option.setCurrentValue(toScriptValue(option, section.get(getKey(option, version).toLowerCase(Locale.ROOT)), version));
    }
  }

  /**
   * @return the options saved in the ini VPX uses for the table, with lower case keys
   */
  @NonNull
  private static Map<String, String> readSection(@NonNull Game game) throws IOException {
    File ini = game.getEffectiveIniFile();
    return ini.isFile() ? VpxIni.readValues(ini).getOrDefault(INI_SECTION.toLowerCase(Locale.ROOT), Map.of()) : Map.of();
  }

  @Nullable
  private static String getVersion(@NonNull Game game) {
    return game.getEmulator() != null ? game.getEmulator().getEmulatorVersion() : null;
  }

  @NonNull
  static String getKey(@NonNull TableScriptOption option, @Nullable String version) {
    if (!isBuild(version, OPTION_ID_BUILD)) {
      return option.getName();
    }
    // VPX replaces the bytes of the UTF-8 name
    StringBuilder key = new StringBuilder();
    for (byte b : option.getName().trim().getBytes(StandardCharsets.UTF_8)) {
      char c = (char) (b & 0xFF);
      key.append(c < 128 && Character.isLetterOrDigit(c) ? c : '_');
    }
    return key.toString();
  }

  /**
   * @return the value the script gets for the value of the ini, the default if VPX can't read it
   */
  static double toScriptValue(@NonNull TableScriptOption option, @Nullable String iniValue, @Nullable String version) {
    if (iniValue == null) {
      return option.getDefaultValue();
    }
    if (isBuild(version, OPTION_ID_BUILD) && isToggle(option)) {
      Boolean on = VpxIni.parseBool(iniValue);
      if (on == null) {
        return option.getDefaultValue();
      }
      return on != isReversed(option, version) ? option.getMaxValue() : option.getMinValue();
    }
    try {
      double value = isBuild(version, OPTION_ID_BUILD) && isInteger(option) ? Integer.parseInt(iniValue.trim()) : Double.parseDouble(iniValue.trim());
      return value >= option.getMinValue() && value <= option.getMaxValue() ? value : option.getDefaultValue();
    }
    catch (NumberFormatException e) {
      return option.getDefaultValue();
    }
  }

  @NonNull
  static String toIniValue(@NonNull TableScriptOption option, @Nullable String version) {
    double value = option.getCurrentValue();
    if (isBuild(version, OPTION_ID_BUILD)) {
      if (isToggle(option)) {
        boolean second = isSame(value, option.getMaxValue());
        return second != isReversed(option, version) ? "1" : "0";
      }
      // VPX does not read "1.000000" as integer
      if (isInteger(option)) {
        return String.valueOf(Math.round(value));
      }
    }
    return String.format(Locale.ROOT, "%.6f", value);
  }

  /**
   * VPX shows options with one of these pairs as checkbox and stores a boolean value.
   */
  private static boolean isToggle(@NonNull TableScriptOption option) {
    return TOGGLES.contains(getLabels(option)) || REVERSED_TOGGLES.contains(getLabels(option));
  }

  private static boolean isReversed(@NonNull TableScriptOption option, @Nullable String version) {
    return isBuild(version, LOGICAL_TOGGLE_BUILD) && REVERSED_TOGGLES.contains(getLabels(option));
  }

  @NonNull
  private static String getLabels(@NonNull TableScriptOption option) {
    return option.getLiteralOptions().stream().map(label -> label.trim().toLowerCase(Locale.ROOT)).collect(Collectors.joining("|"));
  }

  /**
   * VPX stores options with a list of values and the ones with whole-numbered steps as integer.
   */
  private static boolean isInteger(@NonNull TableScriptOption option) {
    return option.hasLiteralOptions() || (Math.round(option.getStep()) == 1 && Math.rint(option.getMinValue()) == option.getMinValue());
  }

  private static boolean isSame(double a, double b) {
    return Math.abs(a - b) < 0.0000005;
  }

  /**
   * The build number is the last part of the version (10.9.0.7468) and is counted across all versions. Without a known
   * version or build, the current format is used, see {@link Game#isIniFallbackSupported()}.
   */
  private static boolean isBuild(@Nullable String version, int build) {
    if (version == null || version.isBlank()) {
      return true;
    }
    String[] segments = version.trim().split("\\.");
    if (segments.length < 4 || segments[3].matches("0*")) {
      return VpxIni.compareVersion(version, "10.8.1") >= 0;
    }
    try {
      return Integer.parseInt(segments[3].replaceAll("\\D.*", "")) >= build;
    }
    catch (NumberFormatException e) {
      return true;
    }
  }
}
