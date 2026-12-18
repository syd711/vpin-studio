package de.mephisto.vpin.connectors.mania.utils;

import de.mephisto.vpin.connectors.mania.AbstractManiaClientTest;
import de.mephisto.vpin.connectors.mania.VPinManiaClient;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.connectors.mania.model.LoginResponse;
import de.mephisto.vpin.connectors.mania.model.User;

import java.util.List;

/**
 * Utility to test cabinet retrieval with a logged-in user.
 */
public class TestCabinet {

  private static final String BASE_URL = "http://localhost/vpin-mania/server/public/";
  private static final String TEST_EMAIL = "test@example.com";
  private static final String TEST_PASSWORD = "testPassword123";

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
      return;
    }

    // List all cabinets
    System.out.println("\nLinked Cabinets:");
    for (var userCabinet : user.getCabinets()) {
      System.out.println("  - " + userCabinet.getDisplayName() + " (ID: " + userCabinet.getId() + ", UUID: " + userCabinet.getUuid() + ")");

      // Get full cabinet details
      Cabinet cabinet = client.getCabinetClient().getCabinet(userCabinet.getId());
      if (cabinet != null) {
        System.out.println("    Full cabinet: " + cabinet.getDisplayName());

        // Get accounts for this cabinet
        List<Account> accounts = client.getAccountClient().getAccounts(cabinet.getId());
        System.out.println("    Accounts:");
        for (Account account : accounts) {
          System.out.println("      - " + account.getDisplayName() + " (" + account.getInitials() + ") - UUID: " + account.getUuid());
        }
      }
    }

    // Logout
    client.getUserClient().logout();
    System.out.println("\nLogged out.");
  }
}
