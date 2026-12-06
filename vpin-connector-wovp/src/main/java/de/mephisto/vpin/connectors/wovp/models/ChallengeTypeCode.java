package de.mephisto.vpin.connectors.wovp.models;

import com.fasterxml.jackson.annotation.JsonAlias;

public enum ChallengeTypeCode {
  season, extra,
  /**
   * "ko_battle_royale" is the newer code for the same KO tournament mode.
   */
  @JsonAlias("ko_battle_royale")
  tournament,
  monthly_contracts
}
