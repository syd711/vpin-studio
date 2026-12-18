package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Achievement summary of an account (level, badges).
 */
public class AchievementSummary {
  public int uniqueCount;
  public int level;
  public int prestige;
  public List<String> badges = new ArrayList<>();
  public String selectedBadge;
  public Date updatedAt;
}
