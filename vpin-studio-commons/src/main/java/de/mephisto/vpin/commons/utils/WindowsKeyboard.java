package de.mephisto.vpin.commons.utils;

import com.sun.jna.platform.win32.BaseTSD;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import org.jspecify.annotations.NonNull;

import java.util.List;

/**
 * Presses keys by their scan code: VPX binds the position of a key, which does not depend on the keyboard layout.
 */
public class WindowsKeyboard {
  private static final int DIK_NUM_LOCK = 0x45;
  private static final int DIK_PAUSE = 0xC5;
  private static final int VK_PAUSE = 0x13;
  private static final int VK_NUM_LOCK = 0x90;

  /** the game controller polls the keyboard every 50 ms */
  private static final long POLL_MARGIN_MS = 150;

  private static volatile boolean pressing;
  private static volatile long lastPress = -1;

  private WindowsKeyboard() {
  }

  /**
   * @return true if keyboard events may have been caused by {@link #press(List, long)} and not by the player
   */
  public static boolean isPressing() {
    return pressing || (lastPress != -1 && System.nanoTime() / 1_000_000 - lastPress < POLL_MARGIN_MS);
  }

  /**
   * @param scanCodes the DirectInput codes of the keys to press together
   */
  public static void press(@NonNull List<Integer> scanCodes, long durationMs) throws InterruptedException {
    int pressed = 0;
    pressing = true;
    try {
      for (int scanCode : scanCodes) {
        send(scanCode, false);
        pressed++;
      }
      Thread.sleep(durationMs);
    }
    finally {
      while (pressed > 0) {
        send(scanCodes.get(--pressed), true);
      }
      lastPress = System.nanoTime() / 1_000_000;
      pressing = false;
    }
  }

  private static void send(int scanCode, boolean release) {
    WinUser.INPUT input = createInput(scanCode, release);
    WinDef.DWORD sent = User32.INSTANCE.SendInput(new WinDef.DWORD(1), (WinUser.INPUT[]) input.toArray(1), input.size());
    if (sent.intValue() != 1 && !release) {
      throw new IllegalStateException("Windows did not accept the key 0x" + Integer.toHexString(scanCode));
    }
  }

  static WinUser.@NonNull INPUT createInput(int scanCode, boolean release) {
    int virtualKey = switch (scanCode) {
      // these two share their scan code
      case DIK_PAUSE -> VK_PAUSE;
      case DIK_NUM_LOCK -> VK_NUM_LOCK;
      default -> 0;
    };
    int flags = release ? WinUser.KEYBDINPUT.KEYEVENTF_KEYUP : 0;
    if (virtualKey == 0) {
      flags |= WinUser.KEYBDINPUT.KEYEVENTF_SCANCODE;
      if ((scanCode & 0x80) != 0) {
        flags |= WinUser.KEYBDINPUT.KEYEVENTF_EXTENDEDKEY;
      }
    }

    WinUser.INPUT input = new WinUser.INPUT();
    input.type = new WinDef.DWORD(WinUser.INPUT.INPUT_KEYBOARD);
    input.input.setType("ki");
    input.input.ki.wVk = new WinDef.WORD(virtualKey);
    input.input.ki.wScan = new WinDef.WORD(virtualKey == 0 ? scanCode & 0x7F : 0);
    input.input.ki.dwFlags = new WinDef.DWORD(flags);
    input.input.ki.time = new WinDef.DWORD(0);
    input.input.ki.dwExtraInfo = new BaseTSD.ULONG_PTR(0);
    return input;
  }
}
