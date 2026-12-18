package de.mephisto.vpin.connectors.mania.model;

public class RegistrationResponse {
  private String message;
  private String uuid;
  private String verificationToken;

  public String getMessage() {
    return message;
  }

  public void setMessage(String message) {
    this.message = message;
  }

  public String getUuid() {
    return uuid;
  }

  public void setUuid(String uuid) {
    this.uuid = uuid;
  }

  /**
   * Verification token for email verification.
   * Only returned in test environments for automated testing.
   */
  public String getVerificationToken() {
    return verificationToken;
  }

  public void setVerificationToken(String verificationToken) {
    this.verificationToken = verificationToken;
  }
}
