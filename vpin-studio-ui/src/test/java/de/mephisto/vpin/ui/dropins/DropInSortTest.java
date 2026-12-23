package de.mephisto.vpin.ui.dropins;

import de.mephisto.vpin.ui.dropins.DropInSort.Field;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DropInSortTest {

  @TempDir
  Path folder;

  @Test
  void sortsByAllFields() throws IOException {
    List<File> files = List.of(file("b.vpx", 10, 3000), file("A.zip", 30, 1000), file("c.png", 20, 2000));

    assertEquals(List.of("A.zip", "b.vpx", "c.png"), names(new DropInSort(Field.NAME, true), files));
    assertEquals(List.of("c.png", "b.vpx", "A.zip"), names(new DropInSort(Field.NAME, false), files));
    assertEquals(List.of("A.zip", "c.png", "b.vpx"), names(new DropInSort(Field.DATE, true), files));
    assertEquals(List.of("b.vpx", "c.png", "A.zip"), names(DropInSort.DEFAULT, files));
    assertEquals(List.of("b.vpx", "c.png", "A.zip"), names(new DropInSort(Field.SIZE, true), files));
    assertEquals(List.of("A.zip", "c.png", "b.vpx"), names(new DropInSort(Field.SIZE, false), files));
  }

  @Test
  void selectFlipsTheActiveField() {
    assertEquals(new DropInSort(Field.DATE, true), DropInSort.DEFAULT.select(Field.DATE));
    assertEquals(new DropInSort(Field.NAME, true), DropInSort.DEFAULT.select(Field.NAME));
    assertEquals(new DropInSort(Field.SIZE, false), DropInSort.DEFAULT.select(Field.SIZE));
  }

  @Test
  void settingRoundTrip() {
    DropInSort sort = new DropInSort(Field.SIZE, true);
    assertEquals(sort, DropInSort.fromSetting(sort.toSetting()));
    assertEquals(DropInSort.DEFAULT, DropInSort.fromSetting(null));
    assertEquals(DropInSort.DEFAULT, DropInSort.fromSetting("bogus"));
  }

  private File file(String name, int size, long date) throws IOException {
    File file = Files.write(folder.resolve(name), new byte[size]).toFile();
    assertTrue(file.setLastModified(date));
    return file;
  }

  private static List<String> names(DropInSort sort, List<File> files) {
    return sort.sort(files).stream().map(File::getName).toList();
  }
}
