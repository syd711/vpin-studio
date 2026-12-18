package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.List;

public class DiscordChallengeOptOutResponse extends MessageResponse {
  private List<DiscordChallengeOptOut> optOuts = new ArrayList<>();

  public List<DiscordChallengeOptOut> getOptOuts() {
    return optOuts;
  }

  public void setOptOuts(List<DiscordChallengeOptOut> optOuts) {
    this.optOuts = optOuts;
  }
}
