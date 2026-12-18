package de.mephisto.vpin.connectors.mania.model;

import java.util.HashMap;
import java.util.Map;

/**
 * Rarity counters of a ROM: players with at least one achievement and per achievement key the number of players
 * that unlocked it.
 */
public class AchievementRarity {
  public String rom;
  public int players;
  public Map<String, Integer> counts = new HashMap<>();
}
