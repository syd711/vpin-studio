package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Batch of achievement data of one account sent by a cabinet.
 */
public class AchievementSync {
  public List<AchievementUnlock> unlocks = new ArrayList<>();
  public List<AchievementProgress> progress = new ArrayList<>();
  public AchievementSummary summary;
}
