package de.mephisto.vpin.commons.utils.localsettings;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import de.mephisto.vpin.commons.utils.AtomicFileWriter;
import de.mephisto.vpin.commons.utils.Updater;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;

abstract public class LocalJsonSettings {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public final static ObjectMapper objectMapper;

  File settingsFile;

  static {
    objectMapper = JsonMapper.builder()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
        .build();
  }


  public static <T extends LocalJsonSettings> T load(String configName, Class<T> configClazz) {
    return load(getConfigFile(configName), configClazz);
  }

  /**
   * An unreadable file must not prevent the start of the Studio: the defaults are used and replace it on the next save.
   */
  static <T extends LocalJsonSettings> T load(File file, Class<T> configClazz) {
    T settings = null;
    if (file.exists()) {
      try {
        settings = objectMapper.readValue(Files.readAllBytes(file.toPath()), configClazz);
      }
      catch (Exception e) {
        LOG.error("Failed to read {}, using the defaults: {}", file.getAbsolutePath(), e.getMessage());
      }
    }

    if (settings == null) {
      try {
        settings = configClazz.getDeclaredConstructor().newInstance();
      }
      catch (ReflectiveOperationException e) {
        throw new IllegalStateException("Failed to create " + configClazz.getName(), e);
      }
    }
    settings.settingsFile = file;
    return settings;
  }

  private static File getConfigFile(String configName) {
    String settingsFileName = configName + ".json";
    File basePath = Updater.getWriteableBaseFolder();
    File parent = new File(basePath, "config/");
    if (!parent.exists()) {
      parent.mkdirs();
    }

    return new File(parent, settingsFileName);
  }

  public synchronized void save() {
    try {
      AtomicFileWriter.write(settingsFile, objectMapper.writeValueAsBytes(this));
    }
    catch (Exception e) {
      LOG.error("Failed to write {}: {}", settingsFile.getName(), e.getMessage(), e);
    }
  }
}
