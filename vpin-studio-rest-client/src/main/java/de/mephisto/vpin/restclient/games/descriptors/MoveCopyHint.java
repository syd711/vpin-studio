package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

/**
 * A hint shown in the move/copy dialog, localized by the client: {@code tables.table_move_copy.hint.<code>} with
 * the given arguments.
 */
public class MoveCopyHint {
  /**
   * A VPX plugin the tables need is not enabled in the VPinballX.ini of the target, args: plugin name, tables.
   */
  public static final String PLUGIN_DISABLED = "plugin_disabled";
  /**
   * PAC colorizations are not supported by the VPX plugins, args: tables.
   */
  public static final String PAC_FILES = "pac_files";
  /**
   * PUP packs have to be set up once for the screen layout, args: tables.
   */
  public static final String PUP_PACK_SETUP = "pup_pack_setup";
  /**
   * The B2S plugin needs the DMD to be added per backglass, args: tables.
   */
  public static final String B2S_DMD_SETUP = "b2s_dmd_setup";
  /**
   * The B2S plugin of VPX only loads .directb2s files, args: tables.
   */
  public static final String B2SPRO_PLUGIN = "b2spro_plugin";
  /**
   * The DmdDevice.ini position is only used by the legacy VPinMAME/DMDExt, args: tables.
   */
  public static final String DMDDEVICE_INI = "dmddevice_ini";
  /**
   * The tables use the VPinMAME sound mode PinSound, which the PinMAME plugin of VPX 10.9 does not have, args: tables.
   */
  public static final String PINSOUND = "pinsound";
  /**
   * The screens.pup of the PUP packs positions screens on each other in a loop, args: tables with the loop.
   */
  public static final String PUP_CUSTOMPOS_LOOP = "pup_custompos_loop";
  /**
   * The tables use VPinSPA.Controller, which the PinMAME plugin of VPX 10.9 does not replace, args: tables.
   */
  public static final String VPINSPA = "vpinspa";
  /**
   * The tables have their own launch settings in the frontend (AltRunMode, LaunchCustomVar), args: tables.
   */
  public static final String LAUNCH_SETTINGS = "launch_settings";
  /**
   * The tables have a B2S screen res file (.res), which the B2S plugin of VPX 10.9 does not read, args: tables.
   */
  public static final String RES_FILE = "res_file";
  /**
   * Files of the tables get paths that are too long for VPX at the target, args: max length, tables with their longest.
   */
  public static final String PATH_TOO_LONG = "path_too_long";
  /**
   * The PINemHi leaderboard does not support the VPX 10.9 plugins, no args.
   */
  public static final String PINEMHI_UNSUPPORTED = "pinemhi_unsupported";
  /**
   * The VPinballX.ini of the target could not be found, so the plugins have not been checked, no args.
   */
  public static final String NO_VPX_INI = "no_vpx_ini";
  /**
   * The target emulator has no media folder in the frontend, the frontend media is not copied, no args.
   */
  public static final String NO_MEDIA_FOLDER = "no_media_folder";
  /**
   * With "skip VPinMAME files", the ALT sound / colorization stays in the VPinMAME folder, which the plugins of VPX 10.9
   * only read if their folder is set in the VPinballX.ini, args: tables.
   */
  public static final String SKIP_PINMAME_PLUGIN_FOLDERS = "skip_pinmame_plugin_folders";

  private String code;
  private List<String> args = new ArrayList<>();

  public MoveCopyHint() {
  }

  public MoveCopyHint(String code, String... args) {
    this.code = code;
    this.args = new ArrayList<>(List.of(args));
  }

  public String getCode() {
    return code;
  }

  public void setCode(String code) {
    this.code = code;
  }

  public List<String> getArgs() {
    return args;
  }

  public void setArgs(List<String> args) {
    this.args = args;
  }
}
