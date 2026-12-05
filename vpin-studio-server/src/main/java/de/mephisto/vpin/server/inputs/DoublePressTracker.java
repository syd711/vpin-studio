package de.mephisto.vpin.server.inputs;

import java.util.HashMap;
import java.util.Map;

/**
 * Detects keys that are pressed twice within a given interval.
 * The second press of a pair consumes it: a third press starts a new pair instead of triggering again.
 */
public class DoublePressTracker {

  private final Map<String, Long> lastPresses = new HashMap<>();

  /**
   * Registers a key press and returns true if it completes a double press.
   */
  public synchronized boolean registerPress(String key, long now, long intervalMs) {
    Long last = lastPresses.get(key);
    if (last != null && (now - last) <= intervalMs) {
      lastPresses.remove(key);
      return true;
    }
    lastPresses.put(key, now);
    return false;
  }

  public synchronized void clear() {
    lastPresses.clear();
  }
}
