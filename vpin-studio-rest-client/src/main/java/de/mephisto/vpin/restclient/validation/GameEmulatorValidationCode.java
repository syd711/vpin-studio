package de.mephisto.vpin.restclient.validation;

public interface GameEmulatorValidationCode {
  int CODE_NO_INSTALLATION_DIRECTORY = 1;
  int CODE_NO_GAME_EXTENSION = 2;
  int CODE_NO_GAMES_FOLDER = 3;
  int CODE_INVALID_ROMS_FOLDER = 4;
  int CODE_INVALID_MEDIA_FOLDER = 5;
  int CODE_NO_GAMES_FOUND = 6;
  /** VPinballX.ini check (VpxSettingsCheck), option: the unresolved value */
  int CODE_VPX_LAUNCH_OPTION_UNRESOLVED = 7;
  /** options: the PinMAMEPath, the VPinMAME folder to use instead (only if there is one with ROMs) */
  int CODE_VPX_PINMAME_PATH_MISSING = 8;
  /** options: the PUPFolder, the PinUP installation folder */
  int CODE_VPX_PUP_FOLDER_MISMATCH = 9;
  /** option: the PinUP installation folder */
  int CODE_VPX_PUP_FOLDER_UNSET = 10;
  /** the VR mode starts a VPX 10.9 build without VR support, option: the executable */
  int CODE_VR_NOT_SUPPORTED = 11;
}
