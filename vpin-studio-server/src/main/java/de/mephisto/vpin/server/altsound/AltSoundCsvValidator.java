package de.mephisto.vpin.server.altsound;

import de.mephisto.vpin.restclient.altsound.AltSound2SampleType;
import de.mephisto.vpin.restclient.altsound.AltSoundFormats;
import de.mephisto.vpin.restclient.validation.AltSoundRowIssue;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Finds the lines of an altsound.csv or g-sound.csv that libaltsound (VPX 10.9) and VPinMAME can not read. Both stop at the
 * first one: a G-Sound package loses all samples after it, an AltSound package is not played at all. An unknown sample type
 * of a G-Sound package crashes VPX: the error message is formatted without its argument (gsound_csv_parser.cpp).
 * <p>
 * The numbers are checked like std::stoul, std::stoi and std::stof read them, which ignore everything after the number:
 * the ID "drain" is valid (0xd), "quick" is not.
 */
class AltSoundCsvValidator {
  private static final Pattern HEX = Pattern.compile("\\s*[+-]?(0[xX])?[0-9a-fA-F]");
  private static final Pattern INTEGER = Pattern.compile("\\s*[+-]?[0-9]");
  private static final Pattern DECIMAL = Pattern.compile("\\s*[+-]?\\.?[0-9]");

  /**
   * @param line    the number of the first invalid line, starting with 1
   * @param content the content of this line
   * @param count   the number of invalid lines
   */
  record Result(@NonNull AltSoundRowIssue issue, @NonNull String fileName, int line, @NonNull String content, int count) {
  }

  private AltSoundCsvValidator() {
  }

  /**
   * The CSV file that is read for the package. Without an altsound.ini, it is created for the first file that exists.
   *
   * @return null for the legacy format, which has no CSV file
   */
  @Nullable
  static File getCsvFile(@NonNull File altSoundFolder) throws IOException {
    File gSoundCsv = new File(altSoundFolder, "g-sound.csv");
    File altSoundCsv = new File(altSoundFolder, "altsound.csv");
    String format = readFormat(new File(altSoundFolder, "altsound.ini"));
    File csv;
    if (format == null) {
      csv = gSoundCsv.isFile() ? gSoundCsv : altSoundCsv;
    }
    else if (format.equalsIgnoreCase(AltSoundFormats.gsound)) {
      csv = gSoundCsv;
    }
    else {
      csv = format.equalsIgnoreCase(AltSoundFormats.altsound) ? altSoundCsv : null;
    }
    return csv != null && csv.isFile() ? csv : null;
  }

  /**
   * @return the first invalid line, null if the file is valid
   */
  @Nullable
  static Result validate(@NonNull File csv) throws IOException {
    Check check = check(csv);
    if (check.invalidLines().isEmpty()) {
      return null;
    }
    int first = check.invalidLines().firstKey();
    return new Result(check.invalidLines().get(first), csv.getName(), first + 1, check.lines()[first].trim(), check.invalidLines().size());
  }

  /**
   * The content of the file without the invalid lines, all other bytes are kept.
   *
   * @return null if no valid line would be left
   */
  static byte @Nullable [] removeInvalidLines(@NonNull File csv) throws IOException {
    Check check = check(csv);
    if (check.validCount() == 0) {
      return null;
    }
    // one char per byte, the file may have another encoding
    String[] lines = new String(Files.readAllBytes(csv.toPath()), StandardCharsets.ISO_8859_1).split("(?<=\n)");
    StringBuilder builder = new StringBuilder();
    for (int i = 0; i < lines.length; i++) {
      if (!check.invalidLines().containsKey(i)) {
        builder.append(lines[i]);
      }
    }
    return builder.toString().getBytes(StandardCharsets.ISO_8859_1);
  }

  /**
   * @param invalidLines the indexes of the invalid lines
   */
  private record Check(@NonNull String[] lines, @NonNull SortedMap<Integer, AltSoundRowIssue> invalidLines, int validCount) {
  }

  @NonNull
  private static Check check(@NonNull File csv) throws IOException {
    boolean gSound = csv.getName().equalsIgnoreCase("g-sound.csv");
    SortedMap<Integer, AltSoundRowIssue> invalidLines = new TreeMap<>();
    int validCount = 0;
    boolean header = true;
    String[] lines = readLines(csv);
    for (int i = 0; i < lines.length; i++) {
      String line = lines[i];
      if (line.isBlank() || (AltSoundCsvFile.isComment(line) && !(header && AltSoundCsvFile.isHeader(line)))) {
        continue;
      }
      if (header) {
        header = false;
        continue;
      }
      String[] fields = split(line);
      AltSoundRowIssue issue = gSound ? checkGSound(fields) : checkAltSound(fields);
      if (issue != null) {
        invalidLines.put(i, issue);
      }
      else {
        validCount++;
      }
    }
    return new Check(lines, invalidLines, validCount);
  }

  /**
   * ID,TYPE,GAIN,DUCKING_PROFILE,FNAME
   */
  @Nullable
  private static AltSoundRowIssue checkGSound(@NonNull String[] fields) {
    if (!matches(HEX, fields, 0) || fields.length < 2) {
      return AltSoundRowIssue.ROWS_IGNORED;
    }
    String type = StringUtils.strip(fields[1], " ");
    if (Arrays.stream(AltSound2SampleType.values()).noneMatch(t -> t.name().equalsIgnoreCase(type))) {
      return AltSoundRowIssue.UNKNOWN_TYPE;
    }
    boolean valid = matches(DECIMAL, fields, 2)
        && fields.length > 4
        && (fields[3].isEmpty() || matches(INTEGER, fields, 3))
        && !fields[4].isBlank();
    return valid ? null : AltSoundRowIssue.ROWS_IGNORED;
  }

  /**
   * ID,CHANNEL,DUCK,GAIN,LOOP,STOP,NAME,FNAME,… The file name is optional.
   */
  @Nullable
  private static AltSoundRowIssue checkAltSound(@NonNull String[] fields) {
    boolean valid = fields.length > 6
        && matches(HEX, fields, 0)
        && (fields[1].isEmpty() || matches(INTEGER, fields, 1))
        && matches(DECIMAL, fields, 2)
        && matches(DECIMAL, fields, 3)
        && matches(INTEGER, fields, 4)
        && matches(INTEGER, fields, 5);
    return valid ? null : AltSoundRowIssue.PACK_IGNORED;
  }

  private static boolean matches(@NonNull Pattern pattern, @NonNull String[] fields, int index) {
    return index < fields.length && pattern.matcher(fields[index]).lookingAt();
  }

  /**
   * Same as std::getline: quotes are removed before, and there is no field after a comma at the end of the line.
   */
  @NonNull
  private static String[] split(@NonNull String line) {
    return StringUtils.removeEnd(line.replace("\"", ""), ",").split(",", -1);
  }

  @NonNull
  private static String[] readLines(@NonNull File file) throws IOException {
    // invalid characters are replaced, not a reason to fail
    return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).split("\\r?\\n");
  }

  @Nullable
  private static String readFormat(@NonNull File ini) throws IOException {
    if (!ini.isFile()) {
      return null;
    }
    boolean formatSection = false;
    for (String line : readLines(ini)) {
      String value = line.trim();
      if (value.startsWith("[")) {
        formatSection = value.equalsIgnoreCase("[format]");
      }
      else if (formatSection && StringUtils.startsWithIgnoreCase(value, "format") && value.contains("=")) {
        return StringUtils.substringAfter(value, "=").trim();
      }
    }
    return null;
  }
}
