package de.mephisto.vpin.commons.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class FolderMonitoringThreadTest {

  @TempDir
  Path folder;

  /**
   * Many changes at once end in an overflow event without a path, the monitor has to survive it.
   */
  @Test
  void monitorSurvivesOverflow() throws Exception {
    Set<File> notified = ConcurrentHashMap.newKeySet();
    FolderMonitoringThread monitor = new FolderMonitoringThread((f, file) -> {
      if (file != null) {
        notified.add(file);
      }
      try {
        // a slow listener lets the events pile up
        Thread.sleep(notified.size() < 3 ? 500 : 0);
      }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }, false, true);
    monitor.setFolder(folder.toFile());
    try {
      for (int i = 0; i < 3000; i++) {
        Files.writeString(folder.resolve("a table file with a longer name " + i + ".zip"), "x");
      }
      Thread.sleep(2000);

      File last = Files.writeString(folder.resolve("last.zip"), "x").toFile();
      long end = System.currentTimeMillis() + 15000;
      while (!notified.contains(last) && System.currentTimeMillis() < end) {
        Thread.sleep(50);
      }
      assertTrue(notified.contains(last));
    }
    finally {
      monitor.stopMonitoring();
    }
  }

  /**
   * Only meaningful on Windows: the check of a temporary file must not block its owner from renaming it.
   */
  @Test
  void checkedFileCanBeRenamed() throws Exception {
    File temp = Files.writeString(folder.resolve("table (1).directb2s.tmp"), "x").toFile();
    File target = folder.resolve("table.directb2s").toFile();
    try (FileChannel channel = FolderMonitoringThread.openShared(temp)) {
      assertTrue(channel.isOpen());
      assertTrue(temp.renameTo(target));
    }
    assertTrue(target.exists());
  }

  @Test
  void monitorSurvivesFailingListener()throws Exception {
    Set<File> notified = ConcurrentHashMap.newKeySet();
    FolderMonitoringThread monitor = new FolderMonitoringThread((f, file) -> {
      if (file != null) {
        notified.add(file);
      }
      throw new IllegalStateException("listener failed");
    }, false, false);
    monitor.setFolder(folder.toFile());
    try {
      for (String name : new String[]{"first.zip", "second.zip"}) {
        File file = Files.writeString(folder.resolve(name), "x").toFile();
        long end = System.currentTimeMillis() + 15000;
        while (!notified.contains(file) && System.currentTimeMillis() < end) {
          Thread.sleep(50);
        }
        assertTrue(notified.contains(file), name);
      }
    }
    finally {
      monitor.stopMonitoring();
    }
  }
}
