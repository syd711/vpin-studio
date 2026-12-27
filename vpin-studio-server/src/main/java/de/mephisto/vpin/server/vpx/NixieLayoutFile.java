package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieLayout;
import de.mephisto.vpin.restclient.vpx.NixieRomDisplays;
import de.mephisto.vpin.restclient.vpx.NixieSegmentDisplay;
import de.mephisto.vpin.restclient.vpx.NixieTableLayout;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads and changes the look (style, tint, glass image) of all displays in a layout file (.nix) of the Nixie plugin, and
 * reads and writes files with a single layout.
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
  private static final String DEFAULT_DISPLAY = "ctrl://default/display";
  private static final Pattern SEGMENT_SOURCE = Pattern.compile("ctrl://default/seg\\?id=(\\d{1,3})");
  private static final Set<String> DISPLAY_FIELDS = Set.of("Rect", "Style", "Src", "Tint", "Glass", "Pad");
  private static final Set<String> SEGMENT_FIELDS = Set.of("XPos", "NElements", "Type");
  private static final Set<String> GLASS_FIELDS = Set.of("Tint", "Roughness", "Image", "Area", "Ambient");
  /** width / height of a digit, fixed in the plugin */
  private static final double DIGIT_RATIO = 24d / 32;
  private static final double SUGGESTED_WIDTH = 1920;
  private static final double SUGGESTED_HEIGHT = 1080;
  /** whole numbers are not precise enough for smaller layouts */
  private static final double MIN_PRECISE_SIZE = 600;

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

  /** a DMD, video screen or segment display with its fields (levels 3 and 4) */
  record Display(@NonNull String type, @NonNull List<Line> fields) {
    @Nullable
    private String get(@NonNull String key) {
      return fields.stream().filter(l -> l.level == 3 && key.equals(l.key)).map(Line::value).findFirst().orElse(null);
    }

    private boolean isSegments() {
      return SEGMENTS.equals(type);
    }

    /** @return the bounds, or null if they are missing or invalid */
    private double @Nullable [] rect() {
      return toDoubles(get("Rect"), 4);
    }

    /** @return the left positions of the digits, or null if they are invalid */
    private double @Nullable [] offsets() {
      String positions = get("XPos");
      if (positions != null) {
        return toDoubles(positions, -1);
      }
      double[] rect = rect();
      int[] elements = toInts("[" + get("NElements") + "]", 1);
      if (rect == null || elements == null || elements[0] < 1) {
        return null;
      }
      double[] result = new double[elements[0]];
      for (int i = 0; i < result.length; i++) {
        result[i] = rect[2] * i / result.length;
      }
      return result;
    }

    /** @return left, top, right and bottom of the digits, the width of the Rect is only used for the glass */
    private double[] bounds() {
      double[] rect = rect();
      double[] offsets = offsets();
      return new double[]{rect[0] + Arrays.stream(offsets).min().orElse(0), rect[1],
          rect[0] + Arrays.stream(offsets).max().orElse(0) + rect[3] * DIGIT_RATIO, rect[1] + rect[3]};
    }
  }

  /** a ScoreView layout with an optional background image and a DMD, a video screen or segment displays */
  record Layout(double width, double height, @Nullable String image, @NonNull List<Display> displays) {
  }

  /**
   * @return the layout of the file, null if the file has anything that would be lost by {@link #writeTableLayout}:
   * several layouts or different displays, other windows, comments between the fields...
   */
  @Nullable
  static Layout readLayout(@NonNull String text) {
    Map<String, String> fields = new LinkedHashMap<>();
    List<Display> displays = new ArrayList<>();
    Map<String, String> picture = null;
    boolean section = false;
    Set<String> keys = new HashSet<>();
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
      if (key == null || !section) {
        return null;
      }
      switch (line.level) {
        case 1 -> {
          if (!List.of("Width", "Height", "Fit", "Visuals").contains(key) || "Fit".equals(key) && !"Contain".equals(line.value) || fields.put(key, line.value) != null) {
            return null;
          }
        }
        case 2 -> {
          keys.clear();
          if (PICTURE.equals(key)) {
            // drawn first
            if (picture != null || !displays.isEmpty()) {
              return null;
            }
            picture = new LinkedHashMap<>();
          }
          else if (isDisplay(key) || SCREEN.equals(key)) {
            if (!displays.isEmpty() && !(SEGMENTS.equals(key) && displays.getLast().isSegments())) {
              return null;
            }
            displays.add(new Display(key, new ArrayList<>()));
          }
          else {
            return null;
          }
        }
        case 3, 4 -> {
          if (displays.isEmpty()) {
            if (picture == null || line.level == 4 || !List.of("Rect", "Image").contains(key) || picture.put(key, line.value) != null) {
              return null;
            }
          }
          else {
            boolean known = line.level == 4 ? GLASS_FIELDS.contains(key)
                : DISPLAY_FIELDS.contains(key) || (displays.getLast().isSegments() ? SEGMENT_FIELDS.contains(key) : "Size".equals(key));
            if (!known || !keys.add(line.level + key)) {
              return null;
            }
            displays.getLast().fields.add(line);
          }
        }
        default -> {
          return null;
        }
      }
    }
    double[] size = toDoubles("[" + fields.get("Width") + "," + fields.get("Height") + "]", 2);
    if (displays.isEmpty() || size == null || size[0] < 1 || size[1] < 1) {
      return null;
    }
    for (Display display : displays) {
      double[] rect = display.rect();
      if (rect == null || rect[2] <= 0 || rect[3] <= 0 || (display.isSegments() ? display.offsets() == null : toInts(display.get("Size"), 2) == null)) {
        return null;
      }
    }
    if (picture != null) {
      double[] rect = toDoubles(picture.get("Rect"), 4);
      if (picture.get("Image") == null || rect == null || rect[0] != 0 || rect[1] != 0 || rect[2] != size[0] || rect[3] != size[1]) {
        return null;
      }
    }
    return new Layout(size[0], size[1], picture != null ? picture.get("Image") : null, displays);
  }

  /** @return the editable values of the file, null if it can't be edited, see {@link #readLayout} */
  @Nullable
  static NixieTableLayout readTableLayout(@NonNull String text) {
    Layout layout = readLayout(text);
    return layout != null ? toTableLayout(layout) : null;
  }

  @Nullable
  private static NixieTableLayout toTableLayout(@NonNull Layout source) {
    NixieTableLayout layout = new NixieTableLayout();
    layout.setBackgroundImage(source.image);
    Display first = source.displays.getFirst();
    if (first.isSegments()) {
      Set<String> styles = source.displays.stream().map(d -> d.get("Style") != null ? d.get("Style") : AUTO).collect(Collectors.toSet());
      layout.setStyle(styles.size() == 1 ? styles.iterator().next() : null);
      double[] area = getArea(source.displays);
      double width = area[2] - area[0];
      double height = area[3] - area[1];
      double scale = NixieTableLayout.MAX_SIZE / Math.max(width, height);
      layout.setSourceWidth(Math.max(1, (int) Math.round(width * scale)));
      layout.setSourceHeight(Math.max(1, (int) Math.round(height * scale)));
      for (Display display : source.displays) {
        double[] bounds = display.bounds();
        NixieSegmentDisplay segments = new NixieSegmentDisplay();
        segments.setElements(display.offsets().length);
        Matcher id = SEGMENT_SOURCE.matcher(String.valueOf(display.get("Src")));
        segments.setId(id.matches() ? Integer.parseInt(id.group(1)) : 0);
        layout.setCustomSource(layout.isCustomSource() || !id.matches());
        segments.setX((bounds[0] - area[0]) / width);
        segments.setY((bounds[1] - area[1]) / height);
        segments.setWidth((bounds[2] - bounds[0]) / width);
        segments.setHeight((bounds[3] - bounds[1]) / height);
        layout.getSegmentDisplays().add(segments);
      }
      // the layouts of the plugin use small units and their digits exceed the layout a bit
      double unit = isWhole(source.width) && isWhole(source.height) && Math.max(source.width, source.height) >= MIN_PRECISE_SIZE ? 1 : SUGGESTED_WIDTH / source.width;
      layout.setWidth((int) Math.round(source.width * unit));
      layout.setHeight(Math.max(1, (int) Math.round(source.height * unit)));
      int left = Math.max(0, (int) Math.round(area[0] * unit));
      int top = Math.max(0, (int) Math.round(area[1] * unit));
      layout.setDisplayX(Math.min(left, layout.getWidth() - 1));
      layout.setDisplayY(Math.min(top, layout.getHeight() - 1));
      layout.setDisplayWidth(Math.clamp(Math.round(area[2] * unit) - layout.getDisplayX(), 1, layout.getWidth() - layout.getDisplayX()));
      layout.setDisplayHeight(Math.clamp(Math.round(area[3] * unit) - layout.getDisplayY(), 1, layout.getHeight() - layout.getDisplayY()));
      return layout;
    }

    boolean screen = SCREEN.equals(first.type);
    int[] size = toInts("[" + source.width + "," + source.height + "]", 2);
    int[] display = toInts(first.get("Size"), 2);
    int[] rect = toInts(first.get("Rect"), 4);
    if (size == null || display == null || rect == null) {
      return null;
    }
    layout.setWidth(size[0]);
    layout.setHeight(size[1]);
    layout.setSourceWidth(display[0]);
    layout.setSourceHeight(display[1]);
    layout.setDisplayX(rect[0]);
    layout.setDisplayY(rect[1]);
    layout.setDisplayWidth(rect[2]);
    layout.setDisplayHeight(rect[3]);
    layout.setCustomSource(first.get("Src") != null && !DEFAULT_DISPLAY.equals(first.get("Src")));
    layout.setStyle(first.get("Style") != null ? first.get("Style") : screen ? NixieTableLayout.STYLE_LCD : AUTO);
    return NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle()) == screen ? layout : null;
  }

  private static double[] getArea(@NonNull List<Display> displays) {
    double[] result = displays.getFirst().bounds();
    for (Display display : displays) {
      double[] bounds = display.bounds();
      result = new double[]{Math.min(result[0], bounds[0]), Math.min(result[1], bounds[1]), Math.max(result[2], bounds[2]), Math.max(result[3], bounds[3])};
    }
    return result;
  }

  /**
   * The displays of a layout of the plugin for a new layout file: they fill a layout of about 1920x1080.
   *
   * @return null if it can't be used as template
   */
  @Nullable
  static NixieTableLayout toSuggestion(@NonNull List<Display> displays) {
    NixieTableLayout layout = toTableLayout(new Layout(SUGGESTED_WIDTH, SUGGESTED_HEIGHT, null, displays));
    if (layout != null) {
      double scale = Math.min(SUGGESTED_WIDTH / layout.getSourceWidth(), SUGGESTED_HEIGHT / layout.getSourceHeight());
      layout.setDisplayX(0);
      layout.setDisplayY(0);
      layout.setWidth((int) Math.max(1, Math.round(layout.getSourceWidth() * scale)));
      layout.setHeight((int) Math.max(1, Math.round(layout.getSourceHeight() * scale)));
      layout.setDisplayWidth(layout.getWidth());
      layout.setDisplayHeight(layout.getHeight());
    }
    return layout;
  }

  /**
   * The segment displays of a ROM the plugin has no layout for, arranged like in the VPinMAME window.
   */
  @NonNull
  static List<Display> createSegments(@NonNull List<PinmameDisplays.Segments> segments) {
    List<Integer> rows = segments.stream().map(PinmameDisplays.Segments::top).distinct().sorted().toList();
    List<Display> result = new ArrayList<>();
    for (int id = 0; id < segments.size(); id++) {
      PinmameDisplays.Segments display = segments.get(id);
      double height = display.small() ? 20 : 32;
      double pitch = display.small() ? 11.5 : 18.5;
      double[] offsets = new double[display.elements()];
      for (int i = 0; i < offsets.length; i++) {
        offsets[i] = i * pitch;
      }
      double[] rect = {display.left() / 2d * 18.5, rows.indexOf(display.top()) * 36, offsets.length * pitch, height};
      result.add(new Display(SEGMENTS, List.of(field(3, "Rect", format(rect)), field(3, "Src", "ctrl://default/seg?id=" + id), field(3, "XPos", format(offsets)))));
    }
    return result;
  }

  @NonNull
  private static Line field(int level, @NonNull String key, @NonNull String value) {
    return new Line(level, "", key + ": " + value, key, value);
  }

  /**
   * @param former   the file that is replaced, the comments at its start are kept
   * @param template the displays to use, their other fields (e.g. the glass) are kept. Null for a plain DMD or screen.
   */
  @NonNull
  static String writeTableLayout(@NonNull NixieTableLayout layout, @Nullable String former, @Nullable List<Display> template) {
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
    if (template != null && template.getFirst().isSegments()) {
      writeSegments(layout, template, lines);
    }
    else {
      writeDisplay(layout, template != null ? template.getFirst() : null, lines);
    }
    return String.join("\r\n", lines) + "\r\n";
  }

  private static void writeDisplay(@NonNull NixieTableLayout layout, @Nullable Display template, @NonNull List<String> lines) {
    double[] rect = {layout.getDisplayX(), layout.getDisplayY(), layout.getDisplayWidth(), layout.getDisplayHeight()};
    lines.addAll(List.of("\t\t" + (NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle()) ? SCREEN : DMD) + ":",
        "\t\t\tRect: " + format(rect),
        "\t\t\tStyle: " + layout.getStyle(),
        "\t\t\tSize: [" + layout.getSourceWidth() + "," + layout.getSourceHeight() + "]"));
    if (template != null) {
      double[] former = template.rect();
      writeOtherFields(template, rect[2] / former[2], rect[3] / former[3], Set.of("Rect", "Style", "Size"), lines);
    }
  }

  private static void writeSegments(@NonNull NixieTableLayout layout, @NonNull List<Display> template, @NonNull List<String> lines) {
    double[] area = getArea(template);
    double width = area[2] - area[0];
    double height = area[3] - area[1];
    // the plugin derives the width of the digits from their height, so the ratio has to be kept
    double scale = Math.min(layout.getDisplayWidth() / width, layout.getDisplayHeight() / height);
    double left = layout.getDisplayX() + (layout.getDisplayWidth() - width * scale) / 2;
    double top = layout.getDisplayY() + (layout.getDisplayHeight() - height * scale) / 2;
    for (Display display : template) {
      double[] rect = display.rect();
      lines.add("\t\t" + SEGMENTS + ":");
      lines.add("\t\t\tRect: " + format(left + (rect[0] - area[0]) * scale, top + (rect[1] - area[1]) * scale, rect[2] * scale, rect[3] * scale));
      String style = layout.getStyle() != null ? layout.getStyle() : display.get("Style");
      if (style != null && !AUTO.equals(style)) {
        lines.add("\t\t\tStyle: " + style);
      }
      lines.add("\t\t\tXPos: " + format(Arrays.stream(display.offsets()).map(x -> x * scale).toArray()));
      writeOtherFields(display, scale, scale, Set.of("Rect", "Style", "XPos", "NElements"), lines);
    }
  }

  private static void writeOtherFields(@NonNull Display display, double scaleX, double scaleY, @NonNull Set<String> written, @NonNull List<String> lines) {
    for (Line line : display.fields) {
      if (line.level == 3 && written.contains(line.key)) {
        continue;
      }
      double[] pad = line.level == 3 && "Pad".equals(line.key) ? toDoubles(line.value, 4) : null;
      lines.add("\t".repeat(line.level) + (pad != null ? "Pad: " + format(pad[0] * scaleX, pad[1] * scaleY, pad[2] * scaleX, pad[3] * scaleY) : line.text));
    }
  }

  @NonNull
  private static String[] splitSections(@NonNull String text) {
    return text.split("(?m)^(?=- )");
  }

  /**
   * The part of the file that can be edited: the whole file if it has a single layout. A file with several layouts, e.g. the
   * one the Studio writes if only the look of a table is changed, is reduced to the layout Nixie uses for the ROM.
   *
   * @return null if there is no such layout, or if anything else than unused layouts would be lost
   */
  @Nullable
  static String selectLayout(@NonNull String text, @Nullable NixieRomDisplays displays) {
    if (readTableLayout(text) != null) {
      return text;
    }
    if (displays == null) {
      return null;
    }
    String best = null;
    int bestScore = 0;
    boolean ambiguous = false;
    for (String section : splitSections(text)) {
      if (!section.startsWith("- ")) {
        // comments at the start
        continue;
      }
      NixieTableLayout layout = readTableLayout(section);
      if (layout == null) {
        return null;
      }
      if (displays.matches(layout)) {
        int score = getScore(layout);
        ambiguous = score == bestScore || ambiguous && score < bestScore;
        if (score > bestScore) {
          best = section;
          bestScore = score;
        }
      }
    }
    // Nixie decides by the shape of the window then
    return ambiguous ? null : best;
  }

  /** the plugin prefers the layout with the most displays, and DMDs and screens over segment displays */
  static int getScore(@NonNull NixieTableLayout layout) {
    return layout.hasSegments() ? layout.getSegmentDisplays().size() : Integer.MAX_VALUE;
  }

  /**
   * @return false if the file has layouts for the ScoreView, but none of them can be used for the displays of the ROM.
   * Layouts the Studio does not understand are not judged.
   */
  static boolean matches(@NonNull String text, @NonNull NixieRomDisplays displays) {
    boolean scoreView = false;
    for (String section : splitSections(join(List.of(text), image -> image))) {
      if (section.startsWith(SCORE_VIEW)) {
        scoreView = true;
        NixieTableLayout layout = readTableLayout(section);
        if (layout == null || displays.matches(layout)) {
          return true;
        }
      }
    }
    return !scoreView;
  }

  private static boolean isWhole(double value) {
    return value == Math.rint(value);
  }

  /** with up to 3 decimals */
  @NonNull
  private static String format(double... values) {
    return Arrays.stream(values)
        .mapToObj(v -> {
          String text = new BigDecimal(v).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
          return "-0".equals(text) ? "0" : text;
        })
        .collect(Collectors.joining(",", "[", "]"));
  }

  /**
   * @param length the required length, -1 for any
   * @return null if the text is no array of numbers with this length
   */
  private static double @Nullable [] toDoubles(@Nullable String array, int length) {
    if (array == null || !array.startsWith("[") || !array.endsWith("]")) {
      return null;
    }
    try {
      double[] result = Arrays.stream(array.substring(1, array.length() - 1).split(",")).mapToDouble(v -> Double.parseDouble(v.strip())).toArray();
      return length == -1 || result.length == length ? result : null;
    }
    catch (NumberFormatException e) {
      return null;
    }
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
