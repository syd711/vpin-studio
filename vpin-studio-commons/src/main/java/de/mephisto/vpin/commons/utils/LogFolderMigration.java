package de.mephisto.vpin.commons.utils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Moves the log files that older versions wrote into the working directory into the logs folder.
 * <p>
 * Must run before the logging is initialized, i.e. from a static initializer that is placed before the Logger field
 * of the main class, so that logback has not opened the files in the logs folder yet. That's why this class must
 * not use a Logger itself, nor any class that has one (e.g. SystemInfo): the moved files are returned and logged
 * by the caller.
 */
public class LogFolderMigration {
  /** Folder of all log files, relative to the working directory, see the logback.xml files */
  public static final String LOGS_FOLDER = "./logs/";

  private static final List<String> moved = new ArrayList<>();

  /**
   * @param prefixes the name prefixes of the log files that belong to the calling process, e.g. "vpin-studio-server"
   */
  public static void migrate(String... prefixes) {
    try {
      File[] files = new File("./").listFiles((dir, name) -> name.endsWith(".log") && startsWithAny(name, prefixes));
      if (files == null || files.length == 0) {
        return;
      }

      File logsFolder = new File(LOGS_FOLDER);
      if (!logsFolder.exists() && !logsFolder.mkdirs()) {
        return;
      }

      for (File file : files) {
        File target = new File(logsFolder, file.getName());
        // the file of the logs folder is the current one, the old one remains in place
        if (target.exists()) {
          continue;
        }
        try {
          Files.move(file.toPath(), target.toPath());
          moved.add(file.getName());
        }
        catch (IOException e) {
          // e.g. locked by a process of an older version that is still running, the next start retries
        }
      }
    }
    catch (Exception e) {
      // never prevent the start because of the old log files
    }
  }

  /**
   * The names of the files that have been moved, to be logged once the logging is initialized.
   */
  public static List<String> getMoved() {
    return Collections.unmodifiableList(moved);
  }

  private static boolean startsWithAny(String name, String[] prefixes) {
    for (String prefix : prefixes) {
      if (name.startsWith(prefix)) {
        return true;
      }
    }
    return false;
  }
}
