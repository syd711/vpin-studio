package de.mephisto.vpin.connectors.vps.matcher;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * What the script of a table tells about its VPS entry, see {@link ScriptHintsParser}. These are only hints: headers
 * are free text and often still describe the table a mod is based on.
 *
 * @param type     the VPS table type, only {@link #TYPE_SS} is detected, otherwise null
 * @param versions the version numbers found, without prefix, e.g. "1.0.2"
 * @param features the {@link de.mephisto.vpin.connectors.vps.model.VpsFeatures} the script has code for
 * @param authors  the credited authors, normalized with {@link #normalizeAuthor(String)}
 */
public record ScriptHints(@Nullable String type, @NonNull List<String> versions, @NonNull List<String> features, @NonNull List<String> authors) {
  public static final String TYPE_SS = "SS";

  /**
   * To be increased when {@link ScriptHintsParser} finds more or other hints: stored hints of an older format are
   * ignored by {@link #parse(String)}, so that the script is read again.
   */
  private static final String FORMAT = "1";

  /**
   * The compact form stored in the database, see {@link #parse(String)}.
   */
  @NonNull
  public String serialize() {
    return String.join("|", FORMAT, StringUtils.defaultString(type), join(versions), join(features), join(authors));
  }

  /**
   * @return the stored hints, or null if there are none or if they have been written by an older parser
   */
  @Nullable
  public static ScriptHints parse(@Nullable String value) {
    String[] parts = StringUtils.splitPreserveAllTokens(value, '|');
    if (parts == null || parts.length != 5 || !FORMAT.equals(parts[0])) {
      return null;
    }
    return new ScriptHints(StringUtils.trimToNull(parts[1]), split(parts[2]), split(parts[3]), split(parts[4]));
  }

  /**
   * "JP Salas" and "JPSalas" are the same author.
   */
  @NonNull
  static String normalizeAuthor(@NonNull String author) {
    return author.toLowerCase().replaceAll("[^\\p{L}\\p{N}]", "");
  }

  private static String join(Collection<String> values) {
    return values.stream().map(v -> v.replaceAll("[|,]", " ")).collect(Collectors.joining(","));
  }

  private static List<String> split(String value) {
    return Arrays.asList(StringUtils.split(value, ','));
  }
}
