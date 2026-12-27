package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieRomDisplays;
import de.mephisto.vpin.server.games.Game;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The DMD, video and segment displays of the PinMAME games. The data has been generated from the PinMAME sources, see
 * {@code vpin-tools/nixie-displays/generate_displays.py} for the format.
 */
final class PinmameDisplays {
  private final static Logger LOG = LoggerFactory.getLogger(PinmameDisplays.class);
  private static final String RESOURCE = "/vpx/pinmame-displays.txt";

  /**
   * @param elements the number of digits
   * @param top      the position in the VPinMAME window
   * @param left     the position in the VPinMAME window, 2 per digit
   */
  record Segments(int elements, int top, int left, boolean small) {
  }

  private record Screen(@NonNull String type, int width, int height) {
  }

  /** the lines by ROM name, parsed on demand */
  private static final class Holder {
    private static final Map<String, String> BY_ROM = load();
  }

  private PinmameDisplays() {
  }

  @NonNull
  private static Map<String, String> load() {
    Map<String, String> result = new HashMap<>();
    try (InputStream in = PinmameDisplays.class.getResourceAsStream(RESOURCE)) {
      if (in == null) {
        throw new IOException("not found");
      }
      BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
      String line;
      while ((line = reader.readLine()) != null) {
        int end = line.indexOf('|');
        if (end > 0) {
          String displays = line.substring(0, end);
          for (String rom : line.substring(end + 1).split(" ")) {
            result.put(rom, displays);
          }
        }
      }
    }
    catch (IOException e) {
      LOG.error("Failed to read {}: {}", RESOURCE, e.getMessage(), e);
    }
    return result;
  }

  /** @return null if the table has no ROM or PinMAME does not know it */
  @Nullable
  static NixieRomDisplays getDisplays(@NonNull Game game) {
    String line = find(game);
    if (line == null) {
      return null;
    }
    NixieRomDisplays result = new NixieRomDisplays();
    result.setSegments(new ArrayList<>(getSegments(game).stream().map(Segments::elements).toList()));
    for (String display : line.split(";")) {
      Screen screen = toScreen(display);
      // the other ones are small LED displays on the playfield
      if (screen != null && screen.width * screen.height > result.getWidth() * result.getHeight()) {
        result.setWidth(screen.width);
        result.setHeight(screen.height);
        result.setDmd(!"video".equals(screen.type));
        result.setScreen(!"dmd".equals(screen.type));
      }
    }
    return result;
  }

  /** @return the segment displays in the order of their ids */
  @NonNull
  static List<Segments> getSegments(@NonNull Game game) {
    List<Segments> result = new ArrayList<>();
    String line = find(game);
    for (String display : line != null ? line.split(";") : new String[0]) {
      if (Character.isDigit(display.charAt(0))) {
        String[] values = display.split(",");
        result.add(new Segments(Integer.parseInt(values[0]), Integer.parseInt(values[1]), Integer.parseInt(values[2]), "1".equals(values[3])));
      }
    }
    return result;
  }

  @Nullable
  private static Screen toScreen(@NonNull String display) {
    String[] values = display.split(",");
    return Character.isDigit(display.charAt(0)) ? null : new Screen(values[0], Integer.parseInt(values[1]), Integer.parseInt(values[2]));
  }

  @Nullable
  private static String find(@NonNull Game game) {
    String line = find(game.getRom());
    return line != null ? line : find(game.getRomAlias());
  }

  @Nullable
  private static String find(@Nullable String rom) {
    return rom != null ? Holder.BY_ROM.get(rom.strip().toLowerCase(Locale.ROOT)) : null;
  }
}
