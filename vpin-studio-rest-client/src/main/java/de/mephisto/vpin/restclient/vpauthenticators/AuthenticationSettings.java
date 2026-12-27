package de.mephisto.vpin.restclient.vpauthenticators;

import de.mephisto.vpin.restclient.Secret;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;

/**
 * The login name that protects the backups of older versions, new backups are not protected.
 */
public class AuthenticationSettings extends JsonSettings {
  @Secret
  private String token;

  public String getToken() {
    return token;
  }

  public void setToken(String token) {
    this.token = token;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.AUTHENTICATION_SETTINGS;
  }
}
