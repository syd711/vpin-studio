package de.mephisto.vpin.commons.utils;

import org.jspecify.annotations.NonNull;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs a main class of the application in a separate Java process, e.g. to use a native library that must not be able to
 * end the server with a crash.
 */
public final class JavaToolProcess {

  private JavaToolProcess() {
  }

  /**
   * @param tool a class with a main method, it must not use the logger, which would write into the log files of the server
   */
  @NonNull
  public static List<String> getCommand(@NonNull Class<?> tool, @NonNull List<String> args) {
    List<String> command = new ArrayList<>(List.of(new File(System.getProperty("java.home"), "bin/java").getPath(),
        "-Xmx64m", "-Djava.awt.headless=true", "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path")));
    String launcher = "org.springframework.boot.loader.launch.PropertiesLauncher";
    if (ClassLoader.getSystemResource(launcher.replace('.', '/') + ".class") != null) {
      // the classes are inside the jars of the server jar
      command.add("-Dloader.main=" + tool.getName());
      command.add(launcher);
    }
    else {
      command.add(tool.getName());
    }
    command.addAll(args);
    return command;
  }
}
