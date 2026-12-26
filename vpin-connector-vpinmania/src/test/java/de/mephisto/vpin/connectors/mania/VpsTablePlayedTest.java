package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.connectors.mania.model.ManiaVpsTable;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class VpsTablePlayedTest extends AbstractManiaClientTest {

  private static final String VPS_TABLE_ID = "XXX";
  private static final String VPS_VERSION_ID = "YYY";

  @Test
  public void testPlayed() throws Exception {
    Cabinet testCabinet = createTestCabinet();
    Account testAccount = getTestAccount();

    VPinManiaClient client = getClient();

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

    // Only editors and administrators may delete the played count
    assertThrows(ResponseStatusException.class, () -> client.getVpsTableClient().deletePlayedCount(VPS_TABLE_ID, VPS_VERSION_ID));
  }
}
