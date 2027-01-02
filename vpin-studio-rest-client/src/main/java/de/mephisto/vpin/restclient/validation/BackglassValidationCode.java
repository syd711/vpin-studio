package de.mephisto.vpin.restclient.validation;

public interface BackglassValidationCode {
  int CODE_NO_GAME = 1001;
  int CODE_NOT_RUN_AS_EXE = 1002;
  int CODE_B2SPRO_UNSUPPORTED = 1003;

  int CODE_NO_FULLDMD = 1010;
  int CODE_WRONG_FULLDMD_RATIO = 1011;
  /** VPX 10.9: the B2S plugin shows the DMD image on the score view, but no DMD has been placed on it */
  int CODE_NO_SCOREVIEW_DMD = 1012;
  /** VPX 10.9: the score view is hidden for the table and no DMD has been placed on the backglass image */
  int CODE_NO_VISIBLE_DMD = 1013;
  /** VPX 10.9: the DMD area was not or not clearly detected on the DMD image, its position should be checked */
  int CODE_DMD_POSITION_ESTIMATED = 1014;
}
