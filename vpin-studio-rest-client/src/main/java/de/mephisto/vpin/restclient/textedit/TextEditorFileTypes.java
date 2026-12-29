package de.mephisto.vpin.restclient.textedit;

public enum TextEditorFileTypes {
  DmdDeviceIni, VPinballXIni, VPMAliasTxt, VBScript, DOFLinxINI, LOCAL_GAME_FILE,
  /** the alias.txt the PinMAME plugin of VPX 10.9 reads for a table, the file id is the table id */
  PinMameAliasTxt,
  /** the .info file (JSON) next to a table, the file id is the table id */
  TableInfo,
  /** the global screenres.txt of the B2S server */
  ScreenResTxt;

//  @Override
//  public String toString() {
//      return switch (this) {
//          case DmdDeviceIni -> "DmdDevice.ini";
//          case VPinballXIni -> "VPinballX.ini";
//          case VPMAliasTxt -> "VPMAlias.txt";
//          case VBScript -> "VB Script";
//          case DOFLinxINI -> "DOFLinx.INI";
//          case LOCAL_GAME_FILE -> "Local File";
//          default -> throw new UnsupportedOperationException("Invalid VPinFile");
//      };
//  }
}
