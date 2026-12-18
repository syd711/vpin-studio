package de.mephisto.vpin.connectors.mania.model;

/**
 * A channel of a Discord server that has challenges, or that the user opted out of.
 */
public class DiscordChannel {
  private String channelId;
  private String name;
  private int runningChallenges;
  private int challenges;
  private boolean optedOut;

  public String getChannelId() {
    return channelId;
  }

  public void setChannelId(String channelId) {
    this.channelId = channelId;
  }

  /**
   * The channel name (without "#"), null if the channel is unknown (e.g. deleted).
   */
  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public int getRunningChallenges() {
    return runningChallenges;
  }

  public void setRunningChallenges(int runningChallenges) {
    this.runningChallenges = runningChallenges;
  }

  /**
   * The number of all challenges of the channel, including finished and canceled ones.
   */
  public int getChallenges() {
    return challenges;
  }

  public void setChallenges(int challenges) {
    this.challenges = challenges;
  }

  /**
   * True if the user opted out of the challenges of this channel (a server opt-out is not reflected here).
   */
  public boolean isOptedOut() {
    return optedOut;
  }

  public void setOptedOut(boolean optedOut) {
    this.optedOut = optedOut;
  }
}
