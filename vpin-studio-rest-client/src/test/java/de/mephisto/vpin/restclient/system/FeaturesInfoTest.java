package de.mephisto.vpin.restclient.system;

import de.mephisto.vpin.restclient.components.ComponentType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FeaturesInfoTest {

  @Test
  public void testDisableWindowsOnlyFeatures() {
    FeaturesInfo features = new FeaturesInfo();
    features.disableWindowsOnlyFeatures(true);

    assertFalse(features.RECORDER);
    assertFalse(features.NVRAM_PARSING_USE_PINEMHI);
    assertFalse(features.DOF_TESTER_ENABLED);
    assertFalse(features.DMD_DEVICE_INI);
    assertFalse(features.HIGHSCORE_MONITORING);
    assertFalse(features.VPINMAME_OPTIONS);
    assertFalse(features.WINDOWS_COMPONENTS_ENABLED);
    assertFalse(features.ROM2ALTSOUND_ENABLED);
    assertTrue(features.VPMU_ENABLED);
    assertArrayEquals(new ComponentType[]{ComponentType.vpinball, ComponentType.vpmu}, ComponentType.getValues(features));

    // the pure java nvram parsers keep working on every platform
    assertTrue(features.NVRAM_PARSING_USE_JAVAMAPS);
    assertTrue(features.NVRAM_PARSING_USE_SUPERHAC);
    assertTrue(features.BACKUPS_ENABLED);
  }

  @Test
  public void testComponentsOfOtherSystems() {
    FeaturesInfo features = new FeaturesInfo();
    assertArrayEquals(ComponentType.getValues(), ComponentType.getValues(features));

    // VPMU has no package for macOS
    features.disableWindowsOnlyFeatures(false);
    assertArrayEquals(new ComponentType[]{ComponentType.vpinball}, ComponentType.getValues(features));
  }
}
