package de.mephisto.vpin.connectors.mania.model;

/**
 * The Discord account linked to a user.
 */
public class UserDiscord {
  private String id;
  private String username;

  public String getId() {
    return id;
  }

  public void setId(String id) {
    this.id = id;
  }

  public String getUsername() {
    return username;
  }

  public void setUsername(String username) {
    this.username = username;
  }
}
