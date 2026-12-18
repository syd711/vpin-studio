package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.LoginResponse;
import de.mephisto.vpin.connectors.mania.model.MessageResponse;
import de.mephisto.vpin.connectors.mania.model.RegistrationResponse;
import de.mephisto.vpin.connectors.mania.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for UserClient authentication operations.
 * Note: These tests do NOT extend AbstractManiaClientTest as they test
 * the user registration/login flow itself.
 */
public class UserClientTest {

  private static final String BASE_URL = "http://localhost/vpin-mania/server/public/";
  private static final String TEST_PASSWORD = "testPassword123";

  private VPinManiaClient getClient() {
    return new VPinManiaClient(BASE_URL, null);
  }

  private String generateTestEmail() {
    return "test-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
  }

  /**
   * Register a user and verify their email if the verification token is provided.
   */
  private RegistrationResponse registerAndVerify(VPinManiaClient client, String email, String password) throws Exception {
    RegistrationResponse regResponse = client.getUserClient().register(email, password);
    if (regResponse.getVerificationToken() != null) {
      client.getUserClient().verifyEmail(regResponse.getVerificationToken());
    }
    return regResponse;
  }

  @Test
  public void testValidateEmail() {
    assertTrue(UserClient.validateEmail("test@example.com"));
    assertTrue(UserClient.validateEmail("user.name@domain.co.uk"));
    assertFalse(UserClient.validateEmail(null));
    assertFalse(UserClient.validateEmail(""));
    assertFalse(UserClient.validateEmail("invalid"));
    assertFalse(UserClient.validateEmail("invalid@"));
    assertFalse(UserClient.validateEmail("@domain.com"));
    assertFalse(UserClient.validateEmail("test @example.com"));
  }

  @Test
  public void testValidatePassword() {
    assertTrue(UserClient.validatePassword("12345678"));
    assertTrue(UserClient.validatePassword("longpassword123"));
    assertFalse(UserClient.validatePassword(null));
    assertFalse(UserClient.validatePassword(""));
    assertFalse(UserClient.validatePassword("1234567")); // 7 chars
    assertFalse(UserClient.validatePassword("short"));
  }

  @Test
  public void testRegisterAndLogin() throws Exception {
    VPinManiaClient client = getClient();
    String testEmail = generateTestEmail();

    // Register new user and verify email
    RegistrationResponse regResponse = registerAndVerify(client, testEmail, TEST_PASSWORD);
    assertNotNull(regResponse);
    assertNotNull(regResponse.getUuid());
    assertNotNull(regResponse.getMessage());

    // Login
    LoginResponse loginResponse = client.getUserClient().login(testEmail, TEST_PASSWORD);
    assertNotNull(loginResponse);
    assertNotNull(loginResponse.getToken());
    assertNotNull(loginResponse.getUuid());
    assertEquals(testEmail, loginResponse.getEmail());

    // Get current user
    User currentUser = client.getUserClient().getCurrentUser();
    assertNotNull(currentUser);
    assertEquals(testEmail, currentUser.getEmail());

    // Logout
    MessageResponse logoutResponse = client.getUserClient().logout();
    assertNotNull(logoutResponse);
  }

  @Test
  public void testRegisterDuplicateEmail() throws Exception {
    VPinManiaClient client = getClient();
    String testEmail = generateTestEmail();

    // Register first user
    RegistrationResponse regResponse = client.getUserClient().register(testEmail, TEST_PASSWORD);
    assertNotNull(regResponse);

    // Try to register with same email - should fail
    assertThrows(ResponseStatusException.class, () -> {
      client.getUserClient().register(testEmail, TEST_PASSWORD);
    });
  }

  @Test
  public void testRegisterInvalidEmail() {
    VPinManiaClient client = getClient();

    assertThrows(ResponseStatusException.class, () -> {
      client.getUserClient().register("invalid-email", TEST_PASSWORD);
    });
  }

  @Test
  public void testRegisterShortPassword() {
    VPinManiaClient client = getClient();
    String testEmail = generateTestEmail();

    assertThrows(ResponseStatusException.class, () -> {
      client.getUserClient().register(testEmail, "short");
    });
  }

  @Test
  public void testLoginInvalidCredentials() {
    VPinManiaClient client = getClient();

    assertThrows(ResponseStatusException.class, () -> {
      client.getUserClient().login("nonexistent@example.com", "wrongpassword");
    });
  }

  @Test
  public void testForgotPassword() throws Exception {
    VPinManiaClient client = getClient();
    String testEmail = generateTestEmail();

    // Register first
    client.getUserClient().register(testEmail, TEST_PASSWORD);

    // Request password reset
    MessageResponse response = client.getUserClient().forgotPassword(testEmail);
    assertNotNull(response);
    assertNotNull(response.getMessage());
  }

  @Test
  public void testResendVerification() throws Exception {
    VPinManiaClient client = getClient();
    String testEmail = generateTestEmail();

    // Register first
    client.getUserClient().register(testEmail, TEST_PASSWORD);

    // Resend verification
    MessageResponse response = client.getUserClient().resendVerification(testEmail);
    assertNotNull(response);
    assertNotNull(response.getMessage());
  }

  @Test
  public void testVerifyEmailWithToken() throws Exception {
    VPinManiaClient client = getClient();
    String testEmail = generateTestEmail();

    // Register new user
    RegistrationResponse regResponse = client.getUserClient().register(testEmail, TEST_PASSWORD);
    assertNotNull(regResponse);

    // Verify email if token is provided
    if (regResponse.getVerificationToken() != null) {
      MessageResponse verifyResponse = client.getUserClient().verifyEmail(regResponse.getVerificationToken());
      assertNotNull(verifyResponse);
      assertNotNull(verifyResponse.getMessage());

      // Should be able to login after verification
      LoginResponse loginResponse = client.getUserClient().login(testEmail, TEST_PASSWORD);
      assertNotNull(loginResponse);
      assertNotNull(loginResponse.getToken());

      client.getUserClient().logout();
    }
  }

  @Test
  public void testVerifyEmailInvalidToken() {
    VPinManiaClient client = getClient();

    assertThrows(ResponseStatusException.class, () -> {
      client.getUserClient().verifyEmail("invalid-token");
    });
  }

  @Test
  public void testResetPasswordInvalidToken() {
    VPinManiaClient client = getClient();

    assertThrows(ResponseStatusException.class, () -> {
      client.getUserClient().resetPassword("invalid-token", "newPassword123");
    });
  }

  @Test
  public void testGetCurrentUserNotAuthenticated() {
    VPinManiaClient client = getClient();

    assertThrows(ResponseStatusException.class, () -> {
      client.getUserClient().getCurrentUser();
    });
  }

  @Test
  public void testUnlinkCabinetNotFound() throws Exception {
    VPinManiaClient client = getClient();
    String testEmail = generateTestEmail();

    // Register, verify email, and login
    registerAndVerify(client, testEmail, TEST_PASSWORD);
    client.getUserClient().login(testEmail, TEST_PASSWORD);

    // Try to unlink non-existent cabinet
    assertThrows(ResponseStatusException.class, () -> {
      client.getUserClient().unlinkCabinet(999999);
    });

    // Cleanup - logout
    client.getUserClient().logout();
  }

  @Test
  public void testLogoutWithoutLogin() {
    VPinManiaClient client = getClient();

    // Should throw when not authenticated
    assertThrows(ResponseStatusException.class, () -> {
      client.getUserClient().logout();
    });
  }
}
