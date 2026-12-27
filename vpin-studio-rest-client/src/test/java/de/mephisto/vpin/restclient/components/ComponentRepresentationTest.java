package de.mephisto.vpin.restclient.components;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ComponentRepresentationTest {

  @Test
  void isVersionDiff_vpinmame_ignoresNewerBuilds() {
    assertTrue(isVersionDiff("v3.6.0-1227-ecd032e"));
    assertTrue(isVersionDiff("3.3b"));
    assertFalse(isVersionDiff("v3.7.0-1262-22e78fd"));
    assertFalse(isVersionDiff("v3.7.0-1300-abcdef0"));
  }

  @Test
  void isVersionDiff_freezy_ignoresNewerVersions() {
    assertFalse(isVersionDiff(ComponentType.freezy, "v2.5.1-CORE-r9", "v2.5.0"));
    assertFalse(isVersionDiff(ComponentType.freezy, "v2.5.0", "v2.5.0"));
    assertTrue(isVersionDiff(ComponentType.freezy, "v2.5.1-CORE-r9", "v3.0.0"));
    assertTrue(isVersionDiff(ComponentType.freezy, "v2.2.0-BETA2", "v2.2.0"));
  }

  private static boolean isVersionDiff(String installed) {
    return isVersionDiff(ComponentType.vpinmame, installed, "v3.7.0-1262-22e78fd");
  }

  private static boolean isVersionDiff(ComponentType type, String installed, String latest) {
    ComponentRepresentation component = new ComponentRepresentation();
    component.setType(type);
    component.setInstalledVersion(installed);
    component.setLatestReleaseVersion(latest);
    return component.isVersionDiff();
  }
}
