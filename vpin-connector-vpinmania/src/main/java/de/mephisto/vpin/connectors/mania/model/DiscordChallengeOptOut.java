package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;

/**
 * The user does not participate in the challenges of a Discord server, or of a single channel if channelId is set.
 */
public class DiscordChallengeOptOut {
  private String guildId;
  private String channelId;
  private Date creationDate;

  public String getGuildId() {
    return guildId;
  }

  public void setGuildId(String guildId) {
    this.guildId = guildId;
  }

  /**
   * The opted out channel, null if the whole server is opted out.
   */
  public String getChannelId() {
    return channelId;
  }

  public void setChannelId(String channelId) {
    this.channelId = channelId;
  }

  public boolean isServerWide() {
    return channelId == null;
  }

  public Date getCreationDate() {
    return creationDate;
  }

  public void setCreationDate(Date creationDate) {
    this.creationDate = creationDate;
  }
}
