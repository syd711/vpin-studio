package de.mephisto.vpin.connectors.vps;

import de.mephisto.vpin.connectors.vps.model.VpsTable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class VpsTableDisplayNameTest {

  @Test
  public void testDisplayName() {
    assertEquals("Twister (Sega 1996)", displayName("Sega", 1996));
    assertEquals("Twister (Sega)", displayName("Sega", 0));
    assertEquals("Twister (1996)", displayName(null, 1996));
    assertEquals("Twister", displayName(null, 0));
  }

  private static String displayName(String manufacturer, int year) {
    VpsTable table = new VpsTable();
    table.setName("Twister");
    table.setManufacturer(manufacturer);
    table.setYear(year);
    return table.getDisplayName();
  }
}
