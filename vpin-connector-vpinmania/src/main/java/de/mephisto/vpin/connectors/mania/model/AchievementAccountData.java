package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.List;

/**
 * All achievement data of an account (restore, web views).
 */
public class AchievementAccountData {
  public String accountUuid;
  public AchievementSummary summary;
  public List<AchievementUnlock> unlocks = new ArrayList<>();
  public List<AchievementProgress> progress = new ArrayList<>();
}
