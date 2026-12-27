package de.mephisto.vpin.commons;

import de.mephisto.vpin.commons.SdlLinuxDisplays.SdlDisplay;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SdlLinuxDisplaysTest {

  @Test
  void parse_ignoresOtherOutput() {
    String output = "WARNING: something\nSDL_ERROR\tnot found\nSDL_DRIVER\tx11\nSDL_DISPLAY\t0\t0\tDELL U2720Q 27\"\nSDL_DISPLAY\t-1920\t0\tBenQ\n";
    assertEquals(List.of(new SdlDisplay(0, 0, "DELL U2720Q 27\""), new SdlDisplay(-1920, 0, "BenQ")), SdlLinuxDisplays.parse(output));
  }

  @Test
  void parse_driverWithoutDisplay_isIgnored() {
    assertTrue(SdlLinuxDisplays.parse("SDL_DRIVER\toffscreen\nSDL_DISPLAY\t0\t0\tOffscreen\n").isEmpty());
  }

  @Test
  void assign_byPosition() {
    List<MonitorInfo> monitors = List.of(monitor(2, -1920, 0, 1), monitor(1, 0, 0, 1), monitor(3, 3840, 0, 1));
    SdlLinuxDisplays.assign(monitors, List.of(new SdlDisplay(0, 0, "Main"), new SdlDisplay(-1920, 0, "Left")));

    assertEquals("Left [-1920, 0]", monitors.get(0).getVpxDisplayId());
    assertEquals("Main [0, 0]", monitors.get(1).getVpxDisplayId());
    assertNull(monitors.get(2).getVpxDisplayId());
  }

  @Test
  void assign_byScaledPosition() {
    List<MonitorInfo> monitors = List.of(monitor(1, 0, 0, 2), monitor(2, 1920, 0, 2));
    SdlLinuxDisplays.assign(monitors, List.of(new SdlDisplay(0, 0, "Main"), new SdlDisplay(3840, 0, "Right")));

    assertEquals("Right [3840, 0]", monitors.get(1).getVpxDisplayId());
  }

  @Test
  void assign_waylandPositions_byArrangement() {
    // the main display is scaled by 150%
    List<MonitorInfo> monitors = List.of(monitor(1, 0, 0, 1), monitor(3, 3840, 0, 1), monitor(2, 5760, 0, 1));
    SdlLinuxDisplays.assign(monitors, List.of(new SdlDisplay(4480, 0, "Right"), new SdlDisplay(0, 0, "Main"), new SdlDisplay(2560, 0, "Middle")));

    assertEquals("Main [0, 0]", monitors.get(0).getVpxDisplayId());
    assertEquals("Middle [2560, 0]", monitors.get(1).getVpxDisplayId());
    assertEquals("Right [4480, 0]", monitors.get(2).getVpxDisplayId());
  }

  @Test
  void assign_otherArrangement_isNotGuessed() {
    List<MonitorInfo> monitors = List.of(monitor(1, 0, 0, 1), monitor(2, 3840, 0, 1));
    SdlLinuxDisplays.assign(monitors, List.of(new SdlDisplay(0, 0, "Main"), new SdlDisplay(0, 1440, "Below")));

    assertEquals("Main [0, 0]", monitors.get(0).getVpxDisplayId());
    assertNull(monitors.get(1).getVpxDisplayId());
  }

  @Test
  void findLibraries_vpxBeforeSystem(@TempDir File folder) throws IOException {
    File library = new File(folder, "libSDL3.so.0");
    assertTrue(library.createNewFile());
    assertTrue(new File(folder, "libSDL3_ttf.so").createNewFile());

    assertEquals(List.of(library.getAbsolutePath(), "libSDL3.so.0"), SdlLinuxDisplays.findLibraries(List.of(new File(folder, "missing"), folder)));
  }

  private static MonitorInfo monitor(int id, double x, double y, double scaling) {
    MonitorInfo m = new MonitorInfo();
    m.setId(id);
    m.setX(x);
    m.setY(y);
    m.setScaling(scaling);
    return m;
  }
}
