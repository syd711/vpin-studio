package de.mephisto.vpin.restclient.emulators;

import de.mephisto.vpin.restclient.frontend.EmulatorType;

/**
 * Alternative creation templates for an emulator type, used when one type needs differently configured emulators.
 */
public enum EmulatorTemplate {
  /**
   * VPX 10.9 next to an existing 10.8 installation, see https://www.nailbuster.com/wikipinup/doku.php?id=vpinball109
   */
  VPX_109(EmulatorType.VisualPinball, "Visual Pinball X 10.9");

  private final EmulatorType emulatorType;
  private final String label;

  EmulatorTemplate(EmulatorType emulatorType, String label) {
    this.emulatorType = emulatorType;
    this.label = label;
  }

  public EmulatorType getEmulatorType() {
    return emulatorType;
  }

  public String getLabel() {
    return label;
  }
}
