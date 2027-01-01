package de.mephisto.vpin.restclient.vpmu;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The ROM sets VPMU creates: the bundled romsets.txt, completed by the ones of the installed VPMU version. Decides for which
 * tables the ROM creation is offered.
 */
public class VpmuRomSets {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuRomSets.class);

  private static final String RESOURCE = "romsets.txt";
  private static final Map<String, String> SUPPORT_PAGES = Map.of(
      "Stern SPIKE 1", "https://www.sternpinball.com/support/game-code/",
      "Stern SPIKE 2", "https://www.sternpinball.com/support/sd-cards/",
      "Chicago Gaming", "https://www.chicago-gaming.com/",
      "Pedretti Gaming", "https://pedrettigaming.freshdesk.com/support/solutions",
      "Spooky Pinball", "https://www.spookypinball.com/game-support/",
      "American Pinball", "https://americanpinball.com/support/updates/",
      "Dutch Pinball", "https://dutchpinball.com/support",
      "Pinball Brothers", "https://www.pinballbrothers.com/support/");
  private static final Pattern VERSIONED_ROM = Pattern.compile("([a-z0-9]+)_\\d{2,6}[a-z]{0,2}");
  /** older games in PinMAME use the same prefix, e.g. tmnt_104 of Data East */
  private static final List<String> AMBIGUOUS_FAMILIES = List.of("tmnt", "rush");

  /** the bundled sets, followed by the ones only the installed VPMU version knows */
  private static volatile Map<String, VpmuRomSet> sets = load();

  private VpmuRomSets() {
  }

  @NonNull
  public static List<VpmuRomSet> getAll() {
    return List.copyOf(sets.values());
  }

  /**
   * Adds the sets of the installed VPMU version, so that new machines do not need a new version of the Studio. The bundled
   * ones win: they have been checked. Sets of a former call are replaced.
   */
  public static void setInstalledSets(@NonNull Collection<VpmuRomSet> installed) {
    Map<String, VpmuRomSet> result = load();
    installed.forEach(set -> result.putIfAbsent(set.name(), set));
    sets = result;
  }

  /**
   * @param readme the README of a VPMU release
   */
  @NonNull
  public static List<VpmuRomSet> parseReadme(@NonNull String readme) {
    return VpmuReadme.parse(readme);
  }

  /**
   * @return the names of the files the ROM can be played from, without suffix: its own one first
   */
  @NonNull
  public static List<String> getRomFileNames(@NonNull String rom) {
    VpmuRomSet set = get(rom);
    return set != null && set.playsFrom() != null ? List.of(rom, set.playsFrom()) : List.of(rom);
  }

  /**
   * @return the page of the manufacturer with the software of the machine, null if it is not known
   */
  @Nullable
  public static String getSupportPage(@NonNull VpmuRomSet set) {
    return SUPPORT_PAGES.get(set.system());
  }

  /**
   * @return the set with exactly this name, null if there is none
   */
  @Nullable
  public static VpmuRomSet get(@Nullable String rom) {
    return rom != null ? sets.get(rom.trim().toLowerCase(Locale.ROOT)) : null;
  }

  /**
   * @return the set of the ROM, or one of another version of the same game: newer VPMU versions may know the ROM. Null if
   * VPMU has no sets of the game.
   */
  @Nullable
  public static VpmuRomSet find(@Nullable String rom) {
    VpmuRomSet set = get(rom);
    if (set != null || rom == null) {
      return set;
    }
    Matcher matcher = VERSIONED_ROM.matcher(rom.trim().toLowerCase(Locale.ROOT));
    if (!matcher.matches() || AMBIGUOUS_FAMILIES.contains(matcher.group(1))) {
      return null;
    }
    String prefix = matcher.group(1) + "_";
    return sets.values().stream().filter(s -> s.name().startsWith(prefix)).findFirst().orElse(null);
  }

  /**
   * @return true if VPMU has ROM sets of the game
   */
  public static boolean isSupported(@Nullable String rom) {
    return find(rom) != null;
  }

  @NonNull
  private static Map<String, VpmuRomSet> load() {
    Map<String, VpmuRomSet> sets = new LinkedHashMap<>();
    try (InputStream in = VpmuRomSets.class.getResourceAsStream(RESOURCE)) {
      if (in == null) {
        throw new IOException(RESOURCE + " not found");
      }
      BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
      String line;
      while ((line = reader.readLine()) != null) {
        if (line.isBlank() || line.startsWith("#")) {
          continue;
        }
        String[] values = line.split("\\|", -1);
        String flags = values[3];
        sets.put(values[0], new VpmuRomSet(values[0], values[1], values[2], !flags.contains("P"), (int) flags.chars().filter(c -> c == 'K').count(),
            flags.contains("D"), flags.contains("G"), values[4].isEmpty() ? List.of() : List.of(values[4].split(",")),
            values[5].isEmpty() ? 0 : Integer.parseInt(values[5]), values[6].isEmpty() ? null : values[6]));
      }
    }
    catch (IOException | RuntimeException e) {
      LOG.error("Failed to read the VPMU ROM sets: {}", e.getMessage(), e);
    }
    return sets;
  }
}
