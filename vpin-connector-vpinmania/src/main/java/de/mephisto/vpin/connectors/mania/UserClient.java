package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.LoginResponse;
import de.mephisto.vpin.connectors.mania.model.MessageResponse;
import de.mephisto.vpin.connectors.mania.model.RegistrationResponse;
import de.mephisto.vpin.connectors.mania.model.User;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client for user authentication operations.
 * Handles registration, login, password reset, and user management.
 */
public class UserClient extends VPinManiaClientService {
  private final static Logger LOG = LoggerFactory.getLogger(UserClient.class);

  public UserClient(VPinManiaClient client) {
    super(client);
  }

  /**
   * Register a new user account.
   * POST /api/user/register
   *
   * @param email    valid email address
   * @param password password (minimum 8 characters)
   * @return registration response with UUID
   */
  public RegistrationResponse register(@NonNull String email, @NonNull String password) throws Exception {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("email", email);
      data.put("password", password);
      return getRestClient().post(API + "user/register", data, RegistrationResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("User registration failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "User registration failed: " + e.getMessage());
    }
  }

  /**
   * Login with email and password.
   * POST /api/user/login
   *
   * @param email    user email
   * @param password user password
   * @return login response with token
   */
  public LoginResponse login(@NonNull String email, @NonNull String password) throws Exception {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("email", email);
      data.put("password", password);
      LoginResponse response = getRestClient().post(API + "user/login", data, LoginResponse.class);
      if (response != null && response.getToken() != null) {
        getRestClient().setApiKey(response.getToken());
      }
      return response;
    }
    catch (HttpClientErrorException e) {
      LOG.error("User login failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "User login failed: " + e.getMessage());
    }
  }

  /**
   * Verify email using verification token from email.
   * GET /api/user/verify-email/{token}
   *
   * @param token verification token from email
   * @return message response
   */
  public MessageResponse verifyEmail(@NonNull String token) {
    try {
      return getRestClient().get(API + "user/verify-email/" + token, MessageResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Email verification failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Email verification failed: " + e.getMessage());
    }
  }

  /**
   * Resend verification email.
   * POST /api/user/resend-verification
   *
   * @param email user email
   * @return message response
   */
  public MessageResponse resendVerification(@NonNull String email) throws Exception {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("email", email);
      return getRestClient().post(API + "user/resend-verification", data, MessageResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Resend verification failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Resend verification failed: " + e.getMessage());
    }
  }

  /**
   * Request password reset email.
   * POST /api/user/forgot-password
   *
   * @param email user email
   * @return message response
   */
  public MessageResponse forgotPassword(@NonNull String email) throws Exception {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("email", email);
      return getRestClient().post(API + "user/forgot-password", data, MessageResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Forgot password request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Forgot password request failed: " + e.getMessage());
    }
  }

  /**
   * Reset password using token from email.
   * POST /api/user/reset-password
   *
   * @param token       reset token from email
   * @param newPassword new password (minimum 8 characters)
   * @return message response
   */
  public MessageResponse resetPassword(@NonNull String token, @NonNull String newPassword) throws Exception {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("token", token);
      data.put("password", newPassword);
      return getRestClient().post(API + "user/reset-password", data, MessageResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Password reset failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Password reset failed: " + e.getMessage());
    }
  }

  /**
   * Get current authenticated user.
   * GET /api/user/me
   * Requires authentication (VPin-Token header)
   *
   * @return current user
   */
  public User getCurrentUser() {
    try {
      return getRestClient().get(API + "user/me", User.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Get current user failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Get current user failed: " + e.getMessage());
    }
  }

  /**
   * Enable or disable the participation of the current user in the Discord challenges.
   * Other user settings are not changed.
   * POST /api/user/settings
   * Requires authentication (VPin-Token header)
   *
   * @param participate false to ignore the scores of the user for all Discord challenges
   * @return message response
   */
  public MessageResponse setParticipateInDiscordChallenges(boolean participate) throws Exception {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("participateInDiscordChallenges", participate);
      return getRestClient().post(API + "user/settings", data, MessageResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Update user settings failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Update user settings failed: " + e.getMessage());
    }
  }

  /**
   * Logout current user.
   * POST /api/user/logout
   * Requires authentication (VPin-Token header)
   *
   * @return message response
   */
  public MessageResponse logout() throws Exception {
    try {
      return getRestClient().post(API + "user/logout", new HashMap<>(), MessageResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("User logout failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "User logout failed: " + e.getMessage());
    }
  }

  /**
   * Unlink a cabinet from the current user.
   * DELETE /api/user/cabinet/{cabinetId}
   * Requires authentication (VPin-Token header)
   *
   * @param cabinetId cabinet ID to unlink
   * @return message response
   */
  public MessageResponse unlinkCabinet(long cabinetId) {
    try {
      getRestClient().delete(API + "user/cabinet/" + cabinetId);
      MessageResponse response = new MessageResponse();
      response.setMessage("Cabinet unlinked successfully");
      return response;
    }
    catch (HttpClientErrorException e) {
      LOG.error("Unlink cabinet failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Unlink cabinet failed: " + e.getMessage());
    }
  }

  /**
   * Get user by cabinet UUID.
   * GET /api/user/cabinet/{cabinetUuid}
   *
   * @param cabinetUuid the cabinet UUID
   * @return user associated with the cabinet
   */
  public User getUserByCabinetUuid(@NonNull String cabinetUuid) {
    try {
      return getRestClient().get(API + "user/cabinet/" + cabinetUuid, User.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Get user by cabinet UUID failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Get user by cabinet UUID failed: " + e.getMessage());
    }
  }

  /**
   * Search users by email.
   * POST /api/user/search
   *
   * @param email search term (minimum 3 characters, searches partial matches)
   * @return list of matching users (uuid and email only)
   */
  public List<User> search(@NonNull String email) throws Exception {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("email", email);
      User[] users = getRestClient().post(API + "user/search", data, User[].class);
      return users != null ? Arrays.asList(users) : Collections.emptyList();
    }
    catch (HttpClientErrorException e) {
      LOG.error("User search failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "User search failed: " + e.getMessage());
    }
  }

  /**
   * Validate email format.
   *
   * @param email email to validate
   * @return true if valid
   */
  public static boolean validateEmail(String email) {
    return email != null && email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
  }

  /**
   * Validate password length.
   *
   * @param password password to validate
   * @return true if valid (at least 8 characters)
   */
  public static boolean validatePassword(String password) {
    return password != null && password.length() >= 8;
  }
}
