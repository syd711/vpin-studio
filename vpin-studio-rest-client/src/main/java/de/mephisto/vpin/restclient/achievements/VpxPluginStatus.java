package de.mephisto.vpin.restclient.achievements;

/**
 * State of the VPX plugins (score-server + patched PinMAME plugin) used for the live tracking of the achievements.
 */
public class VpxPluginStatus {
  public static final String DISABLED = "disabled";
  public static final String NOT_SUPPORTED = "not_supported";
  public static final String VPX_NOT_FOUND = "vpx_not_found";
  public static final String VPX_OLD = "vpx_old";
  public static final String NO_BUILD = "no_build";
  public static final String REBUILD_NEEDED = "rebuild_needed";
  /** the plugin build requires a newer VPX (build) than the installed one, see {@link #requiredVpxVersion} */
  public static final String VPX_UPDATE_NEEDED = "vpx_update_needed";
  /** the user disabled a plugin in VPX, the Studio does not enable it again on its own */
  public static final String DISABLED_IN_VPX = "disabled_in_vpx";
  public static final String BUSY = "busy";
  public static final String FAILED = "failed";
  public static final String READY = "ready";

  /** one of the constants above */
  public String state = DISABLED;
  /** the plugins are installed and enabled */
  public boolean ready;
  /** the plugin files are present in the VPX plugins folder (enabled or not), offers the uninstall */
  public boolean installed;
  /** the score-server plugin is connected right now (a table is played) */
  public boolean connected;
  /** English details for the states failed and rebuild_needed */
  public String detail;
  public String vpxVersion;
  public String vpxFolder;
  /** tag of the installed plugin build, e.g. vpx-plugins-10.8.1-af26b2d-r3 */
  public String installedTag;
  /** the VPX version the newest plugin build requires (state vpx_update_needed), e.g. 10.8.1.5436 */
  public String requiredVpxVersion;

  /** the plugins are installed in another VPX installation than the one of the table */
  public static final String UNTRACKED_OTHER_VPX = "other_vpx";
  /** the table uses VPinMAME: PinMAME plugin disabled, or a backglass without the B2S plugin */
  public static final String UNTRACKED_VPINMAME = "vpinmame";
  /** the last launched table if it is not tracked live, otherwise null */
  public String untrackedTable;
  /** one of the UNTRACKED_ constants, null if the last table is tracked live */
  public String untrackedReason;
}
