package de.mephisto.vpin.restclient.emulators;

import de.mephisto.vpin.restclient.games.ValidationStateFactory;
import de.mephisto.vpin.restclient.validation.GameEmulatorValidationCode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class GameEmulatorRepresentationTest {

  @Test
  public void installationMissing_onlyForMissingInstallationFolder() {
    GameEmulatorRepresentation emulator = new GameEmulatorRepresentation();
    assertFalse(emulator.isInstallationMissing());

    // a new side by side installation has no tables yet
    emulator.setValidationStates(List.of(ValidationStateFactory.create(GameEmulatorValidationCode.CODE_NO_GAMES_FOUND)));
    assertFalse(emulator.isInstallationMissing());

    emulator.setValidationStates(List.of(ValidationStateFactory.create(GameEmulatorValidationCode.CODE_NO_INSTALLATION_DIRECTORY)));
    assertTrue(emulator.isInstallationMissing());
  }
}
