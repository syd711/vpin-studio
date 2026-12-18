package de.mephisto.vpin.connectors.mania.model;

/**
 * Result of an achievement sync or import.
 */
public class AchievementSyncResponse {
  public boolean success;
  public String message;
  public int storedUnlocks;
  public int storedProgress;
}
