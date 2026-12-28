package de.mephisto.vpin.server.vpinmame;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The ROM sets PinMAME knows with their parents and the checksums of their files. The list is created from the sources
 * of PinMAME by {@code vpin-tools/romsets/build_romsets.py}. All names are lowercase, blanks in file names are "?".
 */
public class RomSets {
  private final static Logger LOG = LoggerFactory.getLogger(RomSets.class);

  static final String RESOURCE = "/pinmame/romsets.txt";
  private static final int MAX_DEPTH = 8;

  public record RomFile(@NonNull String name, long crc) {
  }

  /**
   * @param parent the set whose zip PinMAME also searches, may be a base set of the system that is no game, e.g. "gts80s"
   * @param files  all files the ROM needs, also the ones that are usually only in the zip of the parent
   */
  public record RomSet(@NonNull String name, @Nullable String parent, @NonNull List<RomFile> files) {
  }

  private static final class Holder {
    private static final Map<String, RomSet> SETS = load();
  }

  private RomSets() {
  }

  @Nullable
  public static RomSet get(@Nullable String rom) {
    return rom != null ? Holder.SETS.get(rom.trim().toLowerCase(Locale.ROOT)) : null;
  }

  /**
   * @return the set, its parent, the parent of the parent, ... Empty if the ROM is unknown.
   */
  @NonNull
  public static List<RomSet> getChain(@Nullable String rom) {
    List<RomSet> result = new ArrayList<>();
    RomSet set = get(rom);
    while (set != null && !result.contains(set) && result.size() < MAX_DEPTH) {
      result.add(set);
      set = get(set.parent());
    }
    return result;
  }

  /**
   * @return the names of the sets with their parent
   */
  @NonNull
  public static Map<String, String> getParents() {
    Map<String, String> result = new HashMap<>();
    for (RomSet set : Holder.SETS.values()) {
      if (set.parent() != null) {
        result.put(set.name(), set.parent());
      }
    }
    return result;
  }

  @NonNull
  private static Map<String, RomSet> load() {
    Map<String, RomSet> result = new HashMap<>();
    try (InputStream in = RomSets.class.getResourceAsStream(RESOURCE)) {
      if (in == null) {
        LOG.error("The list of the PinMAME ROM sets is missing.");
        return Map.of();
      }
      BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
      String line;
      while ((line = reader.readLine()) != null) {
        if (line.startsWith("#") || line.isBlank()) {
          continue;
        }
        String[] tokens = StringUtils.split(line, ' ');
        List<RomFile> files = new ArrayList<>(tokens.length - 2);
        for (int i = 2; i < tokens.length; i++) {
          int separator = tokens[i].lastIndexOf('=');
          files.add(new RomFile(tokens[i].substring(0, separator), Long.parseLong(tokens[i].substring(separator + 1), 16)));
        }
        result.put(tokens[0], new RomSet(tokens[0], "-".equals(tokens[1]) ? null : tokens[1], Collections.unmodifiableList(files)));
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read the list of the PinMAME ROM sets: {}", e.getMessage(), e);
    }
    return Collections.unmodifiableMap(result);
  }
}
