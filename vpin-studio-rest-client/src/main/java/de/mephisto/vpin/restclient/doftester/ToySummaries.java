package de.mephisto.vpin.restclient.doftester;

import java.util.HashMap;
import java.util.Map;

public class ToySummaries {
  private Map<Integer, ToySummary> summaries = new HashMap<>();
  private String error;

  /**
   * The reason why no toys can be tested, e.g. a missing DOF installation, or null.
   */
  public String getError() {
    return error;
  }

  public void setError(String error) {
    this.error = error;
  }

  public Map<Integer, ToySummary> getSummaries() {
    return summaries;
  }

  public void setSummaries(Map<Integer, ToySummary> summaries) {
    this.summaries = summaries;
  }

  public ToySummary get(int gameId) {
    return summaries.get(gameId);
  }
}
