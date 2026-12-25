package de.mephisto.vpin.ui.dropins;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DropInFilesTest {

  @TempDir
  Path folder;

  @Test
  void scanSkipsUnfinishedFiles() throws IOException {
    file("table.vpx", "x", 60_000);
    file("sub/rom.zip", "x", 60_000);
    file("empty.zip", "", 60_000);
    for (String name : List.of("a.zip.part", "b.zip.crdownload", "c.zip.opdownload", "d.partial", "e.tmp")) {
      file(name, "x", 60_000);
    }

    DropInFiles.Scan scan = DropInFiles.scan(folder.toFile());
    assertEquals(List.of("rom.zip", "table.vpx"), scan.files().stream().map(File::getName).sorted().toList());
    assertFalse(scan.pending());
  }

  @Test
  void scanReportsFilesThatAreStillWritten() throws IOException {
    file("copying.zip", "x", 0);

    DropInFiles.Scan scan = DropInFiles.scan(folder.toFile());
    assertTrue(scan.files().isEmpty());
    assertTrue(scan.pending());
  }

  @Test
  void scanOfMissingFolderIsEmpty() {
    assertTrue(DropInFiles.scan(folder.resolve("missing").toFile()).files().isEmpty());
  }

  @Test
  void moveReplacesTarget() throws IOException {
    File source = file("a/table.vpx", "new", 60_000);
    File target = file("b/table.vpx", "old", 60_000);

    DropInFiles.move(source, target);
    assertFalse(source.exists());
    assertEquals("new", Files.readString(target.toPath()));
  }

  @Test
  void moveToAnotherDriveReplacesTarget() throws IOException {
    File source = file("a/table.vpx", "new", 60_000);
    File target = file("b/table.vpx", "old", 60_000);

    DropInFiles.moveByCopy(source, target);
    assertFalse(source.exists());
    assertEquals("new", Files.readString(target.toPath()));
    assertEquals(1, target.getParentFile().list().length);
  }

  @Test
  void moveToItselfKeepsTheFile() throws IOException {
    File source = file("table.vpx", "x", 60_000);

    DropInFiles.move(source, new File(folder.toFile(), "sub/../table.vpx"));
    DropInFiles.move(source, source);
    assertEquals("x", Files.readString(source.toPath()));
  }

  @Test
  void failedMoveKeepsTheTarget() throws IOException {
    File target = file("b/table.vpx", "old", 60_000);

    File missing = new File(folder.toFile(), "missing.vpx");
    assertThrows(IOException.class, () -> DropInFiles.move(missing, target));
    assertThrows(IOException.class, () -> DropInFiles.moveByCopy(missing, target));
    assertEquals("old", Files.readString(target.toPath()));
    assertEquals(1, target.getParentFile().list().length);
  }

  private File file(String name, String content, long ageMs) throws IOException {
    Path path = folder.resolve(name);
    Files.createDirectories(path.getParent());
    File file = Files.writeString(path, content).toFile();
    assertTrue(file.setLastModified(System.currentTimeMillis() - ageMs));
    return file;
  }
}
