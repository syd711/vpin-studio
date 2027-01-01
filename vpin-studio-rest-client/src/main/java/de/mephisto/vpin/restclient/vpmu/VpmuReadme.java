package de.mephisto.vpin.restclient.vpmu;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the ROM sets from the README of a VPMU release: a table per manufacturer with the machines and their sets, and one
 * with the files, keys and downloads of the games. The sets for PinMAME (SPIKE 1) are not listed there.
 * <p>
 * vpin-tools/vpmu/update_romsets.py does the same for the bundled romsets.txt, keep both in sync.
 */
final class VpmuReadme {
  private static final Pattern SYSTEM = Pattern.compile("### (.+)");
  private static final Pattern SET = Pattern.compile("\\| (.+) \\| `([a-z0-9]+_[a-z0-9]+)` \\|");
  private static final Pattern CODE = Pattern.compile("`([^`]+)`");
  private static final Pattern ARCHIVE = Pattern.compile("unzip `([^`]+)` first");
  private static final Pattern VERSION_ONLY = Pattern.compile("for (?:\\S+'s )?(\\d[\\d.]*) .*");
  private static final Pattern SIZE = Pattern.compile("(\\d+) MB");

  private record Requirement(String game, String files, String key, String download) {
  }

  private record Machine(String name, String system, String title) {
  }

  private VpmuReadme() {
  }

  @NonNull
  static List<VpmuRomSet> parse(@NonNull String text) {
    List<Machine> machines = new ArrayList<>();
    List<Requirement> requirements = new ArrayList<>();
    String system = null;
    boolean requirementTable = false;
    for (String line : text.lines().map(String::strip).toList()) {
      Matcher matcher = SYSTEM.matcher(line);
      if (matcher.matches()) {
        system = matcher.group(1);
      }
      else if (line.startsWith("## ")) {
        system = null;
      }
      else if (system != null && (matcher = SET.matcher(line)).matches()) {
        machines.add(new Machine(matcher.group(2), system, matcher.group(1)));
      }
      else if (line.startsWith("| Game | The update you give |")) {
        requirementTable = true;
      }
      else if (requirementTable && line.startsWith("|")) {
        String[] cells = line.split("\\|", -1);
        if (cells.length == 6 && !cells[1].startsWith("-")) {
          requirements.add(new Requirement(cells[1].strip(), cells[2].strip(), cells[3].strip(), cells[4].strip()));
        }
      }
      else {
        requirementTable = false;
      }
    }

    List<VpmuRomSet> sets = new ArrayList<>();
    for (Machine machine : machines) {
      Requirement requirement = find(requirements, machine.title());
      // a game without an entry: its manufacturer tells if a key or a download may be needed
      boolean unknown = requirement == null && machines.stream()
          .anyMatch(m -> m.system().equals(machine.system()) && find(requirements, m.title()) != null);
      sets.add(new VpmuRomSet(machine.name(), machine.system(), machine.title(), true,
          requirement != null ? getKeys(requirement.key()) : unknown ? 1 : 0,
          requirement != null ? !requirement.download().startsWith("nothing") : unknown,
          requirement != null && requirement.files().contains("game folder"),
          requirement != null ? getFiles(requirement.files(), machine.title()) : List.of(),
          requirement != null ? getSize(requirement.download()) : 0, null));
    }
    return sets;
  }

  /** the longest name wins: "Alien (Heighway Pinball)" is listed next to "Alien" */
  @Nullable
  private static Requirement find(@NonNull List<Requirement> requirements, @NonNull String title) {
    return requirements.stream().filter(r -> title.startsWith(getPrefix(r.game())))
        .max(Comparator.comparingInt(r -> r.game().length())).orElse(null);
  }

  @NonNull
  private static String getPrefix(@NonNull String game) {
    return game.replaceFirst(" Pinball\\)$", "");
  }

  private static int getKeys(@NonNull String key) {
    return key.toLowerCase(Locale.ROOT).startsWith("no") ? 0 : key.contains("then") ? 2 : 1;
  }

  @NonNull
  private static List<String> getFiles(@NonNull String files, @NonNull String title) {
    Matcher archive = ARCHIVE.matcher(files);
    if (archive.find()) {
      // the Studio extracts it
      return List.of(archive.group(1));
    }
    List<String> result = new ArrayList<>();
    for (String part : files.split("; ")) {
      Matcher version = VERSION_ONLY.matcher(part);
      if (version.matches() && !title.contains(version.group(1))) {
        continue;
      }
      Matcher code = CODE.matcher(part);
      while (code.find()) {
        result.add(code.group(1));
      }
    }
    return result;
  }

  private static int getSize(@NonNull String download) {
    Matcher matcher = SIZE.matcher(download);
    return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
  }
}
