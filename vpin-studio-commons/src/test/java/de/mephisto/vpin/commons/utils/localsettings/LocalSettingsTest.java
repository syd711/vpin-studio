package de.mephisto.vpin.commons.utils.localsettings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class LocalSettingsTest {

  @TempDir
  Path folder;

  @Test
  void damagedFileIsReplacedByTheDefaults() throws Exception {
    for (String content : new String[]{"", "{\"columnOrder\": [\"a\"", "null", "\0\0\0"}) {
      File file = folder.resolve("table.json").toFile();
      Files.writeString(file.toPath(), content);

      BaseTableSettings settings = LocalJsonSettings.load(file, BaseTableSettings.class);
      assertNotNull(settings);
      assertTrue(settings.getColumnOrder().isEmpty());

      settings.setColumnOrder(List.of("a", "b"));
      settings.save();
      assertEquals(List.of("a", "b"), LocalJsonSettings.load(file, BaseTableSettings.class).getColumnOrder());
    }
  }

  @Test
  void windowLocations() {
    assertTrue(LocalUISettings.isValidLocation(0, 0));
    assertTrue(LocalUISettings.isValidLocation(-1920, 100));
    assertTrue(LocalUISettings.isValidLocation(100, -2160));
    // minimized with 100%, 125% and 300% scaling
    assertFalse(LocalUISettings.isValidLocation(-32000, -32000));
    assertFalse(LocalUISettings.isValidLocation(-25600, -25600));
    assertFalse(LocalUISettings.isValidLocation(-10666, -10666));
  }
}
