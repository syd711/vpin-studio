package de.mephisto.vpin.connectors.vps.matcher;

import de.mephisto.vpin.connectors.vps.model.VpsFeatures;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts the {@link ScriptHints} of a VPX table script.
 */
public class ScriptHintsParser {
  private static final int MAX_HEADER_LINES = 400;
  private static final int MAX_VALUES = 100;

  /**
   * Scripts using these have the feature for sure (VR), or at least can't have it without (all others).
   */
  private static final Map<String, Pattern> FEATURES = new LinkedHashMap<>();

  static {
    FEATURES.put(VpsFeatures.VR, pattern("VR_?Room|VRMode|RenderingMode"));
    FEATURES.put(VpsFeatures.NFOZZY, pattern("FlipperPolarity|nfozzy"));
    FEATURES.put(VpsFeatures.FLEEP, pattern("fleep"));
    FEATURES.put(VpsFeatures.LUT, pattern("LUT"));
    FEATURES.put(VpsFeatures.SSF, pattern("AudioFade|PlaySoundAt"));
    FEATURES.put(VpsFeatures.SCORBIT, pattern("scorbit"));
    FEATURES.put(VpsFeatures.INCL_PUP, pattern("PinUpPlayer\\.PinDisplay"));
  }

  private static final Pattern SUB = pattern("^[ \\t]*(?:(?:Private|Public)[ \\t]+)?Sub[ \\t]+\\w");
  private static final Pattern ROM = pattern("^[ \\t]*(?:LoadVPM|LoadVPMALT|VPMInit)\\b|^[^'\\r\\n]*CreateObject\\([ \\t]*\"VPinMAME");
  private static final Pattern VERSION_CONST = pattern("^[ \\t]*(?:(?:Private|Public)[ \\t]+)?Const[ \\t]+\\w*version\\w*[ \\t]*=[ \\t]*\"[^\"\\d\\r\\n]*(\\d+(?:\\.\\d+)+[a-e]?)");
  private static final Pattern VERSION_COMMENT = pattern("\\b(?:version|ver|v|rev)[ \\t.:]*(\\d+(?:\\.\\d+)+[a-e]?)");
  /**
   * The VPX, VP9, ... version, not the one of the table.
   */
  private static final Pattern VP_VERSION = pattern("\\bVP(?:X|\\d+)?[ \\t]*(?:version[ \\t]*)?\\d+(?:\\.\\d+)*");
  /**
   * Change log of a team: "012 - Sixtoe - Fixed ..." or "v1.2 Sixtoe - Fixed ..."
   */
  private static final Pattern CHANGE_LOG = pattern("^['\\s]*v?\\d[\\w.]*[ \\t]*[-:]?[ \\t]*([\\w ]{3,20}?)[ \\t]*[-:][ \\t]");
  private static final Pattern TEAM = pattern("\\b(VPW|VPin ?Workshop)\\b");
  private static final Pattern AUTHOR_SEPARATOR = pattern("[,;&/+()\\[\\]:*]|\\.(?:\\s|$)|\\s-\\s|->|\\s{3,}|\\t|\\b(?:by|and|with|for|from|in|on|to|based|version|using|mod|v?\\d[\\d.]*)\\b");

  private static Pattern pattern(String regex) {
    return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);
  }

  /**
   * @return the hints, or null if the given text is not a table script, e.g. because the file could not be read
   */
  @Nullable
  public static ScriptHints parse(@Nullable String script) {
    if (script == null || !SUB.matcher(script).find()) {
      return null;
    }

    List<String> features = new ArrayList<>();
    FEATURES.forEach((feature, pattern) -> {
      if (pattern.matcher(script).find()) {
        features.add(feature);
      }
    });

    // EM tables have no ROM, but neither do originals and some SS tables
    boolean rom = ROM.matcher(script).find();
    if (!rom) {
      features.add(VpsFeatures.NO_ROM);
    }

    Set<String> versions = new LinkedHashSet<>();
    Matcher constant = VERSION_CONST.matcher(script);
    while (constant.find()) {
      versions.add(constant.group(1).toLowerCase());
    }

    Set<String> authors = new LinkedHashSet<>();
    script.lines().limit(MAX_HEADER_LINES).map(String::trim).filter(line -> line.startsWith("'")).forEach(line -> {
      Matcher version = VERSION_COMMENT.matcher(VP_VERSION.matcher(line).replaceAll(" "));
      while (version.find()) {
        versions.add(version.group(1).toLowerCase());
      }
      parseAuthors(line, authors);
    });

    return new ScriptHints(rom ? ScriptHints.TYPE_SS : null,
        versions.stream().limit(MAX_VALUES).toList(), features, authors.stream().limit(MAX_VALUES).toList());
  }

  private static void parseAuthors(@NonNull String line, @NonNull Set<String> authors) {
    if (TEAM.matcher(line).find()) {
      authors.add("vpw");
    }
    Matcher changeLog = CHANGE_LOG.matcher(line);
    if (changeLog.find()) {
      addAuthor(changeLog.group(1), authors);
    }
    // credits have no common format, so all short texts are kept, they are only compared with the authors known by VPS
    for (String author : AUTHOR_SEPARATOR.split(line.substring(1))) {
      addAuthor(author, authors);
    }
  }

  private static void addAuthor(@NonNull String value, @NonNull Set<String> authors) {
    String author = value.trim();
    // longer texts are sentences
    if (author.split("\\s+").length <= 3) {
      String normalized = ScriptHints.normalizeAuthor(author);
      if (normalized.length() >= 3 && normalized.length() <= 25) {
        authors.add(normalized);
      }
    }
  }
}
