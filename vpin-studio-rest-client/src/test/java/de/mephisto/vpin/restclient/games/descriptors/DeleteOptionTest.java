package de.mephisto.vpin.restclient.games.descriptors;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DeleteOptionTest {

  @Test
  public void testVpxHasEverythingButBam() {
    for (DeleteOption option : DeleteOption.values()) {
      assertEquals(option != DeleteOption.BAM_CFG, option.isSupported(EmulatorType.VisualPinball), option.name());
    }
  }

  @Test
  public void testFuturePinball() {
    List<DeleteOption> supported = supported(EmulatorType.FuturePinball);
    assertEquals(List.of(DeleteOption.GAME_FILE, DeleteOption.DIRECTB2S, DeleteOption.PUP_PACK, DeleteOption.HIGHSCORES,
        DeleteOption.PINVOL, DeleteOption.BAM_CFG, DeleteOption.B2S_TABLE_SETTINGS, DeleteOption.FRONTEND), supported);
  }

  @Test
  public void testMameOnlyHasItsGameFile() {
    assertEquals(List.of(DeleteOption.GAME_FILE, DeleteOption.FRONTEND), supported(EmulatorType.MAME));
  }

  @Test
  public void testTablesWithoutFilesOnlyHaveTheFrontendEntry() {
    for (EmulatorType type : List.of(EmulatorType.ZenFX, EmulatorType.ZenFX2, EmulatorType.ZenFX3, EmulatorType.PinballM,
        EmulatorType.Zaccaria, EmulatorType.PinballArcade, EmulatorType.OTHER)) {
      assertEquals(List.of(DeleteOption.FRONTEND), supported(type), type.name());
    }
    assertEquals(List.of(DeleteOption.FRONTEND), supported(null));
  }

  @Test
  public void testIsEnabled() {
    DeleteDescriptor descriptor = new DeleteDescriptor();
    descriptor.setDeleteRom(true);
    assertTrue(descriptor.isEnabled(DeleteOption.ROM, EmulatorType.VisualPinball));
    assertFalse(descriptor.isEnabled(DeleteOption.ROM, EmulatorType.ZenFX3));

    DeleteOption.ROM.setSelected(descriptor, false);
    assertFalse(descriptor.isDeleteRom());
  }

  private static List<DeleteOption> supported(EmulatorType type) {
    return Arrays.stream(DeleteOption.values()).filter(o -> o.isSupported(type)).toList();
  }
}
