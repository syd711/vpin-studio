package de.mephisto.vpin.restclient.vpx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class VpxVersionsTest {

  @Test
  void getMinorVersion_readsTagsAndFileVersions() {
    assertEquals("10.9", VpxVersions.getMinorVersion("v10.9.0-7468-24fe1d6c7"));
    assertEquals("10.7", VpxVersions.getMinorVersion("10.7.4"));
    assertEquals("10.8", VpxVersions.getMinorVersion("10.8.1.3788"));
    assertEquals("10.10", VpxVersions.getMinorVersion("v10.10"));
    assertNull(VpxVersions.getMinorVersion("?"));
    assertNull(VpxVersions.getMinorVersion("-"));
    assertNull(VpxVersions.getMinorVersion(""));
    assertNull(VpxVersions.getMinorVersion(null));
  }

  @Test
  void isMinorVersionChange_ignoresPatchAndUnknownVersions() {
    assertTrue(VpxVersions.isMinorVersionChange("10.8.1.3788", "v10.9.0-7468-24fe1d6c7"));
    assertFalse(VpxVersions.isMinorVersionChange("10.8.0.2051", "v10.8.1-3788-abc"));
    assertFalse(VpxVersions.isMinorVersionChange(null, "v10.9.0-7468-24fe1d6c7"));
    assertFalse(VpxVersions.isMinorVersionChange("?", "v10.9.0-7468-24fe1d6c7"));
  }
}
