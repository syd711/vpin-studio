package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.ManiaVpsTableData;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class VpsTableDataTest extends AbstractManiaClientTest {

  @Test
  public void testVpsTableData() throws Exception {
    createTestCabinet();

    VPinManiaClient client = getClient();

    // First submit a table to ensure data exists
    client.getVpsTableClient().submit("kGBkVb-v", "test-version");

    ManiaVpsTableData vpsTableData = client.getVpsTableClient().getVpsTableData("kGBkVb-v");
    assertNotNull(vpsTableData);
    assertNotNull(vpsTableData.getTables());
    assertFalse(vpsTableData.getTables().isEmpty());
  }
}
