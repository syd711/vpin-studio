package de.mephisto.vpin.server.games;

import org.jspecify.annotations.NonNull;

public interface TableStatusChangedEvent {
  @NonNull
  Game getGame();

  TableStatusChangedOrigin getOrigin();

  long getEventAgeMs();

  /**
   * @return the time the event was created. The exit of a table may be processed after the launch of the next one, a listener
   * can compare the times to not reset the state of the next table.
   */
  static long getEventTime(@NonNull TableStatusChangedEvent event) {
    return System.currentTimeMillis() - event.getEventAgeMs();
  }

  /**
   * @return false for the exit event of a table whose emulator never showed up, so the table has not been played
   */
  default boolean isEmulatorStarted() {
    return true;
  }
}