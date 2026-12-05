package de.mephisto.vpin.connectors.wovp.patcher;

public enum WovpPatchStatus {
  /** The WoVP timers and the telemetry script have been added. */
  PATCHED,
  /** The table already contained the WoVP timers, its outdated telemetry script has been replaced by the current one. */
  UPDATED,
  /** The table already contains the WoVP timers and the current telemetry script, nothing has been changed. */
  ALREADY_PATCHED,
  /** The WoVP timers and the telemetry script have been removed. */
  UNPATCHED,
  /** The table does not contain any WoVP telemetry, nothing has been changed. */
  NOT_PATCHED,
  /** The patch could not be applied, see the message of the result. */
  FAILED
}
