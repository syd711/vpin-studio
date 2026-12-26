package de.mephisto.vpin.commons.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class PropertiesStoreTest {

  @TempDir
  Path folder;

  @Test
  void nullRemovesTheKey() {
    File file = folder.resolve("a.properties").toFile();
    PropertiesStore store = PropertiesStore.create(file);
    store.set("a", "1");
    store.set("b", "2");
    store.set("a", (String) null);

    PropertiesStore reloaded = PropertiesStore.create(file);
    assertFalse(reloaded.containsKey("a"));
    assertEquals("2", reloaded.get("b"));
  }

  /**
   * Values that can't be stored used to leave an empty file.
   */
  @Test
  void failedSaveKeepsTheFile() {
    File file = folder.resolve("b.properties").toFile();
    PropertiesStore store = PropertiesStore.create(file);
    store.set("a", "1");
    try {
      store.set(Map.of("b", 2));
    }
    catch (ClassCastException e) {
      // only the file matters here
    }
    assertEquals("1", PropertiesStore.create(file).get("a"));
  }

  @Test
  void openFileIsStillWritten() throws Exception {
    File file = folder.resolve("c.properties").toFile();
    PropertiesStore store = PropertiesStore.create(file);
    store.set("a", "1");
    try (FileInputStream in = new FileInputStream(file)) {
      assertNotEquals(-1, in.read());
      store.set("a", "2");
    }
    assertEquals("2", PropertiesStore.create(file).get("a"));
    assertArrayEquals(new String[]{"c.properties"}, folder.toFile().list());
  }

  @Test
  void concurrentWrites() throws Exception {
    File file = folder.resolve("d.properties").toFile();
    PropertiesStore store = PropertiesStore.create(file);
    List<Thread> threads = new ArrayList<>();
    for (int t = 0; t < 4; t++) {
      int id = t;
      Thread thread = new Thread(() -> {
        for (int i = 0; i < 25; i++) {
          store.set(id + "." + i, i);
        }
      });
      threads.add(thread);
      thread.start();
    }
    for (Thread thread : threads) {
      thread.join();
    }
    assertEquals(100, PropertiesStore.create(file).getEntries().size());
  }
}
