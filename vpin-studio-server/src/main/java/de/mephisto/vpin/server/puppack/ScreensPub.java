package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.ScreenMode;
import org.jspecify.annotations.NonNull;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileReader;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ScreensPub {
  private final static Logger LOG = LoggerFactory.getLogger(ScreensPub.class);

  private final List<ScreenEntry> entries = new ArrayList<>();

  private final File screensPupFile;

  public ScreensPub(@NonNull File screensPupFile) {
    this.screensPupFile = screensPupFile;
      //Don't try to read unless it exists
      if (screensPupFile.exists()) {
          try (Reader in = new FileReader(screensPupFile)) {
            CSVFormat format = CSVFormat.RFC4180.builder().get(); // Use builder for modern API
            Iterable<CSVRecord> records = format.parse(in);
            Iterator<CSVRecord> iterator = records.iterator();
            if (iterator.hasNext()) { // Skip header
              iterator.next();
            }

            while (iterator.hasNext()) {
              CSVRecord record = iterator.next();
              ScreenEntry entry = new ScreenEntry(record);
              this.entries.add(entry);
            }

        } catch (Exception e) {
          //LOG.warn("Failed to load {}: {}", screensPupFile.getAbsolutePath(), e.getMessage());
        }
      }
  }

  public long length() {
    return screensPupFile.length();
  }

  public boolean exists() {
    return screensPupFile.exists();
  }

  @NonNull
  public ScreenMode getScreenMode(@NonNull VPinScreen screen) {
    int id = screen.getCode();
    for (ScreenEntry entry : this.entries) {
      if (entry.getScreenNum() == id) {
        ScreenMode screenMode = entry.getScreenMode();
        if(screenMode != null) {
          return screenMode;
        }
      }
    }
    return ScreenMode.off;
  }

  @NonNull
  public boolean isTransparent(@NonNull VPinScreen screen) {
    int id = screen.getCode();
    for (ScreenEntry entry : this.entries) {
      if (entry.getScreenNum() == id) {
        return entry.isTransparent();
      }
    }
    return false;
  }

  @NonNull
  public List<ScreenEntry> getEntries() {
    return entries;
  }

  /**
   * Screens that are positioned on each other in a loop with {@code CustomPos}, e.g. screen 5 on screen 2 and screen 2
   * on screen 5. The PUP plugin of VPX 10.9 refuses to position the screen that closes the loop
   * ("Screen x is not positioned on screen y"), so it is shown at the wrong place or not at all. A later line of a
   * screen replaces an earlier one, as in the plugin.
   *
   * @return the screen numbers of the first loop, the first one repeated at the end, empty if there is none
   */
  @NonNull
  public List<Integer> findCustomPosLoop() {
    Map<Integer, Integer> sources = new LinkedHashMap<>();
    for (ScreenEntry entry : entries) {
      if (entry.getScreenNum() >= 0) {
        sources.put(entry.getScreenNum(), entry.getCustomPosSource());
      }
    }
    for (Integer start : sources.keySet()) {
      List<Integer> path = new ArrayList<>();
      Integer current = start;
      while (current != null && !path.contains(current)) {
        path.add(current);
        current = sources.get(current);
      }
      if (current != null) {
        List<Integer> loop = new ArrayList<>(path.subList(path.indexOf(current), path.size()));
        loop.add(current);
        return loop;
      }
    }
    return List.of();
  }
}
