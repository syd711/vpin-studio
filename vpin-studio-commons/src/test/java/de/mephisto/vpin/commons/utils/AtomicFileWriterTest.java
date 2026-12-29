package de.mephisto.vpin.commons.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

public class AtomicFileWriterTest {

  @Test
  public void testReplace(@TempDir Path folder) throws Exception {
    Path target = Files.writeString(folder.resolve("table.ini"), "old");
    Path tmp = Files.writeString(folder.resolve("table.ini.tmp"), "new");
    AtomicFileWriter.replace(tmp.toFile(), target.toFile());
    assertEquals("new", Files.readString(target));
    assertFalse(Files.exists(tmp));
  }

  /**
   * A FileInputStream does not allow others to move or delete the file on Windows, like a virus scanner.
   */
  @Test
  public void testTemporaryFileOpened(@TempDir Path folder) throws Exception {
    Path target = Files.writeString(folder.resolve("table.ini"), "old");
    Path tmp = Files.writeString(folder.resolve("table.ini.tmp"), "new");
    try (InputStream in = new FileInputStream(tmp.toFile())) {
      AtomicFileWriter.replace(tmp.toFile(), target.toFile());
    }
    assertEquals("new", Files.readString(target));
  }

  @Test
  public void testTargetOpened(@TempDir Path folder) throws Exception {
    Path target = Files.writeString(folder.resolve("table.ini"), "old");
    try (InputStream in = new FileInputStream(target.toFile())) {
      AtomicFileWriter.write(target.toFile(), "new".getBytes(StandardCharsets.UTF_8));
    }
    assertEquals("new", Files.readString(target));
    try (var files = Files.list(folder)) {
      assertEquals(1, files.count());
    }
  }
}
