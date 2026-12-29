package de.mephisto.vpin.ui.components.screens;

import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayWindow;

/**
 * Navigation model of the Screens view: selects the window of VPX 10.9 and only shows the screens of VPX.
 *
 * @param iniPath the VPinballX.ini of the window, VPX installations may share it
 */
public record VpxWindowTarget(String iniPath, DisplayWindow window) {
}
