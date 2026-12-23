package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieLayout;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
