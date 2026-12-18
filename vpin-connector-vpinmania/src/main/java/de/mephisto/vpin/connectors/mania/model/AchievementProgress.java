package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;

/**
 * Achievement progress of an account on a ROM.
 */
public class AchievementProgress {
  public String rom;
  public int unlocked;
  public int total;
  public double percentage;
  public String vpsTableId;
  public String vpsVersionId;
  public String tableName;
  public Date updatedAt;
}
