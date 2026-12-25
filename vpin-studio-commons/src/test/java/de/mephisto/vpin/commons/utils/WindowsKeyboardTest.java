package de.mephisto.vpin.commons.utils;

import com.sun.jna.platform.win32.WinUser;
import de.mephisto.vpin.restclient.util.OSUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Only creates the inputs, no key is pressed.
 */
class WindowsKeyboardTest {

  @Test
  void createsInputs() {
    assumeTrue(OSUtil.isWindows());
    assertInput(WindowsKeyboard.createInput(0x19, false), 0, 0x19, 8);
    assertInput(WindowsKeyboard.createInput(0x19, true), 0, 0x19, 8 | 2);
    //extended keys, e.g. the right ctrl key
    assertInput(WindowsKeyboard.createInput(0x9D, false), 0, 0x1D, 8 | 1);
    assertInput(WindowsKeyboard.createInput(0xC5, true), 0x13, 0, 2);
  }

  private static void assertInput(WinUser.INPUT input, int virtualKey, int scanCode, int flags) {
    assertEquals(virtualKey, input.input.ki.wVk.intValue());
    assertEquals(scanCode, input.input.ki.wScan.intValue());
    assertEquals(flags, input.input.ki.dwFlags.intValue());
  }
}
