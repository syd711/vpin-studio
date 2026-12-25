package de.mephisto.vpin.server.inputs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PauseMenuAvailabilityTest {

  @Test
  void overlayIsShownInTheFrontendOfVpx() {
    assertFalse(InputEventService.isPauseMenuAvailable(true, false, () -> true));
    assertTrue(InputEventService.isPauseMenuAvailable(true, true, () -> true));
    assertTrue(InputEventService.isPauseMenuAvailable(true, false, () -> false));
    assertFalse(InputEventService.isPauseMenuAvailable(false, true, () -> false));
  }
}
