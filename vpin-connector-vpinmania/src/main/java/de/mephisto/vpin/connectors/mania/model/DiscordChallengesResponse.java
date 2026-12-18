package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.List;

public class DiscordChallengesResponse {
  private List<DiscordChallenge> challenges = new ArrayList<>();
  private List<DiscordChallengeOptOut> optOuts = new ArrayList<>();

  public List<DiscordChallenge> getChallenges() {
    return challenges;
  }

  public void setChallenges(List<DiscordChallenge> challenges) {
    this.challenges = challenges;
  }

  public List<DiscordChallengeOptOut> getOptOuts() {
    return optOuts;
  }

  public void setOptOuts(List<DiscordChallengeOptOut> optOuts) {
    this.optOuts = optOuts;
  }
}
