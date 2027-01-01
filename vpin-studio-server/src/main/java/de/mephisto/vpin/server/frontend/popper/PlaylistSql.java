package de.mephisto.vpin.server.frontend.popper;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Changes the queries of PinUP Popper playlists, e.g. "Select * from Games where EMUID=1 AND visible=1".
 */
final class PlaylistSql {
  //an optional table name or alias in front of the column, both optionally quoted
  private static final String COLUMN = "((?:[\\w\"`\\[\\]]+\\.)?[\"`\\[]?\\bEMUID\\b[\"`\\]]?)";
  private static final Pattern EQUALS = Pattern.compile(COLUMN + "\\s*==?\\s*(\\d+)\\b", Pattern.CASE_INSENSITIVE);
  private static final Pattern IN = Pattern.compile(COLUMN + "\\s+(NOT\\s+)?IN\\s*\\(([\\d\\s,]+)\\)", Pattern.CASE_INSENSITIVE);

  private PlaylistSql() {
  }

  /**
   * @return the query that also selects the games of the additional emulator wherever it selects the ones of the given
   * emulator, the unchanged query if it does not do that or names the additional emulator already
   */
  @Nullable
  static String addEmulator(@Nullable String sql, int emulatorId, int additionalEmulatorId) {
    if (StringUtils.isEmpty(sql) || isSelected(sql, additionalEmulatorId)) {
      return sql;
    }
    String result = EQUALS.matcher(sql).replaceAll(match -> Matcher.quoteReplacement(Integer.parseInt(match.group(2)) == emulatorId
        ? "(" + match.group(1) + "=" + emulatorId + " OR " + match.group(1) + "=" + additionalEmulatorId + ")" : match.group()));
    return IN.matcher(result).replaceAll(match -> Matcher.quoteReplacement(match.group(2) == null && contains(match.group(3), emulatorId)
        ? match.group(1) + " IN (" + match.group(3).strip() + "," + additionalEmulatorId + ")" : match.group()));
  }

  private static boolean isSelected(String sql, int emulatorId) {
    return EQUALS.matcher(sql).results().map(match -> match.group(2)).anyMatch(id -> contains(id, emulatorId))
        || IN.matcher(sql).results().filter(match -> match.group(2) == null).map(match -> match.group(3)).anyMatch(ids -> contains(ids, emulatorId));
  }

  private static boolean contains(String ids, int emulatorId) {
    return Arrays.stream(ids.split(",")).map(String::strip).anyMatch(String.valueOf(emulatorId)::equals);
  }
}
