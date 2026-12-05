package de.mephisto.vpin.restclient.players;

import de.mephisto.vpin.restclient.Secret;

import com.fasterxml.jackson.annotation.JsonProperty;

import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.restclient.assets.AssetRepresentation;
import org.jspecify.annotations.NonNull;

import java.time.Instant;

public class PlayerRepresentation {

  private Instant createdAt;

  private Instant updatedAt;

  private long id;

  private AssetRepresentation avatar;

  private String avatarUrl;

  private String initials;

  private String name;

  private String competitionName;

  private String domain;

  private String duplicatePlayerName;

  private boolean bot;

  private boolean administrative;

  private boolean achievementsEnabled = true;

  /**
   * The API key of the player's "World of Virtual Pinball" account.
   */
  @Secret
  private String wovpApiKey;

  //the uuid of the account on mania.net
  private String maniaAccountUuid;

  @NonNull
  public Account toManiaAccount() {
    Account account = new Account();
    account.setInitials(this.getInitials());
    account.setDisplayName(this.getName());
    account.setUuid(this.getManiaAccountUuid());
    return account;
  }

  /**
   * Shallow copy, used by dialogs that must not change the original until the changes are saved.
   */
  @NonNull
  public PlayerRepresentation copy() {
    PlayerRepresentation copy = new PlayerRepresentation();
    copy.createdAt = createdAt;
    copy.updatedAt = updatedAt;
    copy.id = id;
    copy.avatar = avatar;
    copy.avatarUrl = avatarUrl;
    copy.initials = initials;
    copy.name = name;
    copy.competitionName = competitionName;
    copy.domain = domain;
    copy.duplicatePlayerName = duplicatePlayerName;
    copy.bot = bot;
    copy.administrative = administrative;
    copy.achievementsEnabled = achievementsEnabled;
    copy.wovpApiKey = wovpApiKey;
    copy.maniaAccountUuid = maniaAccountUuid;
    return copy;
  }

  public String getCompetitionName() {
    return competitionName;
  }

  public void setCompetitionName(String competitionName) {
    this.competitionName = competitionName;
  }

  public String getManiaAccountUuid() {
    return maniaAccountUuid;
  }

  public void setManiaAccountUuid(String maniaAccountUuid) {
    this.maniaAccountUuid = maniaAccountUuid;
  }

  public String getWovpApiKey() {
    return wovpApiKey;
  }

  public void setWovpApiKey(String wovpApiKey) {
    this.wovpApiKey = wovpApiKey;
  }

  public boolean isAchievementsEnabled() {
    return achievementsEnabled;
  }

  public void setAchievementsEnabled(boolean achievementsEnabled) {
    this.achievementsEnabled = achievementsEnabled;
  }

  public boolean isAdministrative() {
    return administrative;
  }

  public void setAdministrative(boolean administrative) {
    this.administrative = administrative;
  }

  public boolean isBot() {
    return bot;
  }

  public void setBot(boolean bot) {
    this.bot = bot;
  }

  public String getDuplicatePlayerName() {
    return duplicatePlayerName;
  }

  public void setDuplicatePlayerName(String duplicatePlayerName) {
    this.duplicatePlayerName = duplicatePlayerName;
  }

  public String getAvatarUrl() {
    return avatarUrl;
  }

  public void setAvatarUrl(String avatarUrl) {
    this.avatarUrl = avatarUrl;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(Instant createdAt) {
    this.createdAt = createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public void setUpdatedAt(Instant updatedAt) {
    this.updatedAt = updatedAt;
  }

  public AssetRepresentation getAvatar() {
    return avatar;
  }

  public void setAvatar(AssetRepresentation avatar) {
    this.avatar = avatar;
  }

  public long getId() {
    return id;
  }

  public void setId(long id) {
    this.id = id;
  }

  public String getInitials() {
    return initials;
  }

  public void setInitials(String initials) {
    this.initials = initials;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getDomain() {
    return domain;
  }

  public void setDomain(String domain) {
    this.domain = domain;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;

    PlayerRepresentation that = (PlayerRepresentation) o;

    return id == that.id;
  }

  @Override
  public int hashCode() {
    return (int) (id ^ (id >>> 32));
  }
}
