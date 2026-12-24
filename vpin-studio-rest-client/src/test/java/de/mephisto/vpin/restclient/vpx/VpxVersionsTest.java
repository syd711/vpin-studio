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

  private record Release(String tag, boolean preRelease) {
  }

  private static String latest(String installed, Release... releases) {
    Release release = VpxVersions.getLatestRelease(installed, java.util.List.of(releases), Release::tag, Release::preRelease);
    return release != null ? release.tag() : null;
  }

  @Test
  void compare_includesTheBuildNumber() {
    assertEquals(0, VpxVersions.compare("10.9.0.7468", "v10.9.0-7468-24fe1d6c7"));
    assertEquals(-1, VpxVersions.compare("v10.9.0-7468-24fe1d6c7", "v10.9.0-7477-001ea6b4f"));
    assertEquals(1, VpxVersions.compare("10.8.1.3788", "v10.8.0-2051-28dd6c3"));
    assertEquals(0, VpxVersions.compare("10.7.4", "10.7.4"));
    assertNull(VpxVersions.compare("?", "10.7.4"));
    assertNull(VpxVersions.compare(null, "10.7.4"));
  }

  @Test
  void getLatestRelease_offersPreReleasesToNewerInstallationsOnly() {
    Release rc3 = new Release("v10.9.0-7477-001ea6b4f", true);
    Release rc2 = new Release("v10.9.0-7468-24fe1d6c7", true);
    Release stable = new Release("v10.8.0-2051-28dd6c3", false);

    assertEquals(stable.tag(), latest("10.8.0.2051", rc3, rc2, stable));
    assertEquals(stable.tag(), latest("10.8.0.2060", rc3, rc2, stable));
    assertEquals(stable.tag(), latest("10.7.4", rc3, rc2, stable));
    assertEquals(stable.tag(), latest(null, rc3, rc2, stable));
    assertEquals(rc3.tag(), latest("10.9.0.7468", rc3, rc2, stable));
    assertEquals(rc3.tag(), latest("10.8.0.2051", rc3, rc2));
    assertNull(latest("10.8.0.2051"));
  }
}
