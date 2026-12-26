package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.ui.components.TabVpxController.VpxTarget;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class TabVpxControllerTest {

  @Test
  void defaultTargetPrefersVpx109() {
    VpxTarget folder = new VpxTarget(null, "C:\\vpx");
    VpxTarget vpx108 = target("C:\\vpx108", "10.8.1.5436");
    VpxTarget vpx109 = target("C:\\vpx109", "10.9.0.7468");
    VpxTarget other109 = target("C:\\other109", "10.9.0.7000");

    assertSame(vpx109, TabVpxController.getDefaultTarget(List.of(vpx108, vpx109), "C:\\vpx108"));
    assertSame(vpx109, TabVpxController.getDefaultTarget(List.of(folder, vpx109), "C:\\vpx"));
    assertSame(other109, TabVpxController.getDefaultTarget(List.of(vpx109, other109), "C:/other109/"));
  }

  @Test
  void defaultTargetWithoutVpx109() {
    VpxTarget first = target("C:\\first", "10.8.0.1");
    VpxTarget second = target("C:\\second", null);

    assertSame(second, TabVpxController.getDefaultTarget(List.of(first, second), "C:\\second"));
    assertSame(first, TabVpxController.getDefaultTarget(List.of(first, second), null));
    assertNull(TabVpxController.getDefaultTarget(List.of(), "C:\\vpx"));
  }

  private static VpxTarget target(String folder, String version) {
    GameEmulatorRepresentation emulator = new GameEmulatorRepresentation();
    emulator.setEmulatorVersion(version);
    return new VpxTarget(emulator, folder);
  }
}
