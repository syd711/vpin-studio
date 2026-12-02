package de.mephisto.vpin.ui.util;

import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the central color palette: every color of the UI lives in stylesheet-colors.css.
 */
class ThemeColorsTest {
  private static final Path RESOURCES = Path.of("src/main/resources");
  private static final Path JAVA = Path.of("src/main/java");
  private static final Path COLORS_CSS = RESOURCES.resolve("de/mephisto/vpin/ui/stylesheet-colors.css");
  /** the theme stylesheets hold hex values like stylesheet-colors.css, checked by themesOverrideOnlyPaletteTokens */
  private static final Path THEMES = RESOURCES.resolve("de/mephisto/vpin/ui/themes");

  private static final Pattern HEX = Pattern.compile("#[0-9a-fA-F]{3,8}\\b");
  private static final Pattern TOKEN_USE = Pattern.compile("(?<![\\w-])-c-[\\w-]+");
  private static final Pattern COLOR_CLASS_USE = Pattern.compile("(?<![\\w-])c-(?:text|icon|fill)-[\\w-]+");

  /** web-style.css is HTML CSS for a WebView, the demos are developer main classes */
  private static final Set<String> IGNORED = Set.of("stylesheet-colors.css", "web-style.css", "ThemeColors.java",
      "PositionResizerDemo.java", "PositionResizerDemo2.java", "PositionResizerDemo3.java");

  @Test
  void constantsResolveToColors() throws IllegalAccessException {
    for (Field field : ThemeColors.class.getFields()) {
      if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class && !field.getName().equals("RESOURCE")) {
        String value = (String) field.get(null);
        assertDoesNotThrow(() -> Color.web(value), field.getName());
      }
    }
    assertEquals("#FFFFFF", ThemeColors.WHITE);
    assertEquals(ThemeColors.INFO_BORDER, ThemeColors.ROW_SELECTED);
  }

  @Test
  void referencedTokensAndClassesAreDefined() throws IOException {
    String colors = Files.readString(COLORS_CSS, StandardCharsets.UTF_8);
    Set<String> missing = new TreeSet<>();
    for (Path file : files(RESOURCES, ".css", ".fxml")) {
      String content = Files.readString(file, StandardCharsets.UTF_8);
      Matcher tokens = TOKEN_USE.matcher(content);
      while (tokens.find()) {
        if (!ThemeColors.getTokens().containsKey(tokens.group())) {
          missing.add(file.getFileName() + ": " + tokens.group());
        }
      }
      Matcher classes = COLOR_CLASS_USE.matcher(content);
      while (classes.find()) {
        if (!colors.contains("." + classes.group() + " {")) {
          missing.add(file.getFileName() + ": ." + classes.group());
        }
      }
    }
    assertTrue(missing.isEmpty(), "Undefined color tokens / classes: " + missing);
  }

  @Test
  void noHardCodedColors() throws IOException {
    List<String> found = new ArrayList<>();
    for (Path file : files(RESOURCES, ".css", ".fxml")) {
      String content = Files.readString(file, StandardCharsets.UTF_8);
      if (file.toString().endsWith(".fxml")) {
        Matcher attr = Pattern.compile("\\s(textFill|iconColor|fill|stroke)=\"[^\"]*\"").matcher(content);
        while (attr.find()) {
          found.add(file.getFileName() + ": " + attr.group().trim());
        }
      }
      content = content.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?s)<!--.*?-->", "");
      Matcher hex = HEX.matcher(content);
      while (hex.find()) {
        found.add(file.getFileName() + ": " + hex.group());
      }
    }
    Pattern javaHex = Pattern.compile("\"[^\"\\n]*#[0-9a-fA-F]{6}");
    for (Path file : files(JAVA, ".java")) {
      for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
        if (!line.trim().startsWith("//") && javaHex.matcher(line).find()) {
          found.add(file.getFileName() + ": " + line.trim());
        }
      }
    }
    assertTrue(found.isEmpty(), "Hard coded colors, use stylesheet-colors.css / ThemeColors instead:\n" + String.join("\n", found));
  }

  @Test
  void themesOverrideOnlyPaletteTokens() throws IOException {
    Map<String, String> base = ThemeColors.readTokens(ThemeColors.RESOURCE, true);
    String colors = Files.readString(COLORS_CSS, StandardCharsets.UTF_8);
    String tokenSelector = colors.substring(colors.indexOf("*/") + 2, colors.indexOf("{")).strip();
    String stylesheet = Files.readString(RESOURCES.resolve("de/mephisto/vpin/ui/stylesheet.css"), StandardCharsets.UTF_8);

    Set<String> themeFiles = new TreeSet<>();
    for (Path file : files(THEMES, ".css")) {
      themeFiles.add(file.getFileName().toString());
    }
    for (ClientTheme theme : ClientTheme.values()) {
      assertEquals(theme, ClientTheme.fromId(theme.getId()));
      assertTrue(theme.getId().matches("[a-z0-9-]+"), theme.getId());
      if (theme.getResource() == null) {
        continue;
      }
      String fileName = "theme-" + theme.getId() + ".css";
      assertTrue(themeFiles.remove(fileName), "Missing " + fileName);
      assertTrue(stylesheet.contains("@import \"themes/" + fileName + "\";"), "stylesheet.css does not import " + fileName);

      String css = Files.readString(THEMES.resolve(fileName), StandardCharsets.UTF_8);
      String themeClass = "theme-" + theme.getId();
      for (String selector : tokenSelector.split(",")) {
        String styleClass = selector.strip();
        assertTrue(css.contains(styleClass + "." + themeClass), fileName + " misses " + styleClass + "." + themeClass);
        if (!styleClass.equals(".root")) {
          assertTrue(css.contains("." + themeClass + " " + styleClass), fileName + " misses ." + themeClass + " " + styleClass);
        }
      }

      Map<String, String> overrides = ThemeColors.readTokens(theme.getResource(), true);
      assertTrue(!overrides.isEmpty(), fileName + " defines no tokens");
      for (Map.Entry<String, String> entry : overrides.entrySet()) {
        assertTrue(base.containsKey(entry.getKey()), fileName + ": " + entry.getKey() + " is not a token of stylesheet-colors.css");
        assertTrue(HEX.matcher(entry.getValue()).matches(), fileName + ": " + entry.getKey() + " is not a hex color");
      }
      Map<String, String> tokens = ThemeColors.load(theme);
      for (String token : tokens.keySet()) {
        String value = tokens.get(token);
        for (int depth = 0; value.startsWith("-c-") && depth < 10; depth++) {
          value = tokens.get(value);
        }
        String resolved = value;
        assertDoesNotThrow(() -> Color.web(resolved), fileName + ": " + token);
      }
    }
    assertTrue(themeFiles.isEmpty(), "Theme stylesheets without a ClientTheme: " + themeFiles);
  }

  /**
   * Selected navigation items and table rows must stand out of their surface in every theme
   * (thresholds just below the values of the default theme, WCAG contrast ratio).
   */
  @Test
  void selectionIsVisibleInEveryTheme() {
    for (ClientTheme theme : ClientTheme.values()) {
      Map<String, String> tokens = ThemeColors.load(theme);
      assertContrast(theme, tokens, "-c-warn-bg", "-c-tile", 1.15);         // main navigation
      assertContrast(theme, tokens, "-c-warn-bg", "-c-panel", 1.15);        // preference navigation
      assertContrast(theme, tokens, "-c-table-selected", "-c-table-background", 1.2);
      assertContrast(theme, tokens, "-c-table-selected", "-c-table-hover", 1.05);
      assertContrast(theme, tokens, "-c-selected", "-c-tile", 1.2);          // list and tree views
      assertContrast(theme, tokens, "-c-warn", "-c-warn-bg", 3.0);            // text of the selected item / warning pill
    }
  }

  /**
   * Text must stay readable on its surfaces in every theme (WCAG contrast ratio: 4.5 for text, 3 for status
   * colors, bold or large text and icons).
   */
  @Test
  void textIsReadableInEveryTheme() {
    for (ClientTheme theme : ClientTheme.values()) {
      Map<String, String> tokens = ThemeColors.load(theme);
      for (String surface : List.of("-c-tile", "-c-panel", "-c-inset", "-c-darkest")) {
        assertContrast(theme, tokens, "-c-white", surface, 7);
        assertContrast(theme, tokens, "-c-muted", surface, 4.5);
        assertContrast(theme, tokens, "-c-subtle", surface, 3);
      }
      for (String text : List.of("-c-nav-text", "-c-text-secondary", "-c-text-soft", "-c-text-light", "-c-warm-white", "-c-warm-gray")) {
        assertContrast(theme, tokens, text, "-c-tile", 4.5);
      }
      for (String status : List.of("-c-ok", "-c-warn", "-c-error", "-c-info", "-c-link", "-c-danger", "-c-success-light", "-c-update", "-c-outdated")) {
        assertContrast(theme, tokens, status, "-c-tile", 3);
        assertContrast(theme, tokens, status, "-c-panel", 3);
      }
      assertContrast(theme, tokens, "-c-disabled", "-c-tile", 2.5);
      assertContrast(theme, tokens, "-c-ok", "-c-ok-bg", 3);
      assertContrast(theme, tokens, "-c-error", "-c-error-bg", 3);
      assertContrast(theme, tokens, "-c-error-text", "-c-error-banner", 4.5);
      assertContrast(theme, tokens, "-c-on-warn", "-c-warn", 4.5);
      assertContrast(theme, tokens, "-c-white", "-c-primary", 4.5);
      assertContrast(theme, tokens, "-c-table-header", "-c-table-header-background", 4.5);
      assertContrast(theme, tokens, "-c-white", "-c-black-box", 7);
    }
  }

  private static void assertContrast(ClientTheme theme, Map<String, String> tokens, String color, String background, double min) {
    double ratio = contrast(resolve(tokens, color), resolve(tokens, background));
    assertTrue(ratio >= min, String.format("%s: %s on %s has a contrast of %.2f, expected >= %.2f", theme, color, background, ratio, min));
  }

  private static String resolve(Map<String, String> tokens, String token) {
    String value = tokens.get(token);
    for (int depth = 0; value.startsWith("-c-") && depth < 10; depth++) {
      value = tokens.get(value);
    }
    return value;
  }

  private static double contrast(String a, String b) {
    double la = luminance(Color.web(a));
    double lb = luminance(Color.web(b));
    return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
  }

  private static double luminance(Color c) {
    return 0.2126 * channel(c.getRed()) + 0.7152 * channel(c.getGreen()) + 0.0722 * channel(c.getBlue());
  }

  private static double channel(double c) {
    return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
  }

  /**
   * The dialogs of vpin-studio-commons have their own stylesheet with default values of the tokens they use.
   */
  @Test
  void commonsDialogDefaultsMatchPalette() {
    Map<String, String> base = ThemeColors.readTokens(ThemeColors.RESOURCE, true);
    Map<String, String> commons = ThemeColors.readTokens("/de/mephisto/vpin/commons/fx/stylesheet.css", true);
    assertTrue(!commons.isEmpty(), "No -c-* defaults in the commons stylesheet");
    for (Map.Entry<String, String> entry : commons.entrySet()) {
      assertTrue(base.containsKey(entry.getKey()), entry.getKey() + " is not a token of stylesheet-colors.css");
      assertEquals(base.get(entry.getKey()).toUpperCase(), entry.getValue().toUpperCase(), "commons stylesheet.css " + entry.getKey());
    }
  }

  private static List<Path> files(Path root, String... extensions) throws IOException {
    try (Stream<Path> walk = Files.walk(root)) {
      return walk.filter(Files::isRegularFile)
          .filter(p -> !IGNORED.contains(p.getFileName().toString()))
          .filter(p -> root.equals(THEMES) || !p.startsWith(THEMES))
          .filter(p -> Stream.of(extensions).anyMatch(e -> p.toString().endsWith(e)))
          .toList();
    }
  }
}
