package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;
import java.util.Objects;

/**
 * {
 * "accountId": 20,
 * "creationDate": "2024-07-19 15:03:04",
 * "score": 9999999999,
 * "scoreText": "123.123.123",
 * "initials": "CCC",
 * "displayName": "Demo-User-CCC",
 * "vpsTableId": "9f392dd4",
 * "vpsVersionId": "BBB"
 * },
 */
public class TableScoreDetails {
  private long accountId;
  private String accountUUID;
  private Date creationDate;
  private long score;
  private String scoreText;
  private String initials;
  private String displayName;
  private String vpsTableId;
  private String vpsVersionId;

  public String getAccountUUID() {
    return accountUUID;
  }

  public void setAccountUUID(String accountUUID) {
    this.accountUUID = accountUUID;
  }

  public long getAccountId() {
    return accountId;
  }

  public void setAccountId(long accountId) {
    this.accountId = accountId;
  }

  public Date getCreationDate() {
    return creationDate;
  }

  public void setCreationDate(Date creationDate) {
    this.creationDate = creationDate;
  }

  public long getScore() {
    return score;
  }

  public void setScore(long score) {
    this.score = score;
  }

  public String getScoreText() {
    return scoreText;
  }

  public void setScoreText(String scoreText) {
    this.scoreText = scoreText;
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

  public DeniedScore toDeniedScore(String accountUUID, String tableName) {
    DeniedScore deniedScore = new DeniedScore();
    deniedScore.setDeniedDate(new Date());
    deniedScore.setDeniedByAccountUuid(accountUUID);
    deniedScore.setTableName(tableName);
    deniedScore.setScore(this.getScore());
    deniedScore.setVpsTableId(this.getVpsTableId());
    deniedScore.setVpsVersionId(this.getVpsVersionId());
    deniedScore.setInitials(this.getInitials());
    return deniedScore;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    TableScoreDetails that = (TableScoreDetails) o;
    return accountId == that.accountId && Objects.equals(vpsTableId, that.vpsTableId) && Objects.equals(vpsVersionId, that.vpsVersionId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(accountId, vpsTableId, vpsVersionId);
  }
}
