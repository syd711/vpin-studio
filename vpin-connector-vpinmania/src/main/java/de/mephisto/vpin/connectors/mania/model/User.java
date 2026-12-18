package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;
import java.util.List;

public class User {
  private String uuid;
  private String email;
  private boolean emailVerified;
  private Date creationDate;
  private String apiKey;
  private AccountType accountType;
  private UserDiscord discord;
  private UserSettings settings;
  private List<UserCabinet> cabinets;

  public String getUuid() {
    return uuid;
  }

  public void setUuid(String uuid) {
    this.uuid = uuid;
  }

  public String getEmail() {
    return email;
  }

  public void setEmail(String email) {
    this.email = email;
  }

  public boolean isEmailVerified() {
    return emailVerified;
  }

  public void setEmailVerified(boolean emailVerified) {
    this.emailVerified = emailVerified;
  }

  public Date getCreationDate() {
    return creationDate;
  }

  public void setCreationDate(Date creationDate) {
    this.creationDate = creationDate;
  }

  public String getApiKey() {
    return apiKey;
  }

  public void setApiKey(String apiKey) {
    this.apiKey = apiKey;
  }

  public AccountType getAccountType() {
    return accountType;
  }

  public void setAccountType(AccountType accountType) {
    this.accountType = accountType;
  }

  /**
   * The linked Discord account, null if the user is not linked to Discord.
   */
  public UserDiscord getDiscord() {
    return discord;
  }

  public void setDiscord(UserDiscord discord) {
    this.discord = discord;
  }

  public boolean isDiscordLinked() {
    return discord != null;
  }

  public UserSettings getSettings() {
    return settings;
  }

  public void setSettings(UserSettings settings) {
    this.settings = settings;
  }

  /**
   * False if the user disabled the participation in the Discord challenges on the VPin Mania website.
   */
  public boolean isParticipatingInDiscordChallenges() {
    return settings == null || settings.isParticipateInDiscordChallenges();
  }

  public List<UserCabinet> getCabinets() {
    return cabinets;
  }

  public void setCabinets(List<UserCabinet> cabinets) {
    this.cabinets = cabinets;
  }
}
