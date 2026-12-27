package de.mephisto.vpin.commons.utils.localsettings;

import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.commons.utils.Updater;
import javafx.scene.shape.Rectangle;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.*;

public class LocalUISettings {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final String LAST_FOLDER_SELECTION = "lastFolderSelection";
  public static final String DROP_IN_FOLDER = "dropInFolder";
  public static final String DROP_IN_FOLDER_ENABLED = "dropInFolderEnabled";
  /**
   * Folder of this client the installed drop-in files are moved to.
   */
  public static final String DROP_IN_POST_TARGET_FOLDER = "dropInPostTargetFolder";
  public static final String DROP_IN_SORT = "dropInSort";
  public static final String LANGUAGE = "language";
  /**
   * Contact of the last bug report, e.g. the Discord name.
   */
  public static final String BUG_REPORT_CONTACT = "bugReportContact";
  public static final String ASSET_MANAGER_DESELECTED_SOURCES = "assetManagerDeselectedSources";

  /**
   * Base UI text size in px of this client, applied as inline "-fx-font-size" on every window root
   * by {@link de.mephisto.vpin.commons.utils.WidgetFactory#applyFontSize}; changed with Ctrl +/- or
   * in Preferences > Client Settings.
   */
  public static final String FONT_SIZE = "fontSize";
  public static final int DEFAULT_FONT_SIZE = 14;
  public static final int MIN_FONT_SIZE = 10;
  public static final int MAX_FONT_SIZE = 18;

  /**
   * Color theme id of this client, e.g. "midnight". Every theme except the default adds the style class
   * "theme-&lt;id&gt;" to the window roots and popups ({@link de.mephisto.vpin.commons.utils.WidgetFactory#applyClientStyle}),
   * the ui module's themes/theme-&lt;id&gt;.css overrides the -c-* color tokens for it. Applied on restart.
   */
  public static final String THEME = "theme";
  public static final String DEFAULT_THEME = "dark";

  /**
   * Windows parks minimized windows at -32000/-32000 (divided by the display scaling). Other negative positions are
   * valid: they belong to monitors left of or above the primary one.
   */
  private static final int MINIMIZED_POSITION = -8000;

  private static PropertiesStore store;

  private static List<LocalSettingsChangeListener> listeners;

  private static final Map<String, Object> jsonSettingsCache = new HashMap<>();
  private static File propertiesFile;

  static {
    initialize();
  }

  private static void initialize() {
    File basePath = Updater.getWriteableBaseFolder();
    propertiesFile = new File(basePath, "config/settings.properties");
    propertiesFile.getParentFile().mkdirs();
    store = PropertiesStore.create(propertiesFile);

    listeners = new ArrayList<>();
  }

  public static <T> T getTablePreference(Class<?> clazz) {
    try {
      String clazzName = clazz.getSimpleName();
      if (!jsonSettingsCache.containsKey(clazzName)) {
        BaseTableSettings baseTableSettings = LocalJsonSettings.load(clazz.getSimpleName(), BaseTableSettings.class);
        jsonSettingsCache.put(clazzName, baseTableSettings);
      }
      return (T) jsonSettingsCache.get(clazzName);
    }
    catch (Exception e) {
      LOG.error("Failed to read preferences: {}", e.getMessage(), e);
    }
    return null;
  }

  public static void addListener(LocalSettingsChangeListener listener) {
    listeners.add(listener);
  }

  public static void saveProperty(@NonNull String key, @Nullable String value) {
    store.set(key, value);
    for (LocalSettingsChangeListener listener : listeners) {
      listener.localSettingsChanged(key, value);
    }
  }

  public static void saveJsonProperty(@NonNull String key, @Nullable Object value) {
    try {
      String json = LocalJsonSettings.objectMapper.writeValueAsString(value);
      saveProperty(key, json);
    }
    catch (Exception e) {
      LOG.warn("Failed to write json preference for {}: {}", key, e.getMessage(), e);
    }
  }

  public static <T> T getJsonProperty(@NonNull String key, @NonNull Class<T> clazz, @Nullable T defaultValue) {
    try {
      String value = getString(key);
      if (!StringUtils.isEmpty(value)) {
        return (T) LocalJsonSettings.objectMapper.readValue(value, clazz);
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to read json preference for {}: {}", key, e.getMessage(), e);
    }
    return defaultValue;
  }

  @Nullable
  public static String getProperties(@NonNull String key) {
    if (store.containsKey(key)) {
      return store.get(key);
    }
    return null;
  }

  public static boolean getBoolean(@NonNull String key) {
    if (store.containsKey(key)) {
      String s = store.get(key);
      return Boolean.valueOf(s);
    }
    return false;
  }

  public static String getString(@NonNull String key) {
    if (store.containsKey(key)) {
      return store.get(key);
    }
    return null;
  }

  /**
   * The client's base UI text size, clamped to [{@link #MIN_FONT_SIZE}, {@link #MAX_FONT_SIZE}].
   */
  public static int getFontSize() {
    int size = DEFAULT_FONT_SIZE;
    String value = getString(FONT_SIZE);
    if (!StringUtils.isEmpty(value)) {
      try {
        size = Integer.parseInt(value.trim());
      }
      catch (NumberFormatException e) {
        LOG.warn("Invalid font size '{}', using {}", value, DEFAULT_FONT_SIZE);
      }
    }
    return clampFontSize(size);
  }

  public static int clampFontSize(int size) {
    return Math.min(MAX_FONT_SIZE, Math.max(MIN_FONT_SIZE, size));
  }

  /**
   * The client's color theme id, {@link #DEFAULT_THEME} if none or an invalid one is stored.
   */
  @NonNull
  public static String getTheme() {
    String value = getString(THEME);
    if (value != null && value.trim().matches("[a-z0-9-]+")) {
      return value.trim();
    }
    return DEFAULT_THEME;
  }

  public static void saveLastFolderLocation(@Nullable File file) {
    if (file != null) {
      if (file.isFile()) {
        file = file.getParentFile();
      }
      store.set(LAST_FOLDER_SELECTION, file.getAbsolutePath());
    }
  }

  @Nullable
  public static File getLastFolderSelection() {
    if (store.containsKey(LAST_FOLDER_SELECTION)) {
      return new File(store.get(LAST_FOLDER_SELECTION));
    }
    return null;
  }

  public static void saveLocation(int x, int y, int width, int height) {
    if (isValidLocation(x, y)) {
      store.set(Map.of("x", String.valueOf(x), "y", String.valueOf(y),
          "width", String.valueOf(width), "height", String.valueOf(height)));
      LOG.info("Saved window position to store.");
    }
  }

  public static void saveLocation(String id, int x, int y, int width, int height) {
    if (id != null && isValidLocation(x, y)) {
      store.set(Map.of(id + ".x", String.valueOf(x), id + ".y", String.valueOf(y),
          id + ".width", String.valueOf(width), id + ".height", String.valueOf(height)));
      LOG.info("Saved window position to store for " + id);
    }
  }

  static boolean isValidLocation(int x, int y) {
    return x > MINIMIZED_POSITION && y > MINIMIZED_POSITION;
  }

  public static Rectangle getPosition() {
    Rectangle rectangle = new Rectangle();
    rectangle.setX(store.getInt("x", -1));
    rectangle.setY(store.getInt("y", -1));
    rectangle.setWidth(store.getInt("width", -1));
    rectangle.setHeight(store.getInt("height", -1));
    return rectangle;
  }

  public static Rectangle getPosition(String id) {
    if (store.containsKey(id + ".x")) {
      Rectangle rectangle = new Rectangle();
      rectangle.setX(store.getInt(id + ".x", -1));
      rectangle.setY(store.getInt(id + ".y", -1));
      rectangle.setWidth(store.getInt(id + ".width", -1));
      rectangle.setHeight(store.getInt(id + ".height", -1));
      return rectangle;
    }

    return null;
  }

  public static void setModal(String stateId, boolean modal) {
    store.set(stateId + "_modality", String.valueOf(modal));
  }

  public static boolean isModal(String stateId) {
    String key = stateId + "_modality";
    if (store.containsKey(key)) {
      return store.getBoolean(key);
    }
    return true;
  }

  public static boolean isMaximizeable(String stateId) {
    if (stateId == null) {
      return true;
    }

    return !stateId.equalsIgnoreCase("dialog-table-data");
  }

  public static void reset() {
    Set<Object> objects = store.getProperties().keySet();
    for (Object object : objects) {
      if (String.valueOf(object).endsWith(".x") ||
          String.valueOf(object).endsWith(".y") ||
          String.valueOf(object).endsWith(".width") ||
          String.valueOf(object).endsWith(".height")) {
        store.remove(String.valueOf(object));
      }
    }
  }
}
