package de.mephisto.vpin.connectors.wovp.models;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.Objects;

public class WovpPlayer {
  private String id;
  private String name;
  private String apiKey;
  /**
   * The VPin Studio player the API key belongs to, null if the key is not assigned to a player.
   */
  private Long studioPlayerId;
  /**
   * The name of the WOVP account, {@link #name} is the name of the VPin Studio player if the key is assigned to one.
   */
  private String accountName;

  public Long getStudioPlayerId() {
    return studioPlayerId;
  }

  public void setStudioPlayerId(Long studioPlayerId) {
    this.studioPlayerId = studioPlayerId;
  }

  public String getAccountName() {
    return accountName;
  }

  public void setAccountName(String accountName) {
    this.accountName = accountName;
  }

  @JsonIgnore
  public String getApiKey() {
    return apiKey;
  }

  public void setApiKey(String apiKey) {
    this.apiKey = apiKey;
  }

  public String getId() {
    return id;
  }

  public void setId(String id) {
    this.id = id;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  @Override
  public boolean equals(Object o) {
    if (o == null || getClass() != o.getClass()) return false;
    WovpPlayer that = (WovpPlayer) o;
    return Objects.equals(id, that.id) && Objects.equals(name, that.name) && Objects.equals(studioPlayerId, that.studioPlayerId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, studioPlayerId);
  }

  @Override
  public String toString() {
    return name;
  }
}
