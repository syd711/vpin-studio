package de.mephisto.vpin.server.games;

public interface GameLifecycleListener {
  void gameCreated(int gameId);

  /**
   * Fired for every change of the game data, including internal bookkeeping (event logs, VPS update flags, launches).
   */
  void gameUpdated(int gameId);

  void gameDeleted(int gameId);

  /**
   * Fired when the user changed the game: game or table data saved, VPS link or version changed in VPin Studio
   * (or through the MCP tools). Fired in addition to {@link #gameUpdated(int)}.
   */
  default void gameEdited(int gameId) {
    //ignore
  }
}
