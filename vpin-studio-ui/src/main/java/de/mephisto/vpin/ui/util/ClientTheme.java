package de.mephisto.vpin.ui.util;

import de.mephisto.vpin.commons.utils.ThemePalette;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import org.jspecify.annotations.Nullable;

/**
 * The color themes of the client, chosen in "Preferences → Client Settings" ({@link LocalUISettings#THEME}).
 * Every theme except {@link #DARK} is a {@code themes/theme-<id>.css} that overrides -c-* tokens of
 * stylesheet-colors.css for the style class {@code theme-<id>}; it is imported by stylesheet.css.
 * A theme change is applied after a restart: {@link ThemeColors} reads the tokens once.
 */
public enum ClientTheme {
  DARK(LocalUISettings.DEFAULT_THEME),
  MIDNIGHT("midnight"),
  OLED("oled"),
  GRAPHITE("graphite"),
  LIGHT("light");

  private final String id;

  ClientTheme(String id) {
    this.id = id;
  }

  public String getId() {
    return id;
  }

  /**
   * @return the resource path of the theme stylesheet, null for the default theme
   */
  @Nullable
  public String getResource() {
    return ThemePalette.themeResource(id);
  }

  /**
   * @return the i18n key of the display name
   */
  public String getMessageKey() {
    return "pref.client.theme." + id;
  }

  public static ClientTheme fromId(@Nullable String id) {
    for (ClientTheme theme : values()) {
      if (theme.id.equals(id)) {
        return theme;
      }
    }
    return DARK;
  }

  public static ClientTheme current() {
    return fromId(LocalUISettings.getTheme());
  }
}
