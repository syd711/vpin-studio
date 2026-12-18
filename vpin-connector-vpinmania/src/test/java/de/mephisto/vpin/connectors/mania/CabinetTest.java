package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class CabinetTest extends AbstractManiaClientTest {

  @Test
  public void testModel() throws Exception {
    VPinManiaClient client = getClient();

    Cabinet newCabinet = createTestCabinet();
    assertNotNull(newCabinet);
    assertNotNull(newCabinet.getUuid());
    assertEquals("activeGame", newCabinet.getStatus().getActiveGame());

    newCabinet.getStatus().setActiveGame("activeGame2");
    newCabinet = client.getCabinetClient().update(newCabinet.getId(), newCabinet);
    assertEquals("activeGame2", newCabinet.getStatus().getActiveGame());

    List<String> search = client.getCabinetClient().search(newCabinet.getUuid());
    assertEquals(1, search.size());

    Account testAccount = getTestAccount();
    List<Account> accounts = client.getCabinetClient().getAccounts(newCabinet.getId(), newCabinet.getUuid());
    assertFalse(accounts.isEmpty());

    // Test get accounts without uuid
    List<Account> ownAccounts = client.getCabinetClient().getAccounts(newCabinet.getId());
    assertFalse(ownAccounts.isEmpty());
  }

  @Test
  public void testGetCabinet() throws Exception {
    VPinManiaClient client = getClient();
    Cabinet created = createTestCabinet();

    // Get by ID
    Cabinet fetched = client.getCabinetClient().getCabinet(created.getId());
    assertNotNull(fetched);
    assertEquals(created.getId(), fetched.getId());
    assertEquals(created.getUuid(), fetched.getUuid());

    // Get by UUID string
    Cabinet fetchedByUuid = client.getCabinetClient().getCabinet(created.getUuid());
    assertNotNull(fetchedByUuid);
    assertEquals(created.getId(), fetchedByUuid.getId());

    // Test non-existent cabinet returns null
    Cabinet notFound = client.getCabinetClient().getCabinet("non-existent-uuid");
    assertNull(notFound);
  }
}
