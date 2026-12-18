package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.connectors.mania.model.ManiaVpsTable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class VpsTablePlayedTest extends AbstractManiaClientTest {

  private static final String VPS_TABLE_ID = "XXX";
  private static final String VPS_VERSION_ID = "YYY";

  @Test
  public void testPlayed() throws Exception {
    Cabinet testCabinet = createTestCabinet();
    Account testAccount = getTestAccount();

    VPinManiaClient client = getClient();

    // Delete any existing played count
    client.getVpsTableClient().deletePlayedCount(VPS_TABLE_ID, VPS_VERSION_ID);

    // Update played count
    ManiaVpsTable maniaVpsTable = client.getVpsTableClient().updatePlayedCount(VPS_TABLE_ID, VPS_VERSION_ID);
    long playedCount = maniaVpsTable.getPlayedCount();
    assertNotNull(maniaVpsTable);

    // Update again
    maniaVpsTable = client.getVpsTableClient().updatePlayedCount(VPS_TABLE_ID, VPS_VERSION_ID);
    assertEquals( maniaVpsTable.getPlayedCount()  , playedCount + 1);
  }

  @Test
  public void testDeletePlayedCount() throws Exception {
    Cabinet testCabinet = createTestCabinet();
    Account testAccount = getTestAccount();

    VPinManiaClient client = getClient();

    // First, update played count to create data
    client.getVpsTableClient().updatePlayedCount(VPS_TABLE_ID, VPS_VERSION_ID);

    // Delete played count
    boolean deleted = client.getVpsTableClient().deletePlayedCount(VPS_TABLE_ID, VPS_VERSION_ID);
    assertTrue(deleted);

    // Update again - should start from 1
    ManiaVpsTable maniaVpsTable = client.getVpsTableClient().updatePlayedCount(VPS_TABLE_ID, VPS_VERSION_ID);
    assertTrue( maniaVpsTable.getPlayedCount() > 0);
  }
}
