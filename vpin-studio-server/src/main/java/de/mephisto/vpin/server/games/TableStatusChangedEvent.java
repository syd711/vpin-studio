package de.mephisto.vpin.server.games;

import org.jspecify.annotations.NonNull;

public interface TableStatusChangedEvent {
  @NonNull
  Game getGame();

  TableStatusChangedOrigin getOrigin();

  long getEventAgeMs();

  /**
   * @return false for the exit event of a table whose emulator never showed up, so the table has not been played
   */
  default boolean isEmulatorStarted() {
    return true;
  }
}