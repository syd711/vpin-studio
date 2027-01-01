package de.mephisto.vpin.server.vpx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxInputSettingsTest {
  @TempDir
  File folder;

  private File ini(String name, String content, long modified) throws IOException {
    File file = new File(folder, name);
    Files.writeString(file.toPath(), content);
    assertThat(file.setLastModified(modified)).isTrue();
    return file;
  }

  @Test
  void findNewer_onlyInputSettings() throws IOException {
    File used = ini("used.ini", "[Input]\nMapping.Plunger0.Position = J;517;P\nDevice.Joy.Element6 = 518;A;Axis #6\n[Player]\nDayNight = 40\n", 1_000_000);
    File unused = ini("unused.ini", "[Input]\nMapping.Plunger0.Position = J;514;P\nMapping.Empty =\nDevice.Joy.Element6 = 518;A;Axis #7\n"
        + "[Player]\nDayNight = 10\nLockbarWidth = 70.0\n", 2_000_000);

    VpxInputSettings.Difference difference = VpxInputSettings.findNewer(unused, used);
    assertThat(difference).isNotNull();
    assertThat(difference.values()).isEqualTo(Map.of("Input", Map.of("Mapping.Plunger0.Position", "J;514;P"), "Player", Map.of("LockbarWidth", "70.0")));
    assertThat(difference.count()).isEqualTo(2);

    //the one of the frontend has been changed later
    assertThat(used.setLastModified(3_000_000)).isTrue();
    assertThat(VpxInputSettings.findNewer(unused, used)).isNull();
    assertThat(VpxInputSettings.findNewer(used, used)).isNull();
  }
}
