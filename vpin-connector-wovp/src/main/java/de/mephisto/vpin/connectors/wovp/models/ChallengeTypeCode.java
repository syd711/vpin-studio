package de.mephisto.vpin.connectors.wovp.models;

public enum ChallengeTypeCode {
  season, extra, tournament, monthly_contracts,
  /**
   * Not supported yet, challenges of this type are filtered out by {@link de.mephisto.vpin.connectors.wovp.Wovp#getChallenges(boolean)}.
   */
  ko_battle_royale;

  public boolean isSupported() {
    return this != ko_battle_royale;
  }
}
