package de.mephisto.vpin.server.doftester;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.function.BiPredicate;

/**
 * Reads the DOF config files. There is one file per output controller, a table can have toys in all of them.
 */
public class DOFTesterIniParser {
  private static final Logger LOG = LoggerFactory.getLogger(DOFTesterIniParser.class);

  /**
   * The ROM lookup of DOF (LedControlConfigList.GetTableConfigDictionary). A step is only used if the previous
   * one has no match in any file. The last one is case-sensitive in DOF too.
   */
  private static final List<BiPredicate<String, String>> ROM_MATCHERS = List.of(
      (rom, entry) -> rom.equalsIgnoreCase(entry),
      (rom, entry) -> Strings.CI.startsWith(rom, entry + "_"),
      (rom, entry) -> rom.startsWith(entry)
  );

  /**
   * @param trigger       the trigger to test the toy with
   * @param alsoTriggered the names of the other toys that react to the same trigger
   */
  record Toy(@NonNull String name, @NonNull DOFTrigger trigger, @NonNull List<String> alsoTriggered) {
  }

  private final List<ConfigFile> configFiles = new ArrayList<>();

  public DOFTesterIniParser(@NonNull List<File> iniFiles) throws IOException {
    for (File iniFile : iniFiles) {
      ConfigFile configFile = new ConfigFile(iniFile);
      configFiles.add(configFile);
      LOG.info("Parsed DOF ini {}: {} ROMs, {} toy columns", iniFile.getName(), configFile.rows.size(), configFile.columns.size());
    }
  }

  /**
   * Returns the ROM names of all table configs, sorted case-insensitive.
   */
  @NonNull
  List<String> getRomNames() {
    Set<String> result = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    configFiles.forEach(configFile -> result.addAll(configFile.rows.keySet()));
    return new ArrayList<>(result);
  }

  public boolean isMapped(@NonNull String romName) {
    return !getTriggersByToy(romName).isEmpty();
  }

  /**
   * Returns the toys of the table, each with the trigger that activates the fewest other toys.
   */
  @NonNull
  List<Toy> getToys(@NonNull String romName) {
    Map<String, List<DOFTrigger>> triggersByToy = getTriggersByToy(romName);

    Map<String, Set<String>> toysByElement = new HashMap<>();
    triggersByToy.forEach((toy, triggers) -> triggers.forEach(trigger -> trigger.elements().keySet()
        .forEach(element -> toysByElement.computeIfAbsent(element, e -> new LinkedHashSet<>()).add(toy))));

    List<Toy> result = new ArrayList<>();
    triggersByToy.forEach((name, triggers) -> result.add(triggers.stream()
        .map(trigger -> new Toy(name, trigger, getOtherToys(name, trigger, toysByElement)))
        .min(Comparator.comparing((Toy toy) -> toy.trigger().inverted()).thenComparing(toy -> toy.alsoTriggered().size()))
        .orElseThrow()));
    return result;
  }

  private static List<String> getOtherToys(String name, DOFTrigger trigger, Map<String, Set<String>> toysByElement) {
    return trigger.elements().keySet().stream()
        .flatMap(element -> toysByElement.get(element).stream())
        .filter(toy -> !toy.equals(name))
        .distinct()
        .toList();
  }

  private Map<String, List<DOFTrigger>> getTriggersByToy(@NonNull String romName) {
    Map<String, List<DOFTrigger>> result = new LinkedHashMap<>();
    findEntries(romName).forEach((configFile, entry) -> configFile.collectTriggers(entry, result));
    return result;
  }

  private Map<ConfigFile, String> findEntries(@NonNull String romName) {
    Map<ConfigFile, String> result = new LinkedHashMap<>();
    for (BiPredicate<String, String> matcher : ROM_MATCHERS) {
      for (ConfigFile configFile : configFiles) {
        for (String entry : configFile.rows.keySet()) {
          if (matcher.test(romName, entry)) {
            result.put(configFile, entry);
            break;
          }
        }
      }
      if (!result.isEmpty()) {
        break;
      }
    }
    return result;
  }

  private static class ConfigFile {
    private final List<String> columns = new ArrayList<>();
    private final Map<String, String> rows = new LinkedHashMap<>();
    private final Map<String, String> variables = new LinkedHashMap<>();
    private final Map<String, Map<String, String>> tableVariables = new HashMap<>();

    ConfigFile(@NonNull File iniFile) throws IOException {
      String section = "";
      // the files are not always UTF-8, with this charset no byte is invalid
      for (String rawLine : Files.readAllLines(iniFile.toPath(), StandardCharsets.ISO_8859_1)) {
        String line = rawLine.trim();
        if (line.startsWith("[") && line.endsWith("]")) {
          section = line.toLowerCase();
          continue;
        }
        switch (section) {
          case "[config dof]", "[config outs]" -> parseConfigLine(line);
          case "[variables dof]" -> parseVariable(line, variables);
          case "[tablevariables]" -> parseTableVariables(line);
          default -> {
          }
        }
      }
    }

    private void parseConfigLine(@NonNull String line) {
      if (line.startsWith("#")) {
        if (columns.isEmpty()) {
          for (String column : line.substring(1).split(",")) {
            columns.add(StringUtils.strip(column.trim(), "\""));
          }
        }
        return;
      }
      String romName = StringUtils.substringBefore(line, ",").trim();
      if (!romName.isEmpty()) {
        rows.putIfAbsent(romName, line);
      }
    }

    private void parseTableVariables(@NonNull String line) {
      Map<String, String> values = tableVariables.computeIfAbsent(StringUtils.substringBefore(line, ",").trim(), k -> new LinkedHashMap<>());
      for (String variable : StringUtils.substringAfter(line, ",").split("/")) {
        parseVariable(variable, values);
      }
    }

    private static void parseVariable(@NonNull String definition, @NonNull Map<String, String> target) {
      int separator = definition.indexOf('=');
      if (separator > 0) {
        target.putIfAbsent(definition.substring(0, separator).trim(), StringUtils.strip(definition.substring(separator + 1), " {}"));
      }
    }

    void collectTriggers(@NonNull String entry, @NonNull Map<String, List<DOFTrigger>> triggersByToy) {
      String row = replaceVariables(rows.get(entry), tableVariables.getOrDefault(entry, Collections.emptyMap()));
      row = replaceVariables(row, variables);

      // the header has a column for every output, but there is only one cell for the three outputs of an RGB toy
      int output = 1;
      String[] cells = row.split(",(?![^()]*\\))");
      for (int i = 1; i < cells.length; i++) {
        String[] settings = cells[i].split("/");
        String toy = getToyName(output);
        output += Arrays.stream(settings).anyMatch(DOFTrigger::isRgb) ? 3 : 1;
        if (toy.isEmpty()) {
          continue;
        }
        for (String setting : settings) {
          List<DOFTrigger> triggers = DOFTrigger.parse(setting);
          if (!triggers.isEmpty()) {
            triggersByToy.computeIfAbsent(toy, t -> new ArrayList<>()).addAll(triggers);
          }
        }
      }
    }

    private String getToyName(int output) {
      if (columns.isEmpty()) {
        // old config files have no header
        return "Output " + output;
      }
      return output < columns.size() ? columns.get(output) : "";
    }

    private static String replaceVariables(@NonNull String row, @NonNull Map<String, String> variables) {
      String result = row;
      if (result.contains("@")) {
        for (Map.Entry<String, String> variable : variables.entrySet()) {
          result = result.replace("@" + variable.getKey() + "@", variable.getValue());
        }
      }
      return result;
    }
  }
}
