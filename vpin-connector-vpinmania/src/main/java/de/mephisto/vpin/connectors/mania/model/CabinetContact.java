package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;

public class CabinetContact {
  private Date creationDate;
  private String systemId;
  private String displayName;
  private String uuid;
  private CabinetStatus status = new CabinetStatus();

  public Date getCreationDate() {
    return creationDate;
  }

  public void setCreationDate(Date creationDate) {
    this.creationDate = creationDate;
  }

  public String getSystemId() {
    return systemId;
  }

  public void setSystemId(String systemId) {
    this.systemId = systemId;
  }

  public String getDisplayName() {
    return displayName;
  }

  public void setDisplayName(String displayName) {
    this.displayName = displayName;
  }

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
}
