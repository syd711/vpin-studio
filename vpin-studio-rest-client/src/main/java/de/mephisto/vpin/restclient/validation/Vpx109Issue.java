package de.mephisto.vpin.restclient.validation;

/**
 * What of a table does not work with the plugins of VPX 10.9, the options of
 * {@link GameValidationCode#CODE_VPX109_UNSUPPORTED}: the name of the issue, optionally followed by
 * {@link #DETAIL_SEPARATOR} and a detail.
 */
public enum Vpx109Issue {
  /** PAC colorizations, there is no plugin for them: they must be converted to .pal and .vni files */
  PAC,
  /** the B2S plugin only loads .directb2s files */
  B2SPRO,
  /** the PinMAME plugin has no PinSound mode */
  PINSOUND,
  /** the PinMAME plugin does not support the NVOffset of the script, detail: the offset */
  NVOFFSET,
  /** the screens.pup positions screens on each other in a loop, detail: the loop */
  PUP_CUSTOMPOS_LOOP,
  /** the script uses VPinSPA.Controller, which the PinMAME plugin does not replace */
  VPINSPA,
  /** several backglass plugins are enabled for the table, only one of them can show the backglass */
  BACKGLASS_PLUGIN_CONFLICT,
  /** the table ini enables a backglass plugin that is not installed and disables the other ones, detail: the plugin */
  BACKGLASS_PLUGIN_MISSING,
  /** the B2S plugin does not read the screen res file of the table */
  RES_FILE,
  /** the PUP pack hides the DMD, its position is known from VPX 10.8 or has been detected on the media of the pack */
  PUP_DMD,
  /** the DMD has been placed on a dark area of the PUP pack without clear edges, its position should be checked */
  PUP_DMD_UNCERTAIN,
  /** the Nixie plugin ignores the layout file of the table, detail: the number of the invalid line, 0 if it has no layout */
  NIX_INVALID,
  /** the ROM is only played by the VPMU plugin, which is not installed for the emulator */
  VPMU_PLUGIN_MISSING,
  /** the ROM is only played by the VPMU plugin, which is disabled for the emulator or the table */
  VPMU_PLUGIN_DISABLED,
  /** the script loads the system script of the machine itself, VPMU will drop the support for it. Detail: the script */
  VPMU_OLD_SCRIPT,
  /** the plugin of VPX has no layout for the video screen of the machine, detail: its size, e.g. 1360x768 */
  VPMU_NO_LAYOUT;

  public static final String DETAIL_SEPARATOR = ":";

  public String withDetail(String detail) {
    return name() + DETAIL_SEPARATOR + detail;
  }

  /**
   * @return the issue of the option, null if it is unknown (newer server)
   */
  public static Vpx109Issue fromOption(String option) {
    for (Vpx109Issue issue : values()) {
      if (option != null && (option.equals(issue.name()) || option.startsWith(issue.name() + DETAIL_SEPARATOR))) {
        return issue;
      }
    }
    return null;
  }

  /**
   * @return the detail of the option, empty if it has none
   */
  public static String getDetail(String option) {
    int index = option != null ? option.indexOf(DETAIL_SEPARATOR) : -1;
    return index >= 0 ? option.substring(index + DETAIL_SEPARATOR.length()) : "";
  }
}
