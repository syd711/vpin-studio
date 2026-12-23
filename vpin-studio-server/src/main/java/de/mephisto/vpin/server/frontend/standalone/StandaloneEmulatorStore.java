package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads and writes the VPX installations of the Standalone mode, which has no frontend that stores them, from and to
 * the system properties:
 * <pre>
 * visualPinball.installationDir=...     the default emulator, set by the installer
 * visualPinball.2.installationDir=...   additional emulators, by their id
 * </pre>
 */
public class StandaloneEmulatorStore {
  /** The emulator of the installer, it always exists */
  public static final int DEFAULT_EMULATOR_ID = GameEmulatorRepresentation.STANDALONE_DEFAULT_ID;

  private static final String PREFIX = "visualPinball.";
  private static final Pattern ADDITIONAL_KEY = Pattern.compile("visualPinball\\.(\\d{1,8})\\..+");

  private static final String INSTALLATION_DIR = suffix(SystemInfo.STANDALONE_INSTALLATION_DIR);
  private static final String TABLES_DIR = suffix(SystemInfo.STANDALONE_TABLES_DIR);
  private static final String EXECUTABLE = suffix(SystemInfo.STANDALONE_EXECUTABLE);
  private static final String NAME = "name";
  private static final String DESCRIPTION = "description";
  private static final String ENABLED = "enabled";

  /** Ids are not reused, as game ids and settings refer to them */
  private static final String LAST_ID = PREFIX + "lastEmulatorId";

  private final PropertiesStore store;

  public StandaloneEmulatorStore(@NonNull PropertiesStore store) {
    this.store = store;
  }

  /**
   * @return all emulators ordered by id, the default one first
   */
  @NonNull
  public List<StandaloneEmulatorConfig> getEmulators() {
    List<StandaloneEmulatorConfig> result = new ArrayList<>();
    for (int id : getIds()) {
      result.add(new StandaloneEmulatorConfig(id, get(id, NAME), get(id, DESCRIPTION), get(id, INSTALLATION_DIR),
          get(id, TABLES_DIR), get(id, EXECUTABLE), !"false".equalsIgnoreCase(get(id, ENABLED))));
    }
    return result;
  }

  public void save(@NonNull StandaloneEmulatorConfig config) {
    int id = config.id();
    Map<String, String> values = new LinkedHashMap<>();
    values.put(key(id, NAME), StringUtils.trimToNull(config.name()));
    values.put(key(id, DESCRIPTION), StringUtils.trimToNull(config.description()));
    values.put(key(id, INSTALLATION_DIR), StringUtils.trimToNull(config.installationDir()));
    values.put(key(id, TABLES_DIR), StringUtils.trimToNull(config.tablesDir()));
    values.put(key(id, EXECUTABLE), StringUtils.trimToNull(config.executable()));
    values.put(key(id, ENABLED), String.valueOf(config.enabled()));
    if (id >= nextId()) {
      values.put(LAST_ID, String.valueOf(id));
    }
    store.update(values);
  }

  /**
   * @return false for the default emulator, which can't be deleted, and unknown ids
   */
  public boolean delete(int id) {
    if (id == DEFAULT_EMULATOR_ID || !getIds().contains(id)) {
      return false;
    }
    Map<String, String> values = new LinkedHashMap<>();
    for (String key : store.getProperties().stringPropertyNames()) {
      if (key.startsWith(key(id, ""))) {
        values.put(key, null);
      }
    }
    // also for emulators that have been added to the file by hand
    values.put(LAST_ID, String.valueOf(nextId() - 1));
    store.update(values);
    return true;
  }

  public int nextId() {
    return Math.max(getIds().last(), store.getInt(LAST_ID)) + 1;
  }

  private TreeSet<Integer> getIds() {
    TreeSet<Integer> ids = new TreeSet<>();
    ids.add(DEFAULT_EMULATOR_ID);
    for (String key : store.getProperties().stringPropertyNames()) {
      Matcher matcher = ADDITIONAL_KEY.matcher(key);
      if (matcher.matches() && Integer.parseInt(matcher.group(1)) > DEFAULT_EMULATOR_ID) {
        ids.add(Integer.parseInt(matcher.group(1)));
      }
    }
    return ids;
  }

  @Nullable
  private String get(int id, String name) {
    return StringUtils.trimToNull(store.get(key(id, name)));
  }

  private static String key(int id, String name) {
    return id == DEFAULT_EMULATOR_ID ? PREFIX + name : PREFIX + id + "." + name;
  }

  private static String suffix(String key) {
    return key.substring(PREFIX.length());
  }
}
