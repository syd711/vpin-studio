package de.mephisto.vpin.restclient.emulators;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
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

  @Test
  public void managedByComponentManager_onlyForVpxWithInstallation() {
    // the "All VPX Tables" entry has no installation folder
    GameEmulatorRepresentation emulator = new GameEmulatorRepresentation();
    emulator.setType(EmulatorType.VisualPinball);
    assertFalse(emulator.isManagedByComponentManager());

    emulator.setInstallationDirectory("C:/vPinball/VisualPinball");
    assertTrue(emulator.isManagedByComponentManager());

    emulator.setValidationStates(List.of(ValidationStateFactory.create(GameEmulatorValidationCode.CODE_NO_INSTALLATION_DIRECTORY)));
    assertFalse(emulator.isManagedByComponentManager());

    emulator.setValidationStates(List.of());
    emulator.setType(EmulatorType.VisualPinball9);
    assertFalse(emulator.isManagedByComponentManager());

    emulator.setType(EmulatorType.FuturePinball);
    assertFalse(emulator.isManagedByComponentManager());
  }
}
