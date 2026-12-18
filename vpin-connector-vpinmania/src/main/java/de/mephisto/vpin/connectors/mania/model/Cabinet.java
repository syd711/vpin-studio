package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;
import java.util.Objects;

public class Cabinet {
  private Date creationDate;
  private long id;
  private String displayName;
  private String uuid;
  private CabinetStatus status = new CabinetStatus();
  private CabinetSettings settings = new CabinetSettings();

  public String getUuid() {
    return uuid;
  }

  public void setUuid(String uuid) {
    this.uuid = uuid;
  }

  public CabinetStatus getStatus() {
    return status;
  }

  public void setStatus(CabinetStatus status) {
    this.status = status;
  }

  public CabinetSettings getSettings() {
    if (settings == null) {
      settings = new CabinetSettings();
    }
    return settings;
  }

  public void setSettings(CabinetSettings settings) {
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
    Cabinet cabinet = (Cabinet) o;
    return id == cabinet.id;
  }

  @Override
  public int hashCode() {
    return Objects.hash(id);
  }
}
