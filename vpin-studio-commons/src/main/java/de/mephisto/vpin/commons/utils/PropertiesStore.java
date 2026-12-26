package de.mephisto.vpin.commons.utils;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.*;

public class PropertiesStore {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  protected final Properties properties = new SortedProperties();

  private File propertiesFile;

  public static PropertiesStore createInMemory() {
    return new PropertiesStore();
  }

  @NonNull
  public static PropertiesStore create(File file) {
    PropertiesStore store = new PropertiesStore();
    try {
      store.propertiesFile = file;
      if (store.propertiesFile.exists()) {
        try (FileInputStream fileInputStream = new FileInputStream(store.propertiesFile)) {
          store.properties.load(fileInputStream);
        }
      }
      else {
        LOG.warn("No properties file found " + file.getAbsolutePath());
      }
    } catch (Exception e) {
      LOG.error("Failed to load data store: " + e.getMessage(), e);
    }
    return store;
  }

  @NonNull
  public static PropertiesStore create(String folder, String name) {
    if (!name.endsWith(".properties")) {
      name = name + ".properties";
    }
    File file = new File(folder, name);
    return create(file);
  }

  public synchronized List<Object> getEntries() {
    return new ArrayList<>(this.properties.values());
  }

  /**
   * Replaces the in-memory values with the current content of the file, so that changes written by
   * other instances (or by hand) are not overwritten by the next save.
   */
  public synchronized void reload() {
    if (propertiesFile == null) {
      return;
    }
    properties.clear();
    if (!propertiesFile.exists()) {
      return;
    }
    try (FileInputStream fileInputStream = new FileInputStream(propertiesFile)) {
      properties.load(fileInputStream);
    } catch (IOException e) {
      LOG.error("Failed to reload " + propertiesFile.getAbsolutePath() + ": " + e.getMessage(), e);
    }
  }

  public synchronized boolean containsKey(String key) {
    return this.properties.containsKey(key);
  }

  public synchronized boolean containsNonEmptyKey(String key) {
    return containsKey(key) && !StringUtils.isEmpty(get(key));
  }

  public synchronized int getInt(String key, int defaultValue) {
    if (properties.containsKey(key)) {
      String value = properties.getProperty(key).trim();
      if (value.length() > 0) {
        try {
          return Integer.parseInt(value);
        }
        catch (NumberFormatException e) {
          LOG.warn("Ignored invalid number \"{}\" of \"{}\".", value, key);
        }
      }
    }
    else {
      set(key, defaultValue);
    }
    return defaultValue;
  }

  public synchronized boolean getBoolean(String key) {
    if (properties.containsKey(key)) {
      String value = properties.getProperty(key).trim();
      if (value.length() > 0) {
        return Boolean.parseBoolean(value);
      }
    }
    return false;
  }


  public synchronized int getInt(String key) {
    if (properties.containsKey(key)) {
      String value = properties.getProperty(key).trim();
      if (value.length() > 0) {
        try {
          return Integer.parseInt(value);
        }
        catch (NumberFormatException e) {
          LOG.warn("Ignored invalid number \"{}\" of \"{}\".", value, key);
        }
      }
    }
    return -1;
  }

  public synchronized float getFloat(String key) {
    if (properties.containsKey(key)) {
      String value = properties.getProperty(key).trim();
      if (value.length() > 0) {
        try {
          return Float.parseFloat(value);
        }
        catch (NumberFormatException e) {
          LOG.warn("Ignored invalid number \"{}\" of \"{}\".", value, key);
        }
      }
    }
    return -1f;
  }

  public synchronized String get(String key) {
    return properties.getProperty(key);
  }

  public synchronized String getString(String key) {
    return properties.getProperty(key);
  }

  public synchronized String getString(String key, String defaultValue) {
    if (properties.containsKey(key) && !StringUtils.isEmpty(properties.getProperty(key))) {
      return properties.getProperty(key);
    }
    else {
      if(defaultValue == null) {
        defaultValue = "";
      }
      set(key, defaultValue);
    }
    return defaultValue;
  }

  public synchronized void set(String key, int value) {
    this.set(key, String.valueOf(value));
  }

  public synchronized void set(Map<String, Object> values) {
    properties.putAll(values);
    save();
  }

  /**
   * @param value the new value, null removes the key
   */
  public synchronized void set(String key, @Nullable String value) {
    if (value == null) {
      remove(key);
      return;
    }
    properties.setProperty(key, value);
    save();
  }

  public synchronized void removeValue(String value) {
    Object key = null;
    Set<Map.Entry<Object, Object>> entries = properties.entrySet();
    for (Map.Entry<Object, Object> entry : entries) {
      if (entry.getValue().equals(value)) {
        key = entry.getKey();
        break;
      }
    }

    if (key != null) {
      properties.remove(key);
      save();
    }
  }

  public synchronized void remove(String key) {
    properties.remove(key);
    save();
  }

  public synchronized void removeAll(List<String> keys) {
    // Remove each key
    for (String key : keys) {
      properties.remove(key);
    }
    save();
  }

  private synchronized void save() {
    try {
      if (propertiesFile != null) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        properties.store(out, null);
        AtomicFileWriter.write(propertiesFile, out.toByteArray());
      }
    } catch (Exception e) {
      LOG.error("Failed to store data store: " + e.getMessage(), e);
    }
  }

  public synchronized Properties getProperties() {
    return properties;
  }
}
