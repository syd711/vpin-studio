package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;
import java.util.Objects;

public class TableScore {
  private Date creationDate;
  private boolean creationDateUnknown;
  private long id;
  private long accountId;
  private String accountUUID;
  private String tableName;
  private long score;
  private String scoreText;
  private HighscoreType scoreType;
  private String scoreSource;
  private String vpsTableId;
  private String vpsVersionId;
  private int position;

  /**
   * The score already existed with the first scan of the table, the creation date is only the date of that scan.
   * Such scores are not counted for challenges.
   */
  public boolean isCreationDateUnknown() {
    return creationDateUnknown;
  }

  public void setCreationDateUnknown(boolean creationDateUnknown) {
    this.creationDateUnknown = creationDateUnknown;
  }

  public int getPosition() {
    return position;
  }

  public void setPosition(int position) {
    this.position = position;
  }

  public HighscoreType getScoreType() {
    return scoreType;
  }

  public void setScoreType(HighscoreType scoreType) {
    this.scoreType = scoreType;
  }

  public String getScoreSource() {
    return scoreSource;
  }

  public void setScoreSource(String scoreSource) {
    this.scoreSource = scoreSource;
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

  public long getAccountId() {
    return accountId;
  }

  public void setAccountId(long accountId) {
    this.accountId = accountId;
  }

  public String getAccountUUID() {
    return accountUUID;
  }

  public void setAccountUUID(String accountUUID) {
    this.accountUUID = accountUUID;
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

  public String getScoreText() {
    return scoreText;
  }

  public void setScoreText(String scoreText) {
    this.scoreText = scoreText;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    TableScore that = (TableScore) o;
    return accountId == that.accountId && score == that.score && Objects.equals(tableName, that.tableName) && Objects.equals(scoreText, that.scoreText) && scoreType == that.scoreType && Objects.equals(scoreSource, that.scoreSource) && Objects.equals(vpsTableId, that.vpsTableId) && Objects.equals(vpsVersionId, that.vpsVersionId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(accountId, tableName, score, scoreText, scoreType, scoreSource, vpsTableId, vpsVersionId);
  }

  @Override
  public String toString() {
    return "VPin Mania Score for table '" + getTableName() + "' (value: " + getScoreText() + ", account: " + accountId + ", vpsId: " + vpsTableId + ", vpsVersionId: " + vpsVersionId + ")";
  }
}
