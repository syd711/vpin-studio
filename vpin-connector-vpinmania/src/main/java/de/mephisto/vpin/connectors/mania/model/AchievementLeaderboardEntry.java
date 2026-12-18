package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;

/**
 * Row of an achievement leaderboard. Global boards use {@code count}, ROM boards unlocked/total/percentage.
 */
public class AchievementLeaderboardEntry {
  public int rank;
  public String accountUuid;
  public String displayName;
  public String initials;
  public int level;
  public String selectedBadge;
  public int count;
  public int unlocked;
  public int total;
  public double percentage;
  public Date updatedAt;
}
