package de.mephisto.vpin.restclient.doftester;

/**
 * Events of the VPin Studio server that can fire a custom DOF event.
 * Events with notifications are shown after the table has been exited, the custom DOF events are delayed the same way,
 * because DOF can not be used by two applications at the same time.
 */
public enum ServerEventType {
  SERVER_STARTED(false),
  FRONTEND_LAUNCHED(false),
  TABLE_EXITED(true),
  HIGHSCORE_CHANGED(true),
  HIGHSCORE_FIRST_PLACE(true),
  DISCORD_SCORE_POSTED(true),
  ISCORED_SCORE_POSTED(true),
  COMPETITION_STARTED(true),
  COMPETITION_FINISHED(true),
  ACHIEVEMENT_UNLOCKED(true),
  BADGE_EARNED(true),
  LEVEL_UP(true),
  ACTIVE_PLAYER_CHANGED(false);

  private final boolean tableSupported;

  ServerEventType(boolean tableSupported) {
    this.tableSupported = tableSupported;
  }

  /**
   * @return true if the event belongs to a table, so that a custom event can be limited to one table
   */
  public boolean isTableSupported() {
    return tableSupported;
  }
}
