package de.mephisto.vpin.connectors.mania.utils;

import de.mephisto.vpin.connectors.mania.AbstractManiaClientTest;
import de.mephisto.vpin.connectors.mania.VPinManiaClient;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.connectors.mania.model.LoginResponse;
import de.mephisto.vpin.connectors.mania.model.User;

/**
 * Utility to delete a cabinet.
 */
public class DeleteCabinet {

  private static final String BASE_URL = "http://localhost/vpin-mania/server/public/";
  private static final String TEST_EMAIL = "test@example.com";
  private static final String TEST_PASSWORD = "testPassword123";
  private static final long TARGET_CABINET_ID = 123;

  public static void main(String[] args) throws Exception {
    delete(TARGET_CABINET_ID);
  }

  /**
   * Delete a cabinet by ID.
   */
  public static void delete(long cabinetId) throws Exception {
    // Create client and login
    VPinManiaClient client = new VPinManiaClient(BASE_URL, null);
//    VPinManiaClient client = new VPinManiaClient(AbstractManiaClientTest.MANIA_LIVE, null);

    // Login to get token
    LoginResponse login = client.getUserClient().login(TEST_EMAIL, TEST_PASSWORD);
    System.out.println("Logged in as: " + login.getEmail());

    // Get cabinet details
    Cabinet cabinet = client.getCabinetClient().getCabinet(cabinetId);
    if (cabinet == null) {
      System.out.println("Cabinet not found: " + cabinetId);
      client.getUserClient().logout();
      return;
    }

    System.out.println("Deleting cabinet: " + cabinet.getDisplayName() + " (ID: " + cabinet.getId() + ")");
    client.getCabinetClient().deleteCabinet(cabinet.getId());
    System.out.println("Cabinet deleted successfully");

    // Logout
    client.getUserClient().logout();
    System.out.println("Logged out.");
  }

  /**
   * Delete a cabinet by ID using an already-authenticated client.
   */
  public static void delete(VPinManiaClient client, long cabinetId) {
    Cabinet cabinet = client.getCabinetClient().getCabinet(cabinetId);
    if (cabinet == null) {
      System.out.println("Cabinet not found: " + cabinetId);
      return;
    }

    System.out.println("Deleting cabinet: " + cabinet.getDisplayName() + " (ID: " + cabinet.getId() + ")");
    client.getCabinetClient().deleteCabinet(cabinet.getId());
    System.out.println("Cabinet deleted successfully");
  }
}
