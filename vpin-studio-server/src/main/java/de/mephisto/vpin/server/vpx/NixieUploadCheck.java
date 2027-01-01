package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieRomDisplays;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.util.ServerMessages;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks uploaded layout files (.nix) with the rules of the Nixie plugin, see {@code Parse} of vpinball
 * {@code NixieLayoutFile.cpp}: one invalid field is enough and the plugin ignores the whole file.
 */
public final class NixieUploadCheck {
  private final static Logger LOG = LoggerFactory.getLogger(NixieUploadCheck.class);

  private static final String WHITESPACE = " \t\r";
  /** like std::stof and std::stoi: text after the number is ignored */
  private static final Pattern FLOAT = Pattern.compile("\\s*([+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?)");
  private static final Pattern INT = Pattern.compile("\\s*([+-]?\\d+)");
  /** CTLPI_SEG_MAX_DISP_ELEMENTS */
  private static final int MAX_ELEMENTS = 32;

  private static final Set<String> WINDOWS = Set.of("Backglass", "ScoreView", "Topper");
  private static final Set<String> SEGMENT_TYPES = Set.of("Atari", "Bally", "Gottlieb", "Williams");
  private static final Map<Type, Set<String>> STYLES = Map.of(
      Type.DMD, Set.of("Auto", "Neon Plasma", "Red LED", "Green LED", "Yellow LED", "Generic Plasma", "Generic LED", "Colorized"),
      Type.SCREEN, Set.of("LCD", "CRT"),
      Type.SEGMENTS, Set.of("Auto", "Neon Plasma", "Blue VFD", "Green VFD", "Red LED", "Green LED", "Yellow LED", "Generic Plasma", "Generic LED"));

  private enum Type {
    DMD, SCREEN, SEGMENTS, PICTURE;

    @Nullable
    private static Type of(@NonNull String key) {
      return switch (key) {
        case "- DMD" -> DMD;
        case "- Screen" -> SCREEN;
        case "- SegDisplay" -> SEGMENTS;
        case "- Picture" -> PICTURE;
        default -> null;
      };
    }
  }

  /**
   * @param line the number of the invalid line, 0 if the file has no layout at all
   * @param text the content of this line
   */
  record Problem(int line, @NonNull String text) {
  }

  private static final class Visual {
    private final Type type;
    private final int line;
    private float width;
    private float height;
    private float[] pad = new float[4];
    private float @Nullable [] size;
    private int offsets;
    private int elements = -1;
    private String image = "";

    private Visual(@NonNull Type type, int line) {
      this.type = type;
      this.line = line;
    }

    /** the checks of the plugin at the end of a layout */
    private boolean isComplete() {
      boolean padded = pad[0] != 0 || pad[1] != 0 || pad[2] != 0 || pad[3] != 0;
      if (padded && (width - pad[0] - pad[2] <= 0 || height - pad[1] - pad[3] <= 0)) {
        return false;
      }
      return switch (type) {
        case DMD, SCREEN -> size != null && (int) size[0] >= 0 && (int) size[1] >= 0;
        case SEGMENTS -> elements > 0 || offsets > 0;
        case PICTURE -> !image.isEmpty();
      };
    }
  }

  private final List<Visual> visuals = new ArrayList<>();
  private final Set<String> images = new LinkedHashSet<>();

  private NixieUploadCheck() {
  }

  /** @return the message why the plugin ignores the file, null if it is valid */
  @Nullable
  public static String getError(@NonNull File file, @NonNull String fileName) throws IOException {
    Problem problem = new NixieUploadCheck().parse(read(file));
    if (problem == null) {
      return null;
    }
    return problem.line == 0 ? ServerMessages.msg("upload.error.nix_no_layout", fileName)
        : ServerMessages.msg("upload.error.nix_invalid", fileName, String.valueOf(problem.line), problem.text.strip());
  }

  /**
   * @return the number of the first invalid line of the layout file next to the table, 0 if the file has no layout, -1 if
   * the file is valid or there is none
   */
  public static int getInvalidLine(@NonNull Game game) {
    if (game.getGameFile() == null) {
      return -1;
    }
    File file = NixieLayoutService.getTableLayoutFile(game);
    if (!file.isFile()) {
      return -1;
    }
    try {
      Problem problem = validate(read(file));
      return problem != null ? problem.line : -1;
    }
    catch (IOException e) {
      LOG.warn("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage());
      return -1;
    }
  }

  /** @return what is wrong with the valid layout file next to the table, null if nothing is known to be */
  @Nullable
  public static String getWarning(@NonNull Game game) throws IOException {
    File file = NixieLayoutService.getTableLayoutFile(game);
    if (!file.isFile()) {
      return null;
    }
    String text = read(file);
    List<String> warnings = new ArrayList<>();
    NixieRomDisplays displays = NixieLayoutService.getRomDisplays(game);
    if (displays != null && !NixieLayoutFile.matches(text, displays)) {
      warnings.add(ServerMessages.msg("upload.warning.nix_mismatch", game.getRom()));
    }
    List<String> missing = getMissingImages(text, file.getParentFile());
    if (!missing.isEmpty()) {
      warnings.add(ServerMessages.msg("upload.warning.nix_images", String.join(", ", missing)));
    }
    return warnings.isEmpty() ? null : String.join("\n\n", warnings);
  }

  @Nullable
  static Problem validate(@NonNull String text) {
    return new NixieUploadCheck().parse(text);
  }

  /** @return the pictures and glass images that do not exist, relative paths start at the folder of the layout file */
  @NonNull
  static List<String> getMissingImages(@NonNull String text, @NonNull File folder) {
    NixieUploadCheck check = new NixieUploadCheck();
    check.parse(text);
    return check.images.stream().filter(image -> !exists(folder, image)).toList();
  }

  private static boolean exists(@NonNull File folder, @NonNull String image) {
    try {
      return Files.isRegularFile(folder.toPath().resolve(image));
    }
    catch (InvalidPathException e) {
      return false;
    }
  }

  @NonNull
  private static String read(@NonNull File file) throws IOException {
    return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
  }

  @Nullable
  private Problem parse(@NonNull String text) {
    int indentSize = 0;
    int expectedIndent = 0;
    int section = 0;
    String sectionText = "";
    Visual visual = null;
    String[] lines = text.split("\n");
    for (int i = 0; i < lines.length; i++) {
      String line = trimTrailing(lines[i]);
      if (line.isEmpty()) {
        continue;
      }
      Problem problem = new Problem(i + 1, line);
      int start = 0;
      while (WHITESPACE.indexOf(line.charAt(start)) >= 0) {
        start++;
      }
      if (indentSize == 0) {
        indentSize = start;
      }
      if (indentSize != 0 && start % indentSize != 0) {
        return problem;
      }
      int indent = indentSize == 0 ? 0 : start / indentSize;
      if (indent > expectedIndent) {
        return problem;
      }
      if (indent < expectedIndent) {
        if (indent <= 2) {
          visual = null;
        }
        expectedIndent = indent;
      }
      if (line.charAt(start) == '#') {
        continue;
      }
      if (indent == 0 && line.charAt(start) == '-') {
        Problem incomplete = section > 0 ? endLayout(section, sectionText, lines) : null;
        if (incomplete != null) {
          return incomplete;
        }
        if (!WINDOWS.contains(trimLeading(line.substring(start + 1)))) {
          return problem;
        }
        section = i + 1;
        sectionText = line;
        visual = null;
        expectedIndent = 1;
        continue;
      }
      int colon = line.indexOf(':');
      if (colon <= start) {
        return problem;
      }
      String key = line.substring(start, colon);
      String value = trimLeading(line.substring(colon + 1));
      Type type = Type.of(key);
      if ("Visuals".equals(key)) {
        if (indent != 1) {
          return problem;
        }
        expectedIndent = 2;
      }
      else if (type != null) {
        if (indent != 2) {
          return problem;
        }
        expectedIndent = 3;
        visual = new Visual(type, i + 1);
        visuals.add(visual);
      }
      else if (!isValid(key, value, indent, visual)) {
        return problem;
      }
      else if ("Glass".equals(key)) {
        expectedIndent = 4;
      }
    }
    return section > 0 ? endLayout(section, sectionText, lines) : new Problem(0, "");
  }

  @Nullable
  private Problem endLayout(int section, @NonNull String sectionText, @NonNull String[] lines) {
    if (visuals.isEmpty()) {
      return new Problem(section, sectionText);
    }
    for (Visual visual : visuals) {
      if (!visual.isComplete()) {
        return new Problem(visual.line, trimTrailing(lines[visual.line - 1]));
      }
    }
    visuals.clear();
    return null;
  }

  /** unknown fields are ignored by the plugin */
  private boolean isValid(@NonNull String key, @NonNull String value, int indent, @Nullable Visual visual) {
    Type type = visual != null ? visual.type : null;
    boolean field = indent == 3 && visual != null;
    boolean glass = indent == 4 && visual != null;
    switch (key) {
      case "Width", "Height" -> {
        Float size = toFloat(value);
        return indent == 1 && size != null && size >= 1;
      }
      case "Fit" -> {
        return indent == 1 && "Contain".equals(value);
      }
      case "Rect" -> {
        float[] rect = toArray(value);
        if (!field || rect.length != 4) {
          return false;
        }
        visual.width = rect[2];
        visual.height = rect[3];
        return true;
      }
      case "Pad" -> {
        float[] pad = toArray(value);
        if (!field || pad.length != 4 || pad[0] < 0 || pad[1] < 0 || pad[2] < 0 || pad[3] < 0) {
          return false;
        }
        visual.pad = pad;
        return true;
      }
      case "Style" -> {
        // the plugin does not check the style of pictures
        return field && (type == Type.PICTURE || STYLES.get(type).contains(value));
      }
      case "Src" -> {
        return field && type != Type.PICTURE;
      }
      case "Size" -> {
        float[] size = toArray(value);
        if (!field || type != Type.DMD && type != Type.SCREEN || size.length != 2) {
          return false;
        }
        visual.size = size;
        return true;
      }
      case "Type" -> {
        return field && type == Type.SEGMENTS && SEGMENT_TYPES.contains(value);
      }
      case "XPos" -> {
        int offsets = toArray(value).length;
        if (!field || type != Type.SEGMENTS || offsets == 0 || offsets > MAX_ELEMENTS || visual.elements != -1 && visual.elements != offsets) {
          return false;
        }
        visual.offsets = offsets;
        return true;
      }
      case "NElements" -> {
        Integer elements = toInt(value);
        if (!field || type != Type.SEGMENTS || elements == null || elements < 1 || elements > MAX_ELEMENTS || visual.offsets != 0 && visual.offsets != elements) {
          return false;
        }
        visual.elements = elements;
        return true;
      }
      case "Glass" -> {
        return field;
      }
      case "Tint" -> {
        return (field || glass) && toArray(value).length == 3;
      }
      case "Roughness" -> {
        return glass && toFloat(value) != null;
      }
      case "Image" -> {
        if (!glass && !(field && type == Type.PICTURE)) {
          return false;
        }
        if (field) {
          visual.image = value;
        }
        if (!value.isEmpty()) {
          images.add(value);
        }
        return true;
      }
      case "Area" -> {
        return glass && toArray(value).length == 4;
      }
      case "Ambient" -> {
        return glass && toArray(value).length == 3;
      }
      default -> {
        return true;
      }
    }
  }

  @NonNull
  private static String trimLeading(@NonNull String text) {
    int start = 0;
    while (start < text.length() && WHITESPACE.indexOf(text.charAt(start)) >= 0) {
      start++;
    }
    return text.substring(start);
  }

  @NonNull
  private static String trimTrailing(@NonNull String text) {
    int end = text.length();
    while (end > 0 && WHITESPACE.indexOf(text.charAt(end - 1)) >= 0) {
      end--;
    }
    return text.substring(0, end);
  }

  @Nullable
  private static Float toFloat(@NonNull String value) {
    Matcher matcher = FLOAT.matcher(value);
    return matcher.lookingAt() ? Float.valueOf(matcher.group(1)) : null;
  }

  @Nullable
  private static Integer toInt(@NonNull String value) {
    Matcher matcher = INT.matcher(value);
    try {
      return matcher.lookingAt() ? Integer.valueOf(matcher.group(1)) : null;
    }
    catch (NumberFormatException e) {
      return null;
    }
  }

  /** @return an empty array if the value is no array of numbers */
  private static float[] toArray(@NonNull String value) {
    int start = value.indexOf('[');
    int end = value.indexOf(']', start + 1);
    if (start < 0 || end < 0) {
      return new float[0];
    }
    String[] parts = value.substring(start + 1, end).split(",", -1);
    float[] result = new float[parts.length];
    for (int i = 0; i < parts.length; i++) {
      Float number = toFloat(parts[i]);
      if (number == null) {
        return new float[0];
      }
      result[i] = number;
    }
    return result;
  }
}
