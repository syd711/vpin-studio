package de.mephisto.vpin.commons;

import de.mephisto.vpin.restclient.system.MonitorInfo;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The display ids of VPX 10.9 on Linux. The names depend on the video driver SDL selects (X11 or Wayland), so they are read
 * with the SDL library of VPX itself.
 * <p>
 * This is done in a separate process: SDL replaces the X11 error handler AWT and JavaFX depend on, and a crash of the
 * library or the graphics driver must not end the server.
 */
final class SdlLinuxDisplays {
  private final static Logger LOG = LoggerFactory.getLogger(SdlLinuxDisplays.class);

  private static final String LIBRARY = "libSDL3.so";
  private static final long TIMEOUT_SECONDS = 10;
  /** starting the process takes a moment and the monitors are refreshed often, so an unchanged setup is not read again */
  private static final long CACHE_NANOS = TimeUnit.MINUTES.toNanos(5);

  /** @param x the logical position, on Wayland it may differ from the one of AWT */
  record SdlDisplay(int x, int y, @NonNull String name) {
    @NonNull
    String getVpxDisplayId() {
      return name + " [" + x + ", " + y + "]";
    }
  }

  private static String cacheKey;
  private static long cacheTime;
  private static List<SdlDisplay> cache = List.of();

  private SdlLinuxDisplays() {
  }

  /**
   * @param vpxFolders the VPX installations, the first ones are preferred
   */
  static synchronized void assignVpxDisplayIds(@NonNull List<MonitorInfo> monitors, @NonNull List<File> vpxFolders) {
    if (monitors.isEmpty()) {
      return;
    }
    List<String> libraries = findLibraries(vpxFolders);
    StringBuilder key = new StringBuilder(libraries.toString());
    monitors.forEach(m -> key.append('|').append(m.getX()).append(',').append(m.getY()).append(',').append(m.getWidth()).append(',').append(m.getHeight()));
    if (!key.toString().equals(cacheKey) || System.nanoTime() - cacheTime > CACHE_NANOS) {
      cache = read(libraries);
      cacheKey = key.toString();
      cacheTime = System.nanoTime();
    }
    assign(monitors, cache);
  }

  /**
   * @return the libraries next to the VPX executables and the one of the system, which is used by some distributions
   */
  @NonNull
  static List<String> findLibraries(@NonNull List<File> vpxFolders) {
    List<String> result = new ArrayList<>();
    for (File folder : vpxFolders) {
      // libSDL3.so, libSDL3.so.0 and libSDL3.so.0.x.y are the same file, but the links may be missing
      File[] files = folder.listFiles((dir, name) -> name.equals(LIBRARY) || name.startsWith(LIBRARY + "."));
      if (files != null) {
        Arrays.stream(files).filter(File::isFile).map(File::getAbsolutePath).sorted().filter(f -> !result.contains(f)).findFirst().ifPresent(result::add);
      }
    }
    result.add(LIBRARY + ".0");
    return result;
  }

  @NonNull
  private static List<SdlDisplay> read(@NonNull List<String> libraries) {
    Process process = null;
    try {
      process = new ProcessBuilder(getCommand(libraries)).redirectErrorStream(true).start();
      process.getOutputStream().close();
      if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        LOG.warn("Reading the SDL displays timed out.");
        return List.of();
      }
      String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      List<SdlDisplay> displays = parse(output);
      if (displays.isEmpty()) {
        LOG.warn("The VPX names of the displays are unknown, exit code {}: {}", process.exitValue(), output.trim());
      }
      else {
        LOG.info("SDL displays: {}", output.trim().replace('\n', ';'));
      }
      return displays;
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (Exception e) {
      LOG.warn("Reading the SDL displays failed: {}", e.getMessage());
    }
    finally {
      if (process != null) {
        process.destroyForcibly();
      }
    }
    return List.of();
  }

  @NonNull
  private static List<String> getCommand(@NonNull List<String> libraries) {
    List<String> command = new ArrayList<>(List.of(new File(System.getProperty("java.home"), "bin/java").getPath(),
        "-Xmx64m", "-Djava.awt.headless=true", "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path")));
    String launcher = "org.springframework.boot.loader.launch.PropertiesLauncher";
    if (ClassLoader.getSystemResource(launcher.replace('.', '/') + ".class") != null) {
      // the classes are inside the jars of the server jar
      command.add("-Dloader.main=" + SdlDisplayTool.class.getName());
      command.add(launcher);
    }
    else {
      command.add(SdlDisplayTool.class.getName());
    }
    command.addAll(libraries);
    return command;
  }

  @NonNull
  static List<SdlDisplay> parse(@NonNull String output) {
    List<SdlDisplay> result = new ArrayList<>();
    for (String line : output.split("\n")) {
      String[] columns = line.split("\t", 4);
      if (columns[0].equals(SdlDisplayTool.DRIVER) && columns.length > 1 && (columns[1].equals("dummy") || columns[1].equals("offscreen"))) {
        return List.of();
      }
      if (columns[0].equals(SdlDisplayTool.DISPLAY) && columns.length == 4) {
        result.add(new SdlDisplay(Integer.parseInt(columns[1]), Integer.parseInt(columns[2]), columns[3]));
      }
    }
    return result;
  }

  static void assign(@NonNull List<MonitorInfo> monitors, @NonNull List<SdlDisplay> displays) {
    List<SdlDisplay> matches = monitors.stream().map(m -> findByPosition(m, displays)).toList();
    if (matches.contains(null)) {
      // Wayland: AWT runs in XWayland, where the positions of scaled displays are different
      List<SdlDisplay> arranged = findByArrangement(monitors, displays);
      if (arranged != null) {
        matches = arranged;
      }
    }
    for (int i = 0; i < monitors.size(); i++) {
      if (matches.get(i) != null) {
        monitors.get(i).setVpxDisplayId(matches.get(i).getVpxDisplayId());
      }
    }
  }

  @Nullable
  private static SdlDisplay findByPosition(@NonNull MonitorInfo monitor, @NonNull List<SdlDisplay> displays) {
    double scaling = monitor.getScaling() > 0 ? monitor.getScaling() : 1;
    for (double factor : new double[]{1, scaling}) {
      for (SdlDisplay display : displays) {
        if (Math.round(monitor.getX() * factor) == display.x() && Math.round(monitor.getY() * factor) == display.y()) {
          return display;
        }
      }
    }
    return null;
  }

  /**
   * @return the displays in the order of the monitors, null if they are not arranged the same way
   */
  @Nullable
  private static List<SdlDisplay> findByArrangement(@NonNull List<MonitorInfo> monitors, @NonNull List<SdlDisplay> displays) {
    if (monitors.size() != displays.size()) {
      return null;
    }
    List<MonitorInfo> sortedMonitors = monitors.stream().sorted(Comparator.comparingDouble(MonitorInfo::getX).thenComparingDouble(MonitorInfo::getY)).toList();
    List<SdlDisplay> sortedDisplays = displays.stream().sorted(Comparator.comparingInt(SdlDisplay::x).thenComparingInt(SdlDisplay::y)).toList();
    for (int i = 0; i < monitors.size(); i++) {
      for (int j = i + 1; j < monitors.size(); j++) {
        MonitorInfo m1 = sortedMonitors.get(i);
        MonitorInfo m2 = sortedMonitors.get(j);
        SdlDisplay d1 = sortedDisplays.get(i);
        SdlDisplay d2 = sortedDisplays.get(j);
        if (Math.signum(Double.compare(m1.getX(), m2.getX())) != Math.signum(Integer.compare(d1.x(), d2.x()))
            || Math.signum(Double.compare(m1.getY(), m2.getY())) != Math.signum(Integer.compare(d1.y(), d2.y()))) {
          return null;
        }
      }
    }
    // not by equals, MonitorInfo only compares the ids
    List<SdlDisplay> result = new ArrayList<>();
    for (MonitorInfo monitor : monitors) {
      for (int i = 0; i < sortedMonitors.size(); i++) {
        if (sortedMonitors.get(i) == monitor) {
          result.add(sortedDisplays.get(i));
        }
      }
    }
    return result;
  }
}
