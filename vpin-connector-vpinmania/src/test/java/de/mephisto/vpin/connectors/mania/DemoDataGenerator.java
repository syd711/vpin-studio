package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.*;
import de.mephisto.vpin.connectors.mania.util.AvatarUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertNotNull;

public class DemoDataGenerator {

  private static final String BASE_URL = "http://localhost/vpin-mania/server/public/";
  private static final String TEST_EMAIL = "test@example.com";
  private static final String TEST_PASSWORD = "testPassword123";

  private static final List<String> testInitials = Arrays.asList("AAA", "BBB", "CCC", "DDD", "EEE");
  public static final int PLAYERS_COUNT = 5;

  private static final String VPS_TABLE_ID = "NuaJjZ2y";
  private static final String VPS_VERSION_ID = "pWAo_yo9E5";

  private static VPinManiaClient client;
  private static Cabinet createdCabinet;

  private static VPinManiaClient getClient() {
    return client;
  }

  public static void main(String[] args) throws Exception {
    // Create client and login
    client = new VPinManiaClient(BASE_URL, null);
//    client = new VPinManiaClient(AbstractManiaClientTest.MANIA_LIVE, null);

    // Login to get token
    client.getUserClient().login(TEST_EMAIL, TEST_PASSWORD);
    System.out.println("Logged in as: " + TEST_EMAIL);

    try {
      createdCabinet = generateCabinet();
      List<Account> accounts = generateAccounts(createdCabinet);
      generateHighscores(accounts);
      System.out.println("Demo data generation complete!");
    } finally {
      // Logout
      client.getUserClient().logout();
      System.out.println("Logged out.");
    }
  }

  private static Cabinet generateCabinet() throws Exception {
    Cabinet testCabinet = new Cabinet();
    testCabinet.setDisplayName("test-cabinet");
    testCabinet.setCreationDate(new Date());

    CabinetStatus status = new CabinetStatus();
    status.setActiveGame("activeGame");
    testCabinet.setStatus(status);

    CabinetSettings settings = new CabinetSettings();
    testCabinet.setSettings(settings);

    File avatar = new File("./mania.png");

    Cabinet cabinet = getClient().getCabinetClient().register(testCabinet, AvatarUtil.read(avatar), null);
    System.out.println("Created cabinet: " + cabinet.getDisplayName() + " (ID: " + cabinet.getId() + ")");
    return cabinet;
  }

  private static List<Account> generateAccounts(Cabinet cabinet) throws Exception {
    VPinManiaClient client = getClient();
    List<Account> accounts = new ArrayList<>();

    for (int i = 0; i < PLAYERS_COUNT; i++) {
      Account account = new Account();
      account.setInitials(testInitials.get(i));
      account.setCabinetId(cabinet.getId());
      account.setDisplayName("Demo-User-" + account.getInitials());

      File avatar = new File("./mania.png");
      BufferedImage avtr = ImageIO.read(avatar);
      Account writtenAccount = client.getAccountClient().create(cabinet.getId(), account, avtr, null);
      assertNotNull(writtenAccount);
      accounts.add(writtenAccount);
      System.out.println("Created account: " + writtenAccount.getDisplayName() + " (ID: " + writtenAccount.getId() + ")");
    }

    System.out.println("Created " + accounts.size() + " accounts");
    return accounts;
  }

  private static void generateHighscores(List<Account> accounts) throws Exception {
    Random random = new Random();
    int low = 100;
    int high = 2000;

    VPinManiaClient client = getClient();

    for (Account acc : accounts) {
      // Generate 3 highscores per account
      for (int j = 0; j < 3; j++) {
        int result = random.nextInt((high + 1) - low) + low;

        TableScore score = new TableScore();
        score.setScore(result);
        score.setCreationDate(new Date());
        score.setAccountId(acc.getId());
        score.setTableName("test-table");
        score.setScoreText(String.valueOf(result));
        score.setVpsTableId(VPS_TABLE_ID);
        score.setVpsVersionId(VPS_VERSION_ID);

        TableScore written = client.getHighscoreClient().submitOrUpdate(score);
        System.out.println("Created highscore: " + acc.getDisplayName() + " - " + result);
      }
    }

    System.out.println("Generated highscores for " + accounts.size() + " accounts");
  }

  public static void cleanup() throws Exception {
    if (createdCabinet != null) {
      getClient().getCabinetClient().deleteCabinet(createdCabinet.getId());
      System.out.println("Cleaned up demo data - deleted cabinet: " + createdCabinet.getId());
      createdCabinet = null;
    }
  }

  /**
   * Cleanup a specific cabinet by ID (requires login first).
   */
  public static void cleanup(VPinManiaClient client, long cabinetId) {
    Cabinet cabinet = client.getCabinetClient().getCabinet(cabinetId);
    if (cabinet != null) {
      client.getCabinetClient().deleteCabinet(cabinet.getId());
      System.out.println("Cleaned up demo data - deleted cabinet: " + cabinetId);
    }
  }
}
