package de.mephisto.vpin.restclient.system;

public class FeaturesInfo {

  public boolean MANIA_ENABLED = true;
  public boolean MANIA_SOCIAL_ENABLED = true;
  public boolean ISCORED_ENABLED = true;
  /** Whether competitions are supported by the frontend */
  public boolean COMPETITIONS_ENABLED = true;

  public boolean NOTIFICATIONS_ENABLED = true;
  public boolean HIGHSCORE_MONITORING = true;

  public boolean VP_UNIVERSE = true;
  public boolean VP_FORUMS = true;

  public boolean DROP_IN_FOLDER = true;
  public boolean DMD_DEVICE_INI = true;
  /** Whether VPinMAME keeps its options in the Windows registry */
  public boolean VPINMAME_OPTIONS = true;

  public boolean RECORDER = true;
  public boolean RES_EDITOR = true;
  public boolean SCREEN_VALIDATOR = false;

  public boolean TABLES_SECONDARY_TOOLBAR = true;

  /** Whether ratings are supported */
  public boolean RATINGS = true;

  public boolean PLAYLIST_ENABLED = true;
  public boolean PLAYLIST_MANAGER = true;
  public boolean PLAYLIST_EXTENDED = true;
  public boolean PLAYLIST_CRUD = true;

  /** Whether Import and Export button are visible in TemplateEditor  */
  public boolean TEMPLATE_EDITOR_IMPORT_EXPORT = true;

  public boolean BACKUPS_ENABLED = true; //highscore restore is missing!

  public boolean SCREEN_MANAGER_ENABLED = true;
  public boolean DOF_TESTER_ENABLED = true;

  /* Whether Emulator configs are supported or not */
  public boolean EMULATORS_ENABLED = true;
  /* Not only supporting multiple emulators, also possible to create / delete emulators */
  public boolean EMULATORS_CRUD = true;

  public boolean WEBHOOKS_ENABLED = true;

  /** Whether medias are supported by the frontend */
  public boolean MEDIA_ENABLED = true;
  /** Whether a media cache is supported by the frontend */
  public boolean MEDIA_CACHE = true;

  /** Whether puppacks are supported by the frontend */
  public boolean PUPPACKS_ENABLED = true;

  /** Whether statistics are recorded by the frontend */
  public boolean STATISTICS_ENABLED = true;

  /** Whether the frontend has controls, the keys to show the media of its screens */
  public boolean CONTROLS_ENABLED = true;

  /** Whether the pause menu preferences are available */
  public boolean PAUSE_MENU_ENABLED = true;

  /** Whether the overlay preferences are available */
  public boolean OVERLAY_ENABLED = true;

  public boolean FIELDS_STANDARD = true;
  public boolean FIELDS_EXTENDED = true;

  /** Whether frontend support statuses active / inactive */
  public boolean STATUSES = true;
  /** Whether frontend support STATUSES + additional popper status (MATURE + WIP) */
  public boolean STATUS_EXTENDED = true;

  /** Specific flag for standalone mode */
  public boolean NVRAM_PARSING_USE_PINEMHI = true;
  public boolean NVRAM_PARSING_USE_JAVAMAPS = true;
  public boolean NVRAM_PARSING_USE_SUPERHAC = true;

  /** Specific flag for standalone mode */
  public boolean IS_STANDALONE = false;

  public boolean VPXZ_ENABLED  = true;
  public boolean FP_HIGHSCORES_ENABLED  = true;

  /** Whether VPMU is available: the component, its VPX plugin and the creation of ROMs */
  public boolean VPMU_ENABLED = true;

  /** Whether rom2altsound is available: the component and the creation of ALT sounds from ROMs */
  public boolean ROM2ALTSOUND_ENABLED = true;

  /** Whether the components that only exist for Windows can be installed: VPinMAME, B2S server, Freezy, FlexDMD, DOF, DOFLinx */
  public boolean WINDOWS_COMPONENTS_ENABLED = true;

  /**
   * Turns off the features that depend on Windows-only tools or APIs:
   * the recorder (ffmpeg gdigrab/ddagrab), PINemHi, the DOF tester (DirectOutput COM),
   * DmdDevice.ini (dmdext), the highscore monitor, which detects running tables by window title,
   * the VPinMAME options, which live in the registry, and the components that only exist for Windows.
   *
   * @param linux true for Linux, VPMU has a package for it, but none for macOS
   */
  public void disableWindowsOnlyFeatures(boolean linux) {
    RECORDER = false;
    NVRAM_PARSING_USE_PINEMHI = false;
    DOF_TESTER_ENABLED = false;
    DMD_DEVICE_INI = false;
    HIGHSCORE_MONITORING = false;
    VPINMAME_OPTIONS = false;
    WINDOWS_COMPONENTS_ENABLED = false;
    ROM2ALTSOUND_ENABLED = false;
    if (!linux) {
      VPMU_ENABLED = false;
    }
  }
}
