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

  private static boolean isVersionDiff(String installed) {
    ComponentRepresentation component = new ComponentRepresentation();
    component.setType(ComponentType.vpinmame);
    component.setInstalledVersion(installed);
    component.setLatestReleaseVersion("v3.7.0-1262-22e78fd");
    return component.isVersionDiff();
  }
}
