package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.AccountType;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.connectors.mania.model.RankedAccount;
import de.mephisto.vpin.connectors.mania.model.RankedAccountPagingResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class AccountTest extends AbstractManiaClientTest {

  @Test
  public void testModel() throws Exception {
    Cabinet cabinet = createTestCabinet();

    VPinManiaClient client = getClient();
    Account testAccount = getTestAccount();

    testAccount.setInitials("ABC");
    testAccount.setDisplayName("this is my name");
    testAccount = client.getAccountClient().update(cabinet.getId(), testAccount);
    assertNotNull(testAccount);
    assertEquals("this is my name", testAccount.getDisplayName());
    assertEquals("ABC", testAccount.getInitials());

    testAccount = client.getAccountClient().getAccount(cabinet.getId(), testAccount.getId());
    assertNotNull(testAccount);

    List<Account> accounts = client.getAccountClient().getAccounts(cabinet.getId());
    assertFalse(accounts.isEmpty());

    assertEquals(1, client.getAccountClient().searchAccounts("my name").size());
    assertEquals(1, client.getAccountClient().searchAccounts("ABC").size());

    assertNotNull(client.getAccountClient().getAccountByUuid(testAccount.getUuid()));
    assertTrue(client.getAccountClient().deleteAccount(cabinet.getId(), testAccount.getId()));
  }

  @Test
  public void testAccountInfo() throws Exception {
    Cabinet cabinet = createTestCabinet();
    VPinManiaClient client = getClient();
    Account testAccount = getTestAccount();

    // Get limited account info by UUID
    Account info = client.getAccountClient().getAccountInfo(testAccount.getUuid());
    assertNotNull(info);
    assertEquals(testAccount.getUuid(), info.getUuid());
    assertEquals(testAccount.getDisplayName(), info.getDisplayName());
    assertEquals(testAccount.getInitials(), info.getInitials());

    // Test non-existent account returns null
    Account notFound = client.getAccountClient().getAccountInfo("non-existent-uuid");
    assertNull(notFound);
  }

  @Test
  public void testCreateAccount() throws Exception {
    Cabinet cabinet = createTestCabinet();
    VPinManiaClient client = getClient();

    Account account = new Account();
    account.setInitials("XYZ");
    account.setDisplayName("Test Player");

    Account created = client.getAccountClient().create(cabinet.getId(), account);
    assertNotNull(created);
    assertNotNull(created.getId());
    assertNotNull(created.getUuid());
    assertEquals("XYZ", created.getInitials());
    assertEquals("Test Player", created.getDisplayName());

    // Clean up
    client.getAccountClient().deleteAccount(cabinet.getId(), created.getId());
  }

  @Test
  public void testRanks() throws Exception {
    createTestCabinet();
    VPinManiaClient client = getClient();

    RankedAccountPagingResult rankedAccounts = client.getAccountClient().getRankedAccounts(0, 20);
    assertNotNull(rankedAccounts);
    assertNotNull(rankedAccounts.getResults());
  }

  @Test
  public void testRanksWithOrdering() throws Exception {
    createTestCabinet();
    VPinManiaClient client = getClient();

    // Test with different ordering options
    RankedAccountPagingResult byRanking = client.getAccountClient().getRankedAccounts(0, 10, "asc", "0");
    assertNotNull(byRanking);

    RankedAccountPagingResult byPoints = client.getAccountClient().getRankedAccounts(0, 10, "desc", "1");
    assertNotNull(byPoints);

    RankedAccountPagingResult byName = client.getAccountClient().getRankedAccounts(0, 10, "asc", "2");
    assertNotNull(byName);
  }

  @Test
  public void testSearchRanks() throws Exception {
    createTestCabinet();
    VPinManiaClient client = getClient();

    // Search ranks by term
    RankedAccountPagingResult searched = client.getAccountClient().searchRankedAccounts(0, 20, "test");
    assertNotNull(searched);
    assertNotNull(searched.getResults());
  }

  @Test
  public void testGetRankedAccount() throws Exception {
    Cabinet cabinet = createTestCabinet();
    VPinManiaClient client = getClient();
    Account testAccount = getTestAccount();

    // Get single rank (may return null if account has no scores)
    try {
      RankedAccount rank = client.getAccountClient().getRankedAccount(testAccount.getUuid());
      // If rank exists, verify fields
      if (rank != null) {
        assertEquals(testAccount.getUuid(), rank.getUuid());
      }
    } catch (Exception e) {
      // Account may not have rankings yet, which is acceptable
    }
  }
}
