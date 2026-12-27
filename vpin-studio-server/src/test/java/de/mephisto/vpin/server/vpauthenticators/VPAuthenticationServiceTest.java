package de.mephisto.vpin.server.vpauthenticators;

import de.mephisto.vpin.restclient.vpauthenticators.AuthenticationProvider;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class VPAuthenticationServiceTest {

  @Mock
  private PreferencesService preferencesService;

  @InjectMocks
  private VPAuthenticationService service;

  // ---- authenticate (no provider) ----

  @Test
  void authenticate_returnsErrorMessage_whenProviderIsNull() {
    String result = service.authenticate(null, "user", "pass");

    assertNotNull(result);
    assertTrue(result.contains("No authentication provider selected"));
  }

  // ---- authenticate (empty credentials) ----

  @Test
  void authenticate_returnsErrorMessage_whenLoginIsEmpty() {
    String result = service.authenticate(AuthenticationProvider.VPF, "", "pass");

    assertNotNull(result);
    assertTrue(result.contains("Missing credentials"));
  }

  @Test
  void authenticate_returnsErrorMessage_whenPasswordIsEmpty() {
    String result = service.authenticate(AuthenticationProvider.VPF, "user", "");

    assertNotNull(result);
    assertTrue(result.contains("Missing credentials"));
  }

  // ---- login ----

  @Test
  void failedLogin_keepsTheLoginOfExistingBackups() throws Exception {
    assertNotNull(service.login(null, "user", "pass"));

    verifyNoInteractions(preferencesService);
  }
}
