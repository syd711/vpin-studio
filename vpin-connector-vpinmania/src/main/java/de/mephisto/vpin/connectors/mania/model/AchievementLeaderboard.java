package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.List;

/**
 * An achievement leaderboard (global or per ROM) with the requesting account's own rank.
 */
public class AchievementLeaderboard {
  public String rom;
  public String tableName;
  public String vpsTableId;
  /** number of achievements of the ROM (ROM boards) */
  public int total;
  /** number of players on the board */
  public int players;
  public List<AchievementLeaderboardEntry> entries = new ArrayList<>();
  public Integer ownRank;
  public AchievementLeaderboardEntry ownEntry;
}
