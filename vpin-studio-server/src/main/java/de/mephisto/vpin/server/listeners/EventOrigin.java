package de.mephisto.vpin.server.listeners;

public enum EventOrigin {
  INITIAL_SCAN,
  TABLE_SCAN,
  TABLE_EXIT_EVENT,
  TABLE_LAUNCH_EVENT,
  FRONTEND_LAUNCH_EVENT,
  USER_INITIATED,
  DISCORD_COMPETITION_UPDATE,
  COMPETITION_UPDATE,
  MANIA_SYNC,
  /** a highscore file (nvram, VPReg.stg, fpRAM) has been written, scanned once no emulator is running */
  HIGHSCORE_FILE_CHANGE;

  /**
   * @return true for the scans after a game, new scores have most likely been made in it
   */
  public boolean isAfterGame() {
    return this == TABLE_EXIT_EVENT || this == HIGHSCORE_FILE_CHANGE;
  }

  /**
   * @return true for all scans that are triggered by playing tables, false for the ones triggered by the management of
   * tables (uploads, restored backups, changed ROM names, ...), which find scores that have been made some time ago
   */
  public boolean isPlayRelated() {
    // COMPETITION_UPDATE: the scan for a screenshot during the game
    return isAfterGame() || this == TABLE_LAUNCH_EVENT || this == FRONTEND_LAUNCH_EVENT || this == COMPETITION_UPDATE;
  }
}
