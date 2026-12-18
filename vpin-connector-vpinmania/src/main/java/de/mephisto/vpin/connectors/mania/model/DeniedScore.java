package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;

public class DeniedScore {
  private long id;
  private Date deniedDate;
  private String deniedByAccountUuid;
  private String initials;
  private String vpsTableId;
  private String vpsVersionId;
  private String tableName;
  private long score;

  public String getDeniedByAccountUuid() {
    return deniedByAccountUuid;
  }

  public void setDeniedByAccountUuid(String deniedByAccountUuid) {
    this.deniedByAccountUuid = deniedByAccountUuid;
  }

  public long getId() {
    return id;
  }

  public void setId(long id) {
    this.id = id;
  }

  public Date getDeniedDate() {
    return deniedDate;
  }

  public void setDeniedDate(Date deniedDate) {
    this.deniedDate = deniedDate;
  }

  public String getInitials() {
    return initials;
  }

  public void setInitials(String initials) {
    this.initials = initials;
  }

  public String getVpsTableId() {
    return vpsTableId;
  }

  public void setVpsTableId(String vpsTableId) {
    this.vpsTableId = vpsTableId;
  }

  public String getVpsVersionId() {
    return vpsVersionId;
  }

  public void setVpsVersionId(String vpsVersionId) {
    this.vpsVersionId = vpsVersionId;
  }

  public String getTableName() {
    return tableName;
  }

  public void setTableName(String tableName) {
    this.tableName = tableName;
  }

  public long getScore() {
    return score;
  }

  public void setScore(long score) {
    this.score = score;
  }
}
