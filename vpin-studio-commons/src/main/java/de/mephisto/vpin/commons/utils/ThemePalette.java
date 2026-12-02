package de.mephisto.vpin.commons.utils;

import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The -c-* color tokens of the Studio UI palette (vpin-studio-ui stylesheet-colors.css) with the overrides of the
 * client's color theme (themes/theme-&lt;id&gt;.css), read once. Lets the color constants of this module follow the
 * theme in the Studio client; without the ui module on the classpath (server: overlays, pause menu) the palette is
 * empty and {@link #hex(String, String)} returns the fallback. The ui module's ThemeColors is built on it.
 */
public final class ThemePalette {
  private static final Logger LOG = LoggerFactory.getLogger(ThemePalette.class);

  public static final String COLORS_RESOURCE = "/de/mephisto/vpin/ui/stylesheet-colors.css";
  public static final String THEMES_FOLDER = "/de/mephisto/vpin/ui/themes/";

  private static final Pattern TOKEN_PATTERN = Pattern.compile("(?<![\\w-])(-c-[\\w-]+)\\s*:\\s*([^;]+);");
  private static final Pattern HEX_PATTERN = Pattern.compile("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?");

  /** The theme in use, read once at startup: a theme change needs a restart. */
  public static final String THEME = LocalUISettings.getTheme();

  private static final Map<String, String> TOKENS = ThemePalette.class.getResource(COLORS_RESOURCE) != null
      ? load(THEME) : Collections.emptyMap();

  private ThemePalette() {
  }

  /**
   * @return the stylesheet of a theme, null for the default theme
   */
  public static String themeResource(@NonNull String themeId) {
    return LocalUISettings.DEFAULT_THEME.equals(themeId) ? null : THEMES_FOLDER + "theme-" + themeId + ".css";
  }

  /**
   * @param token    a -c-* token, e.g. "-c-error"
   * @param fallback the value without the Studio palette (server)
   * @return the hex value of the token in the active theme, aliases resolved
   */
  public static String hex(String token, String fallback) {
    if (TOKENS.isEmpty()) {
      return fallback;
    }
    return resolve(TOKENS, token);
  }

  /**
   * @return the hex value of the token, aliases are resolved
   * @throws IllegalStateException if the token is not a hex color
   */
  public static String resolve(Map<String, String> tokens, String token) {
    String value = tokens.get(token);
    int depth = 0;
    while (value != null && value.startsWith("-c-") && depth++ < 10) {
      value = tokens.get(value);
    }
    if (value == null || !HEX_PATTERN.matcher(value).matches()) {
      throw new IllegalStateException("Color token " + token + " is not defined as hex color in " + COLORS_RESOURCE);
    }
    return value;
  }

  public static Map<String, String> getTokens() {
    return Collections.unmodifiableMap(TOKENS);
  }

  /**
   * Reads the -c-* tokens of stylesheet-colors.css, overridden by those of the theme stylesheet.
   */
  public static Map<String, String> load(String themeId) {
    Map<String, String> result = readTokens(COLORS_RESOURCE, true);
    String theme = themeResource(themeId);
    if (theme != null) {
      result.putAll(readTokens(theme, false));
    }
    return result;
  }

  /**
   * Reads the -c-* declarations of a stylesheet; the first declaration of a token wins.
   */
  public static Map<String, String> readTokens(String resource, boolean required) {
    Map<String, String> result = new HashMap<>();
    try (InputStream in = ThemePalette.class.getResourceAsStream(resource)) {
      if (in == null) {
        if (required) {
          throw new IllegalStateException("Missing color stylesheet " + resource);
        }
        LOG.error("Missing theme stylesheet {}, using the default colors", resource);
        return result;
      }
      String css = new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
      Matcher m = TOKEN_PATTERN.matcher(css);
      while (m.find()) {
        result.putIfAbsent(m.group(1), m.group(2).trim());
      }
    }
    catch (IOException e) {
      LOG.error("Failed to read color stylesheet {}: {}", resource, e.getMessage(), e);
      throw new IllegalStateException(e);
    }
    return result;
  }
}
