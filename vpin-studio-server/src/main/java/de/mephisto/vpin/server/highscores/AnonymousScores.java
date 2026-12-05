package de.mephisto.vpin.server.highscores;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Anonymous ("???") highscores of a game are credited to the player who was active when the score appeared.
 * Stored per game ({@link Highscore#getAnonymousPlayers()}) as "score:playerId|score:playerId". The score value is
 * the key, because an entry moves to other positions when better scores are made, and the same mapping is used for
 * all versions of the game's highscore.
 */
public class AnonymousScores {
  /**
   * Upper bound of stored entries, older ones are dropped (a highscore list only holds a few anonymous entries).
   */
  static final int MAX_ENTRIES = 100;

  @NonNull
  public static Map<Long, Long> parse(@Nullable String value) {
    Map<Long, Long> result = new LinkedHashMap<>();
    if (StringUtils.isBlank(value)) {
      return result;
    }
    for (String entry : value.split("\\|")) {
      String[] parts = entry.split(":");
      if (parts.length == 2) {
        try {
          result.put(Long.parseLong(parts[0].trim()), Long.parseLong(parts[1].trim()));
        }
        catch (NumberFormatException e) {
          // ignore broken entries
        }
      }
    }
    return result;
  }

  @Nullable
  public static String write(@NonNull Map<Long, Long> values) {
    if (values.isEmpty()) {
      return null;
    }
    StringBuilder b = new StringBuilder();
    int skip = Math.max(0, values.size() - MAX_ENTRIES);
    for (Map.Entry<Long, Long> e : values.entrySet()) {
      if (skip > 0) {
        skip--;
        continue;
      }
      if (!b.isEmpty()) {
        b.append('|');
      }
      b.append(e.getKey()).append(':').append(e.getValue());
    }
    return b.toString();
  }
}
