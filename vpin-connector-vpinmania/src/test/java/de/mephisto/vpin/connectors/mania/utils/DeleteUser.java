package de.mephisto.vpin.connectors.mania.utils;

import de.mephisto.vpin.connectors.mania.AbstractManiaClientTest;
import de.mephisto.vpin.connectors.mania.VPinManiaClient;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.connectors.mania.model.LoginResponse;
import de.mephisto.vpin.connectors.mania.model.User;

import java.util.List;

/**
 * Utility to delete an account from a cabinet.
 */
public class DeleteUser {

  private static final String BASE_URL = "http://localhost/vpin-mania/server/public/";
  private static final String TEST_EMAIL = "test@example.com";
  private static final String TEST_PASSWORD = "testPassword123";
  private static final String TARGET_ACCOUNT_UUID = "e198a6a106b4c39723ff102d845508a5";

  public static void main(String[] args) throws Exception {
    // Create client and login
    VPinManiaClient client = new VPinManiaClient(BASE_URL, null);
//    VPinManiaClient client = new VPinManiaClient(AbstractManiaClientTest.MANIA_LIVE, null);

    // Login to get token
    LoginResponse login = client.getUserClient().login(TEST_EMAIL, TEST_PASSWORD);
    System.out.println("Logged in as: " + login.getEmail());

    // Get current user and their cabinets
    User user = client.getUserClient().getCurrentUser();
    System.out.println("User UUID: " + user.getUuid());

    if (user.getCabinets() == null || user.getCabinets().isEmpty()) {
      System.out.println("No cabinets linked to this user.");
      client.getUserClient().logout();
      return;
    }

    // Search all cabinets for the target account
    for (var userCabinet : user.getCabinets()) {
      Cabinet cabinet = client.getCabinetClient().getCabinet(userCabinet.getId());
      System.out.println("Checking cabinet: " + cabinet.getDisplayName() + " (ID: " + cabinet.getId() + ")");

      List<Account> accounts = client.getAccountClient().getAccounts(cabinet.getId());
      for (Account account : accounts) {
        System.out.println("  Found account: " + account.getDisplayName() + " - " + account.getUuid());
        if (account.getUuid().equals(TARGET_ACCOUNT_UUID)) {
          client.getAccountClient().deleteAccount(cabinet.getId(), account.getId());
          System.out.println("  Deleted Account: " + account.getUuid());
          client.getUserClient().logout();
          return;
        }
      }
    }

    System.out.println("Account not found: " + TARGET_ACCOUNT_UUID);
    client.getUserClient().logout();
  }

  /**
   * Delete a specific account from a cabinet (requires login first).
   */
  public static void deleteAccount(VPinManiaClient client, long cabinetId, String accountUuid) {
    List<Account> accounts = client.getAccountClient().getAccounts(cabinetId);
    for (Account account : accounts) {
      if (account.getUuid().equals(accountUuid)) {
        client.getAccountClient().deleteAccount(cabinetId, account.getId());
        System.out.println("Deleted Account: " + account.getUuid());
        return;
      }
    }
    System.out.println("Account not found: " + accountUuid);
  }
}
