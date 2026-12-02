package de.mephisto.vpin.server.listeners;

public enum EventOrigin {
  INITIAL_SCAN,
  TABLE_SCAN,
  TABLE_EXIT_EVENT,
  TABLE_LAUNCH_EVENT,
  FRONTEND_LAUNCH_EVENT,
  USER_INITIATED,
  BOT_CMD,
  DISCORD_COMPETITION_UPDATE,
  COMPETITION_UPDATE,
  MANIA_SYNC,
  /** a highscore file (nvram, VPReg.stg, fpRAM) has been written, scanned once no emulator is running */
  HIGHSCORE_FILE_CHANGE
}
