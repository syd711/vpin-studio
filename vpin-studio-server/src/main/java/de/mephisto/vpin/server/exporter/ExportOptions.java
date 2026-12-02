package de.mephisto.vpin.server.exporter;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The query parameters of an export request, parsed once per request (the exporter services are singletons and must
 * not keep request state).
 * <p>
 * The defaults produce RFC 4180 CSV: delimiter ";", quote '"' (doubled inside values), no escape character.
 */
public record ExportOptions(@NonNull String delimiter,
                            @Nullable Character quote,
                            @Nullable Character escape,
                            @NonNull List<Integer> emulatorIds,
                            @NonNull List<Integer> gameIds,
                            @NonNull Map<String, String> query) {

  public static final String PARAM_DELIMITER = "delimiter";
  public static final String PARAM_QUOTE = "quote";
  public static final String PARAM_ESCAPE = "escape";
  public static final String PARAM_EMULATOR_ID = "emulatorId";
  public static final String PARAM_GAME_ID = "gameId";

  public static final String DEFAULT_DELIMITER = ";";

  /**
   * @throws IllegalArgumentException for an unusable delimiter, quote or escape character
   */
  @NonNull
  public static ExportOptions parse(@Nullable Map<String, String> query) {
    Map<String, String> q = query != null ? query : Collections.emptyMap();

    String delimiter = q.getOrDefault(PARAM_DELIMITER, DEFAULT_DELIMITER);
    if (delimiter == null || delimiter.isEmpty()) {
      delimiter = DEFAULT_DELIMITER;
    }
    if (delimiter.indexOf('\n') >= 0 || delimiter.indexOf('\r') >= 0) {
      throw new IllegalArgumentException("The delimiter must not contain line breaks.");
    }

    Character quote = '"';
    if (q.containsKey(PARAM_QUOTE)) {
      quote = parseChar(q.get(PARAM_QUOTE), PARAM_QUOTE);
    }
    Character escape = null;
    if (q.containsKey(PARAM_ESCAPE)) {
      escape = parseChar(q.get(PARAM_ESCAPE), PARAM_ESCAPE);
    }

    if (quote != null && delimiter.indexOf(quote) >= 0) {
      throw new IllegalArgumentException("The delimiter must not contain the quote character.");
    }
    if (escape != null && delimiter.indexOf(escape) >= 0) {
      throw new IllegalArgumentException("The delimiter must not contain the escape character.");
    }
    if (quote != null && quote.equals(escape)) {
      throw new IllegalArgumentException("The quote and the escape character must be different.");
    }

    return new ExportOptions(delimiter, quote, escape, parseIds(q.get(PARAM_EMULATOR_ID)), parseIds(q.get(PARAM_GAME_ID)), q);
  }

  public boolean isFlagSet(@NonNull String param) {
    String value = query.get(param);
    return value != null && (value.isEmpty() || Boolean.parseBoolean(value) || "1".equals(value));
  }

  @Nullable
  public String get(@NonNull String param) {
    return query.get(param);
  }

  /**
   * An empty value disables the character (no quoting/escaping).
   */
  @Nullable
  private static Character parseChar(@Nullable String value, String param) {
    if (value == null || value.isEmpty()) {
      return null;
    }
    if (value.length() != 1) {
      throw new IllegalArgumentException("The parameter \"" + param + "\" must be a single character.");
    }
    char c = value.charAt(0);
    if (c == '\n' || c == '\r') {
      throw new IllegalArgumentException("The parameter \"" + param + "\" must not be a line break.");
    }
    return c;
  }

  @NonNull
  private static List<Integer> parseIds(@Nullable String value) {
    List<Integer> ids = new ArrayList<>();
    if (value != null) {
      for (String s : value.split(",")) {
        try {
          ids.add(Integer.parseInt(s.trim()));
        }
        catch (NumberFormatException e) {
          //ignore
        }
      }
    }
    return ids;
  }
}
