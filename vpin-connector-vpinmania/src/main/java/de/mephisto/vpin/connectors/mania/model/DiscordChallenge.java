package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;

/**
 * A challenge created on a Discord server via "/challenge create", including the score of the current user.
 */
public class DiscordChallenge {
  public static final String STATUS_RUNNING = "running";
  public static final String STATUS_FINISHED = "finished";
  public static final String STATUS_CANCELED = "canceled";

  private long id;
  private String guildId;
  private String channelId;
  private String messageUrl;
  private String vpsTableId;
  private String vpsVersionId;
  private String tableName;
  private String versionLabel;
  private String imageUrl;
  private Date startsAt;
  private Date endsAt;
  private String status;
  private int participants;
  private Long score;
  private String scoreText;
  private Integer position;
  private boolean optedOut;

  public long getId() {
    return id;
  }

  public void setId(long id) {
    this.id = id;
  }

  public String getGuildId() {
    return guildId;
  }

  public void setGuildId(String guildId) {
    this.guildId = guildId;
  }

  public String getChannelId() {
    return channelId;
  }

  public void setChannelId(String channelId) {
    this.channelId = channelId;
  }

  public String getMessageUrl() {
    return messageUrl;
  }

  public void setMessageUrl(String messageUrl) {
    this.messageUrl = messageUrl;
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

  public String getVersionLabel() {
    return versionLabel;
  }

  public void setVersionLabel(String versionLabel) {
    this.versionLabel = versionLabel;
  }

  public String getImageUrl() {
    return imageUrl;
  }

  public void setImageUrl(String imageUrl) {
    this.imageUrl = imageUrl;
  }

  public Date getStartsAt() {
    return startsAt;
  }

  public void setStartsAt(Date startsAt) {
    this.startsAt = startsAt;
  }

  /**
   * The end of the challenge, null for a running challenge without end date (it runs until it is finished via "/challenge finish").
   */
  public Date getEndsAt() {
    return endsAt;
  }

  public void setEndsAt(Date endsAt) {
    this.endsAt = endsAt;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public boolean isRunning() {
    return STATUS_RUNNING.equals(status);
  }

  public int getParticipants() {
    return participants;
  }

  public void setParticipants(int participants) {
    this.participants = participants;
  }

  /**
   * The best score of the user, null if the user has no score in this challenge.
   */
  public Long getScore() {
    return score;
  }

  public void setScore(Long score) {
    this.score = score;
  }

  public String getScoreText() {
    return scoreText;
  }

  public void setScoreText(String scoreText) {
    this.scoreText = scoreText;
  }

  /**
   * The leaderboard position of the best score of the user, null if the user has no score in this challenge.
   */
  public Integer getPosition() {
    return position;
  }

  public void setPosition(Integer position) {
    this.position = position;
  }

  public boolean isOptedOut() {
    return optedOut;
  }

  public void setOptedOut(boolean optedOut) {
    this.optedOut = optedOut;
  }
}
