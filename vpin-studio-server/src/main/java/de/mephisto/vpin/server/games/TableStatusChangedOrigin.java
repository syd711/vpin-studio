package de.mephisto.vpin.server.games;

public enum TableStatusChangedOrigin {
  ORIGIN_POPPER, ORIGIN_VPS,
  /**
   * The table has been launched from the VPin Studio, the exit is detected by monitoring the emulator processes.
   */
  ORIGIN_STUDIO,
  /**
   * The table has been started outside of the VPin Studio in Standalone mode, e.g. by the frontend of VPX or its editor.
   */
  ORIGIN_EXTERNAL
}
