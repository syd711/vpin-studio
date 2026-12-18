package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.ManiaVpsTable;
import de.mephisto.vpin.connectors.mania.model.PagedVpsTables;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class VpsTableTest extends AbstractManiaClientTest {

  private static final String VPS_TABLE_ID = "XXX";
  private static final String VPS_VERSION_ID = "YYY";

  @Test
  public void testVpsTables() throws Exception {
    createTestCabinet();
    VPinManiaClient client = getClient();

    ManiaVpsTable submit = client.getVpsTableClient().submit(VPS_TABLE_ID, VPS_VERSION_ID);
    assertNotNull(submit);

    long scored1 = submit.getScored();
    assertTrue(scored1 > 0);

    submit = client.getVpsTableClient().submit(VPS_TABLE_ID, VPS_VERSION_ID);
    assertNotNull(submit);

    long scored2 = submit.getScored();
    assertTrue(scored2 > scored1);

    ManiaVpsTable vpsTable = client.getVpsTableClient().getVpsTable(VPS_TABLE_ID, VPS_VERSION_ID);
    assertNotNull(vpsTable);

    List<ManiaVpsTable> vpsTables = client.getVpsTableClient().getVpsTables();
    assertFalse(vpsTables.isEmpty());
  }

  @Test
  public void testGetTableIds() throws Exception {
    createTestCabinet();
    VPinManiaClient client = getClient();

    // Submit a table first to ensure there's data
    client.getVpsTableClient().submit(VPS_TABLE_ID, VPS_VERSION_ID);

    List<String> tableIds = client.getVpsTableClient().getTableIds();
    assertNotNull(tableIds);
    assertFalse(tableIds.isEmpty());
  }

  @Test
  public void testGetVpsTablesPaginated() throws Exception {
    createTestCabinet();
    VPinManiaClient client = getClient();

    // Submit a table first to ensure there's data
    client.getVpsTableClient().submit(VPS_TABLE_ID, VPS_VERSION_ID);

    // Test pagination with different ordering
    PagedVpsTables byScored = client.getVpsTableClient().getVpsTables(0, 10, "desc", "0");
    assertNotNull(byScored);
    assertNotNull(byScored.getTables());

    PagedVpsTables byPlayed = client.getVpsTableClient().getVpsTables(0, 10, "desc", "1");
    assertNotNull(byPlayed);

    PagedVpsTables byRating = client.getVpsTableClient().getVpsTables(0, 10, "desc", "2");
    assertNotNull(byRating);

    // Test ascending order
    PagedVpsTables ascending = client.getVpsTableClient().getVpsTables(0, 10, "asc", "0");
    assertNotNull(ascending);
  }

  @Test
  public void testGetVpsTablesWithFilter() throws Exception {
    createTestCabinet();
    VPinManiaClient client = getClient();

    // Submit a table first
    client.getVpsTableClient().submit(VPS_TABLE_ID, VPS_VERSION_ID);

    // Test with installed filter
    PagedVpsTables filtered = client.getVpsTableClient().getVpsTables(
        0, 10, "desc", "0", true, getCabinet1().getId());
    assertNotNull(filtered);
  }

//  @Test
//  public void testSynchronize() throws Exception {
//    createTestCabinet();
//    VPinManiaClient client = getClient();
//
//    // Synchronize should not throw (may return cached result if <59 min since last sync)
//    var result = client.getVpsTableClient().synchronize();
//    assertNotNull(result);
//  }
}
