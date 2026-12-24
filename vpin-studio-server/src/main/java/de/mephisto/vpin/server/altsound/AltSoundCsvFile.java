package de.mephisto.vpin.server.altsound;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads the lines of an altsound.csv or g-sound.csv like libaltsound does: one row per line, the first line that is not
 * blank or a comment is the header. Comment lines ('#' as first character after blanks and quotes) turn off a sample or
 * hold a remark, they are kept with their position so that they can be written again.
 */
class AltSoundCsvFile {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final String BOM = "\uFEFF";
  private static final CSVFormat FORMAT = CSVFormat.RFC4180.builder().setQuote('"').setTrim(true).get();

  private final List<String> headerComments = new ArrayList<>();
  private final List<String> headers = new ArrayList<>();
  private final List<Row> rows = new ArrayList<>();
  private final List<String> trailingComments = new ArrayList<>();

  /**
   * @param values   the values of the line
   * @param comments the comment lines above it
   */
  record Row(@NonNull List<String> values, @NonNull List<String> comments) {
    /**
     * @return the value of the column, empty if the line is too short
     */
    @NonNull
    String get(int column) {
      return column < values.size() ? StringUtils.defaultString(values.get(column)) : "";
    }
  }

  private AltSoundCsvFile() {
  }

  @NonNull
  static AltSoundCsvFile read(@NonNull File file) throws IOException {
    AltSoundCsvFile result = new AltSoundCsvFile();
    // invalid characters are replaced, not a reason to fail
    String content = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    List<String> comments = new ArrayList<>();
    boolean header = true;
    for (String line : StringUtils.removeStart(content, BOM).split("\\r?\\n")) {
      if (line.isBlank()) {
        continue;
      }
      if (isComment(line) && !(header && isHeader(line))) {
        comments.add(line);
        continue;
      }
      if (header) {
        header = false;
        result.headerComments.addAll(comments);
        for (String value : parseLine(line)) {
          result.headers.add(value.replace("\"", "").trim());
        }
        // some tools write the header as a comment: "#ID,…"
        result.headers.set(0, StringUtils.stripStart(result.headers.getFirst(), "# \t"));
      }
      else {
        result.rows.add(new Row(parseLine(line), List.copyOf(comments)));
      }
      comments.clear();
    }
    result.trailingComments.addAll(comments);
    return result;
  }

  @NonNull
  List<String> getHeaderComments() {
    return headerComments;
  }

  @NonNull
  List<String> getHeaders() {
    return headers;
  }

  @NonNull
  List<Row> getRows() {
    return rows;
  }

  @NonNull
  List<String> getTrailingComments() {
    return trailingComments;
  }

  private static boolean isComment(@NonNull String line) {
    return StringUtils.stripStart(line, " \t\"").startsWith("#");
  }

  private static boolean isHeader(@NonNull String line) {
    return StringUtils.startsWithIgnoreCase(StringUtils.stripStart(line, " \t\"#"), "ID");
  }

  @NonNull
  private static List<String> parseLine(@NonNull String line) {
    try (CSVParser parser = CSVParser.parse(line, FORMAT)) {
      List<CSVRecord> records = parser.getRecords();
      if (records.size() == 1) {
        return records.getFirst().toList();
      }
    }
    catch (IOException | UncheckedIOException | IllegalStateException e) {
      LOG.warn("Invalid quotes in ALT sound line \"{}\": {}", line, e.getMessage());
    }
    // libaltsound ignores all quotes
    return Arrays.stream(line.replace("\"", "").split(",", -1)).map(String::trim).toList();
  }

  /**
   * Parses an integer value, decimals (allowed for the gain and duck values) are rounded.
   *
   * @return 0 for empty or invalid values
   */
  static int parseInt(@Nullable String value) {
    if (StringUtils.isBlank(value)) {
      return 0;
    }
    try {
      double number = Double.parseDouble(value.trim());
      return Double.isFinite(number) ? (int) Math.round(number) : 0;
    }
    catch (NumberFormatException e) {
      LOG.warn("Invalid number \"{}\" in ALT sound file", value);
      return 0;
    }
  }
}
