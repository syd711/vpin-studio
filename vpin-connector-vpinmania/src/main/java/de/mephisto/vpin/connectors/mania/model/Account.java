package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;
import java.util.Objects;

public class Account {
  private long id;
  private String uuid;
  private Date creationDate;
  private long cabinetId;
  private String initials;
  private String displayName;
  private AccountSettings settings = new AccountSettings();
  private AccountVisibility visibility = AccountVisibility.searchable;

  public AccountVisibility getVisibility() {
    return visibility;
  }

  public void setVisibility(AccountVisibility visibility) {
    this.visibility = visibility;
  }

  public String getUuid() {
    return uuid;
  }

  public void setUuid(String uuid) {
    this.uuid = uuid;
  }

  public AccountSettings getSettings() {
    return settings;
  }

  public void setSettings(AccountSettings settings) {
    this.settings = settings;
  }

  public Date getCreationDate() {
    return creationDate;
  }

  public void setCreationDate(Date creationDate) {
    this.creationDate = creationDate;
  }

  public long getId() {
    return id;
  }

  public void setId(long id) {
    this.id = id;
  }

  public long getCabinetId() {
    return cabinetId;
  }

  public void setCabinetId(long cabinetId) {
    this.cabinetId = cabinetId;
  }

  public String getInitials() {
    return initials;
  }

  public void setInitials(String initials) {
    this.initials = initials;
  }

  public String getDisplayName() {
    return displayName;
  }

  public void setDisplayName(String displayName) {
    this.displayName = displayName;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    Account account = (Account) o;
    return id == account.id;
  }

  @Override
  public int hashCode() {
    return Objects.hash(id);
  }
}
