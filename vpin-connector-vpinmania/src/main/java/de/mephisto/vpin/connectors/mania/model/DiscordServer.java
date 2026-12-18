package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.List;

/**
 * A Discord server with the VPin Mania bot that the user is a member of, with its challenge channels.
 */
public class DiscordServer {
  private String guildId;
  private String name;
  private String iconUrl;
  private boolean optedOut;
  private List<DiscordChannel> channels = new ArrayList<>();

  public String getGuildId() {
    return guildId;
  }

  public void setGuildId(String guildId) {
    this.guildId = guildId;
  }

  /**
   * The server name, null if the server is unknown (the bot left it, but the user still has an opt-out for it).
   */
  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getIconUrl() {
    return iconUrl;
  }

  public void setIconUrl(String iconUrl) {
    this.iconUrl = iconUrl;
  }

  /**
   * True if the user opted out of all challenges of this server.
   */
  public boolean isOptedOut() {
    return optedOut;
  }

  public void setOptedOut(boolean optedOut) {
    this.optedOut = optedOut;
  }

  public List<DiscordChannel> getChannels() {
    return channels;
  }

  public void setChannels(List<DiscordChannel> channels) {
    this.channels = channels;
  }

  /**
   * True if the user takes part in the challenges of the given channel, considering the server and the channel opt-out.
   */
  public boolean isParticipating(DiscordChannel channel) {
    return !optedOut && !channel.isOptedOut();
  }
}
