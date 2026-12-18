package de.mephisto.vpin.connectors.mania.utils;

import de.mephisto.vpin.connectors.mania.AbstractManiaClientTest;
import de.mephisto.vpin.connectors.mania.VPinManiaClient;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.connectors.mania.model.LoginResponse;
import de.mephisto.vpin.connectors.mania.model.TableScore;
import de.mephisto.vpin.connectors.mania.model.User;

import java.util.List;

/**
 * Utility to test account highscores with a logged-in user.
 */
public class TestAccount {

  private static final String BASE_URL = "http://localhost/vpin-mania/server/public/";
  private static final String TEST_EMAIL = "test@example.com";
  private static final String TEST_PASSWORD = "testPassword123";
  private static final String ACCOUNT_UUID = "your-account-uuid-here";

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

    // Use first cabinet
    var userCabinet = user.getCabinets().get(0);
    Cabinet cabinet = client.getCabinetClient().getCabinet(userCabinet.getId());
    System.out.println("Using cabinet: " + cabinet.getDisplayName() + " (ID: " + cabinet.getId() + ")");

    // Get highscores for an account
    List<TableScore> highscoresByAccount = client.getHighscoreClient().getHighscoresByAccount(ACCOUNT_UUID);
    System.out.println("\nHighscores for account " + ACCOUNT_UUID + ":");
    for (TableScore tableScore : highscoresByAccount) {
      System.out.println("  " + tableScore.getPosition() + ".\t" + tableScore.getTableName() +
          "\t" + tableScore.getScoreText() + " (Account ID: " + tableScore.getAccountId() + ")");
    }

    // Logout
    client.getUserClient().logout();
    System.out.println("\nLogged out.");
  }
}
