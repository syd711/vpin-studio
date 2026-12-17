package de.mephisto.vpin.server.directb2s;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The B2S servers only check the header of a .res file for "#V2"
 */
public class ScreenResVersionTest {

  @Test
  void b2sProServerUsesV2Format() {
    assertEquals("# V2.0.0", BackglassService.toScreenResVersion("3.0.18.0"));
    assertEquals("# V2.0.0", BackglassService.toScreenResVersion(null));
  }

  @Test
  void standardServerVersionIsKept() {
    assertEquals("# V2.1.6.0", BackglassService.toScreenResVersion("2.1.6.0"));
    assertEquals("# V1.3.1.1", BackglassService.toScreenResVersion("1.3.1.1"));
  }
}
