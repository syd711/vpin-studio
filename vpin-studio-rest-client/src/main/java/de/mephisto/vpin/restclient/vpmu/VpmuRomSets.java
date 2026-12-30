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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The ROM sets VPMU creates, see romsets.txt. Decides for which tables the ROM creation is offered.
 */
public class VpmuRomSets {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuRomSets.class);

  private static final String RESOURCE = "romsets.txt";
  private static final Pattern VERSIONED_ROM = Pattern.compile("([a-z0-9]+)_\\d{2,6}[a-z]{0,2}");
  /** older games in PinMAME use the same prefix, e.g. tmnt_104 of Data East */
  private static final List<String> AMBIGUOUS_FAMILIES = List.of("tmnt", "rush");

  private static final class Holder {
    private static final Map<String, VpmuRomSet> SETS = load();
  }

  private VpmuRomSets() {
  }

  @NonNull
  public static List<VpmuRomSet> getAll() {
    return List.copyOf(Holder.SETS.values());
  }

  /**
   * @return the set with exactly this name, null if there is none
   */
  @Nullable
  public static VpmuRomSet get(@Nullable String rom) {
    return rom != null ? Holder.SETS.get(rom.trim().toLowerCase(Locale.ROOT)) : null;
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
    return Holder.SETS.values().stream().filter(s -> s.name().startsWith(prefix)).findFirst().orElse(null);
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
        sets.put(values[0], new VpmuRomSet(values[0], values[1], values[2], !flags.contains("P"), flags.contains("K"), flags.contains("D")));
      }
    }
    catch (IOException | RuntimeException e) {
      LOG.error("Failed to read the VPMU ROM sets: {}", e.getMessage(), e);
    }
    return sets;
  }
}
