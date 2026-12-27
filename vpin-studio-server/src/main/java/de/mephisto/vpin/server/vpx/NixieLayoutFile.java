package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieLayout;
import de.mephisto.vpin.restclient.vpx.NixieTableLayout;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Reads and changes the look (style, tint, glass image) of all displays in a layout file (.nix) of the Nixie plugin.
 * Everything else, including comments, is kept. The format is indentation based: layout sections (level 0), visuals
 * (level 2), their fields (level 3) and the fields of their glass (level 4), see vpinball {@code NixieLayoutFile.cpp}.
 */
final class NixieLayoutFile {
  private static final String DMD = "- DMD";
  private static final String SEGMENTS = "- SegDisplay";
  private static final String SCREEN = "- Screen";
  private static final String PICTURE = "- Picture";
  private static final String SCORE_VIEW = "- ScoreView";
  private static final String HEADER = "# Created by VPin Studio";
  private static final String AUTO = "Auto";
  private static final int NO_LEVEL = Integer.MAX_VALUE;
  static final String WHITE = "#FFFFFF";

  private NixieLayoutFile() {
  }

  /** a line without indentation and trailing whitespace, key and value are null if it is no field */
  private record Line(int level, @NonNull String indent, @NonNull String text, @Nullable String key, @Nullable String value) {
  }

  /** the values used by the displays of one or more files */
  static final class Values {
    private final Set<String> dmdStyles = new LinkedHashSet<>();
    private final Set<String> segmentStyles = new LinkedHashSet<>();
    private final Set<String> tints = new LinkedHashSet<>();
    private final Set<String> glassImages = new LinkedHashSet<>();

    void writeTo(@NonNull NixieLayout layout) {
      layout.setDmdStyle(single(dmdStyles));
      layout.setSegmentStyle(single(segmentStyles));
      layout.setTint(single(tints));
      layout.setGlassImage(single(glassImages));
    }

    @Nullable
    private static String single(@NonNull Set<String> values) {
      return values.size() == 1 ? values.iterator().next() : null;
    }
  }

  /**
   * @param scoreViews  the number of layouts for the ScoreView
   * @param onlyScreens the ScoreView layouts have video screens, but no DMD or segment displays
   * @param screenRatio width / height of the first video screen, 0 if unknown
   */
  record Summary(int scoreViews, boolean onlyScreens, float screenRatio) {
    boolean isOwnLayout() {
      return scoreViews == 1 || onlyScreens;
    }
  }

  @NonNull
  static Summary summarize(@NonNull String text) {
    int scoreViews = 0;
    boolean scoreView = false;
    boolean screens = false;
    boolean others = false;
    float ratio = 0;
    String visual = null;
    for (Line line : parse(text)) {
      if (line.level == 0) {
        scoreView = SCORE_VIEW.equals(line.text);
        scoreViews += scoreView ? 1 : 0;
      }
      if (line.level <= 2) {
        visual = line.level == 2 && scoreView ? line.key : null;
        screens |= SCREEN.equals(visual);
        others |= isDisplay(visual);
      }
      else if (line.level == 3 && ratio == 0 && SCREEN.equals(visual) && "Size".equals(line.key)) {
        int[] size = toInts(line.value, 2);
        ratio = size != null && size[0] > 0 && size[1] > 0 ? (float) size[0] / size[1] : 0;
      }
    }
    return new Summary(scoreViews, screens && !others, ratio);
  }

  /**
   * @return the single display of the file, null if the file has anything that would be lost by
   * {@link #writeTableLayout}: several layouts or displays, other windows, glass, tint, comments between the fields...
   */
  @Nullable
  static NixieTableLayout readTableLayout(@NonNull String text) {
    Map<String, String> fields = new LinkedHashMap<>();
    String visual = null;
    boolean section = false;
    for (Line line : parse(text)) {
      if (line.level == NO_LEVEL) {
        if (section && !line.text.isEmpty()) {
          return null;
        }
        continue;
      }
      if (line.level == 0) {
        if (section || !SCORE_VIEW.equals(line.text)) {
          return null;
        }
        section = true;
        continue;
      }
      String key = line.key;
      if (key == null) {
        return null;
      }
      boolean known = switch (line.level) {
        case 1 -> List.of("Width", "Height", "Visuals").contains(key) || ("Fit".equals(key) && "Contain".equals(line.value));
        // the picture is drawn first
        case 2 -> visual == null ? PICTURE.equals(key) || DMD.equals(key) || SCREEN.equals(key) : PICTURE.equals(visual) && (DMD.equals(key) || SCREEN.equals(key));
        case 3 -> visual != null && ("Rect".equals(key) || (PICTURE.equals(visual) ? "Image" : "Style").equals(key) || (!PICTURE.equals(visual) && "Size".equals(key)));
        default -> false;
      };
      if (!known) {
        return null;
      }
      if (line.level == 2) {
        visual = key;
      }
      if (fields.put((line.level == 3 ? visual : "") + key, line.value) != null) {
        return null;
      }
    }
    if (!DMD.equals(visual) && !SCREEN.equals(visual)) {
      return null;
    }
    int[] size = toInts("[" + fields.get("Width") + "," + fields.get("Height") + "]", 2);
    int[] source = toInts(fields.get(visual + "Size"), 2);
    int[] rect = toInts(fields.get(visual + "Rect"), 4);
    if (size == null || source == null || rect == null) {
      return null;
    }
    NixieTableLayout layout = new NixieTableLayout();
    layout.setWidth(size[0]);
    layout.setHeight(size[1]);
    layout.setSourceWidth(source[0]);
    layout.setSourceHeight(source[1]);
    layout.setDisplayX(rect[0]);
    layout.setDisplayY(rect[1]);
    layout.setDisplayWidth(rect[2]);
    layout.setDisplayHeight(rect[3]);
    layout.setStyle(fields.getOrDefault(visual + "Style", SCREEN.equals(visual) ? NixieTableLayout.STYLE_LCD : AUTO));
    if (NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle()) != SCREEN.equals(visual)) {
      return null;
    }
    if (fields.containsKey(PICTURE)) {
      int[] picture = toInts(fields.get(PICTURE + "Rect"), 4);
      String image = fields.get(PICTURE + "Image");
      if (image == null || picture == null || picture[0] != 0 || picture[1] != 0 || picture[2] != size[0] || picture[3] != size[1]) {
        return null;
      }
      layout.setBackgroundImage(image);
    }
    return layout;
  }

  /**
   * @param former the file that is replaced, the comments at its start are kept
   */
  @NonNull
  static String writeTableLayout(@NonNull NixieTableLayout layout, @Nullable String former) {
    boolean screen = NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle());
    List<String> lines = new ArrayList<>();
    if (former != null) {
      for (Line line : parse(former)) {
        if (line.level != NO_LEVEL) {
          break;
        }
        if (!line.text.isEmpty()) {
          lines.add(line.text);
        }
      }
    }
    if (lines.isEmpty()) {
      lines.add(HEADER);
    }
    lines.addAll(List.of("", SCORE_VIEW, "\tWidth: " + layout.getWidth(), "\tHeight: " + layout.getHeight(), "\tFit: Contain", "\tVisuals:"));
    if (layout.getBackgroundImage() != null) {
      lines.addAll(List.of("\t\t" + PICTURE + ":", "\t\t\tRect: [0,0," + layout.getWidth() + "," + layout.getHeight() + "]",
          "\t\t\tImage: " + layout.getBackgroundImage()));
    }
    lines.addAll(List.of("\t\t" + (screen ? SCREEN : DMD) + ":",
        "\t\t\tRect: [" + layout.getDisplayX() + "," + layout.getDisplayY() + "," + layout.getDisplayWidth() + "," + layout.getDisplayHeight() + "]",
        "\t\t\tStyle: " + layout.getStyle(),
        "\t\t\tSize: [" + layout.getSourceWidth() + "," + layout.getSourceHeight() + "]"));
    return String.join("\r\n", lines) + "\r\n";
  }

  /** @return null if the text is no array of whole numbers with this length */
  private static int @Nullable [] toInts(@Nullable String array, int length) {
    if (array == null || !array.startsWith("[") || !array.endsWith("]")) {
      return null;
    }
    String[] parts = array.substring(1, array.length() - 1).split(",");
    if (parts.length != length) {
      return null;
    }
    int[] result = new int[length];
    for (int i = 0; i < length; i++) {
      try {
        float value = Float.parseFloat(parts[i].strip());
        result[i] = (int) value;
        if (result[i] != value) {
          return null;
        }
      }
      catch (NumberFormatException e) {
        return null;
      }
    }
    return result;
  }

  static void read(@NonNull String text, @NonNull Values values) {
    String visual = null;
    String style = null;
    String tint = null;
    for (Line line : parse(text)) {
      if (line.level <= 2) {
        addVisual(values, visual, style, tint);
        visual = line.level == 2 ? line.key : null;
        style = AUTO;
        tint = WHITE;
      }
      else if (isDisplay(visual)) {
        if (line.level == 3 && "Style".equals(line.key)) {
          style = line.value;
        }
        else if (line.level == 3 && "Tint".equals(line.key)) {
          tint = toHex(line.value);
        }
        else if (line.level == 4 && "Image".equals(line.key)) {
          values.glassImages.add(fileName(line.value));
        }
      }
    }
    addVisual(values, visual, style, tint);
  }

  private static void addVisual(@NonNull Values values, @Nullable String visual, @Nullable String style, @Nullable String tint) {
    if (isDisplay(visual)) {
      (DMD.equals(visual) ? values.dmdStyles : values.segmentStyles).add(style);
      values.tints.add(tint);
    }
  }

  /**
   * Sets the non-null values of the layout on all DMD and segment displays. The glass image is only replaced, displays
   * without glass stay without.
   *
   * @param glassPath the path of the glass image for the file, relative to it or absolute
   */
  @NonNull
  static String apply(@NonNull String text, @NonNull NixieLayout layout, @Nullable String glassPath) {
    String nl = text.contains("\r\n") ? "\r\n" : "\n";
    List<String> result = new ArrayList<>();
    String visual = null;
    for (Line line : parse(text)) {
      if (line.level <= 2) {
        visual = line.level == 2 ? line.key : null;
      }
      String style = DMD.equals(visual) ? layout.getDmdStyle() : layout.getSegmentStyle();
      if (isDisplay(visual)) {
        if (line.level == 3 && (("Style".equals(line.key) && style != null) || ("Tint".equals(line.key) && layout.getTint() != null))) {
          // written below the visual instead
          continue;
        }
        if (line.level == 4 && "Image".equals(line.key) && glassPath != null) {
          result.add(line.indent + "Image: " + glassPath);
          continue;
        }
      }
      result.add(line.indent + line.text);
      if (line.level == 2 && isDisplay(visual)) {
        String indent = line.indent + line.indent.substring(0, line.indent.length() / 2);
        if (style != null) {
          result.add(indent + "Style: " + style);
        }
        if (layout.getTint() != null && !WHITE.equalsIgnoreCase(layout.getTint())) {
          result.add(indent + "Tint: " + toArray(layout.getTint()));
        }
      }
    }
    return String.join(nl, result) + nl;
  }

  /**
   * Joins the layouts of several files to one file, indented with tabs.
   *
   * @param imagePath converts the image paths, which are relative to the file they are in
   */
  @NonNull
  static String join(@NonNull List<String> texts, @NonNull UnaryOperator<String> imagePath) {
    StringBuilder result = new StringBuilder();
    for (String text : texts) {
      for (Line line : parse(text)) {
        if (line.level == NO_LEVEL) {
          // VPX checks the indentation of comments too
          continue;
        }
        String content = "Image".equals(line.key) && line.value != null && !line.value.isEmpty()
            ? "Image: " + imagePath.apply(line.value) : line.text;
        result.append("\t".repeat(line.level)).append(content).append("\r\n");
      }
      result.append("\r\n");
    }
    return result.toString();
  }

  /** empty lines and comments have the level {@link #NO_LEVEL}, they do not end a visual */
  @NonNull
  private static List<Line> parse(@NonNull String text) {
    List<Line> lines = new ArrayList<>();
    int unit = 0;
    for (String raw : (text.startsWith("\uFEFF") ? text.substring(1) : text).stripTrailing().split("\r?\n")) {
      String content = raw.strip();
      if (content.isEmpty()) {
        lines.add(new Line(NO_LEVEL, "", "", null, null));
        continue;
      }
      String indent = raw.substring(0, raw.indexOf(content));
      if (unit == 0) {
        unit = indent.length();
      }
      int level = unit == 0 ? 0 : indent.length() / unit;
      if (content.startsWith("#")) {
        lines.add(new Line(NO_LEVEL, indent, content, null, null));
        continue;
      }
      int colon = content.indexOf(':');
      lines.add(new Line(level, indent, content, colon > 0 ? content.substring(0, colon) : null, colon > 0 ? content.substring(colon + 1).strip() : null));
    }
    return lines;
  }

  private static boolean isDisplay(@Nullable String visual) {
    return DMD.equals(visual) || SEGMENTS.equals(visual);
  }

  @NonNull
  static String fileName(@NonNull String path) {
    return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
  }

  @NonNull
  private static String toArray(@NonNull String hex) {
    int rgb = Integer.parseInt(hex.substring(1), 16);
    return String.format(Locale.ROOT, "[%.3f,%.3f,%.3f]", ((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f);
  }

  @NonNull
  private static String toHex(@NonNull String array) {
    try {
      String[] parts = array.replace("[", "").replace("]", "").split(",");
      StringBuilder hex = new StringBuilder("#");
      for (int i = 0; i < 3; i++) {
        hex.append(String.format("%02X", Math.clamp(Math.round(Float.parseFloat(parts[i].strip()) * 255), 0, 255)));
      }
      return hex.toString();
    }
    catch (RuntimeException e) {
      return WHITE;
    }
  }
}
