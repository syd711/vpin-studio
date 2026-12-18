package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.*;
import de.mephisto.vpin.connectors.mania.util.AvatarUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Abstract base class for Mania API integration tests.
 * Creates test users before each test and cleans up all test data after each test.
 */
public abstract class AbstractManiaClientTest {
  private static final Logger LOG = LoggerFactory.getLogger(AbstractManiaClientTest.class);

  public static final String BASE_URL = "http://localhost/vpin-mania/server/public/";
  public static final String MANIA_LIVE = "https://www.vpin-mania.net/";
  private static final String TEST_PASSWORD = "testPassword123";

  private VPinManiaClient client1;
  private VPinManiaClient client2;

  private String testEmail1;
  private String testEmail2;
  private User user1;
  private User user2;
  private Cabinet cabinet1;
  private Cabinet cabinet2;

  @BeforeEach
  public void setUp() throws Exception {
    // Create unique test emails for each test run
    String uniqueId1 = UUID.randomUUID().toString().substring(0, 8);
    String uniqueId2 = UUID.randomUUID().toString().substring(0, 8);
    testEmail1 = "test-" + uniqueId1 + "@example.com";
    testEmail2 = "test-" + uniqueId2 + "@example.com";

    // Create and login first test user
    client1 = createAndLoginTestUser(testEmail1, TEST_PASSWORD);
    user1 = client1.getUserClient().getCurrentUser();
    LOG.info("Created test user 1: " + testEmail1);
  }

  /**
   * Creates a new test user, registers, verifies email, and logs in.
   * The test server must return verificationToken in the registration response.
   */
  private VPinManiaClient createAndLoginTestUser(String email, String password) throws Exception {
    // Create client without token initially
    VPinManiaClient client = new VPinManiaClient(getBaseUrl(), null);

    // Register user
    RegistrationResponse regResponse = client.getUserClient().register(email, password);
    assertNotNull(regResponse, "Registration should succeed");
    assertNotNull(regResponse.getUuid(), "Registration should return UUID");
    LOG.info("Registered user: " + email + " with UUID: " + regResponse.getUuid());

    // Verify email using the verification token from registration response
    if (regResponse.getVerificationToken() != null) {
      client.getUserClient().verifyEmail(regResponse.getVerificationToken());
      LOG.info("Verified email for user: " + email);
    } else {
      LOG.warn("No verification token returned - assuming email verification is disabled in test environment");
    }

    // Login to get token
    LoginResponse loginResponse = client.getUserClient().login(email, password);
    assertNotNull(loginResponse, "Login should succeed");
    assertNotNull(loginResponse.getToken(), "Login should return token");
    LOG.info("Logged in user: " + email);

    return client;
  }

  /**
   * Get the base URL for the API.
   * Override in subclasses to use different environments.
   */
  protected String getBaseUrl() {
    return BASE_URL;
//    return MANIA_LIVE;
  }

  protected VPinManiaClient getClient() {
    return client1;
  }

  protected VPinManiaClient getClient2() throws Exception {
    if (client2 == null) {
      client2 = createAndLoginTestUser(testEmail2, TEST_PASSWORD);
      user2 = client2.getUserClient().getCurrentUser();
      LOG.info("Created test user 2: " + testEmail2);
    }
    return client2;
  }

  protected User getUser1() {
    return user1;
  }

  protected User getUser2() {
    return user2;
  }

  protected Cabinet getCabinet1() {
    return cabinet1;
  }

  protected Cabinet getCabinet2() {
    return cabinet2;
  }

  protected Cabinet createTestCabinet() throws Exception {
    cabinet1 = createTestCabinet(getClient());
    return cabinet1;
  }

  protected Cabinet createTestCabinet(VPinManiaClient client) throws Exception {
    Cabinet testCabinet = new Cabinet();
    testCabinet.setDisplayName("test-cabinet-" + UUID.randomUUID().toString().substring(0, 8));
    testCabinet.setCreationDate(new Date());

    CabinetStatus status = new CabinetStatus();
    status.setActiveGame("activeGame");
    testCabinet.setStatus(status);

    CabinetSettings settings = new CabinetSettings();
    testCabinet.setSettings(settings);

    File avatar = new File("./mania.png");
    Cabinet created = client.getCabinetClient().register(testCabinet, AvatarUtil.read(avatar), null);
    assertNotNull(created, "Cabinet should be created");
    assertNotNull(created.getId(), "Cabinet should have an ID");
    LOG.info("Created cabinet: " + created.getDisplayName() + " (ID: " + created.getId() + ")");

    if (client == client1) {
      cabinet1 = created;
    } else if (client == client2) {
      cabinet2 = created;
    }

    return created;
  }

  protected Account getTestAccount() throws Exception {
    return getTestAccount(getClient(), cabinet1);
  }

  protected Account getTestAccount(VPinManiaClient client, Cabinet cabinet) throws Exception {
    Account account = new Account();
    account.setInitials("AAA");
    account.setDisplayName("TestPlayer-" + UUID.randomUUID().toString().substring(0, 8));

    File avatar = new File("./mania.png");
    BufferedImage avtr = ImageIO.read(avatar);
    Account writtenAccount = client.getAccountClient().create(cabinet.getId(), account, avtr, null);
    assertNotNull(writtenAccount);
    assertNotNull(writtenAccount.getCreationDate());
    assertNotNull(writtenAccount.getDisplayName());
    assertNotNull(writtenAccount.getSettings());
    assertNotNull(writtenAccount.getUuid());
    LOG.info("Created account: " + writtenAccount.getDisplayName() + " (ID: " + writtenAccount.getId() + ")");

    return writtenAccount;
  }

  @AfterEach
  public void tearDown() {
    // Delete cabinet1 if created
    if (cabinet1 != null && client1 != null) {
      try {
        client1.getCabinetClient().deleteCabinet(cabinet1.getId());
        LOG.info("Deleted cabinet 1: " + cabinet1.getId());
      } catch (Exception e) {
        LOG.warn("Failed to delete cabinet 1: " + e.getMessage());
      }
      cabinet1 = null;
    }

    // Delete cabinet2 if created
    if (cabinet2 != null && client2 != null) {
      try {
        client2.getCabinetClient().deleteCabinet(cabinet2.getId());
        LOG.info("Deleted cabinet 2: " + cabinet2.getId());
      } catch (Exception e) {
        LOG.warn("Failed to delete cabinet 2: " + e.getMessage());
      }
      cabinet2 = null;
    }

    // Logout user1
    if (client1 != null) {
      try {
        client1.getUserClient().logout();
        LOG.info("Logged out user 1: " + testEmail1);
      } catch (Exception e) {
        LOG.warn("Failed to logout user 1: " + e.getMessage());
      }
      client1 = null;
    }

    // Logout user2
    if (client2 != null) {
      try {
        client2.getUserClient().logout();
        LOG.info("Logged out user 2: " + testEmail2);
      } catch (Exception e) {
        LOG.warn("Failed to logout user 2: " + e.getMessage());
      }
      client2 = null;
    }

    user1 = null;
    user2 = null;
  }
}
