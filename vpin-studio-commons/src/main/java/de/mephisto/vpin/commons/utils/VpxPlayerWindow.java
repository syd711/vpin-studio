package de.mephisto.vpin.commons.utils;

import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import de.mephisto.vpin.restclient.util.OSUtil;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Finds the playfield window of a running VPX table through the Win32 API.
 * <p>
 * Up to VPX 10.9 build 7447 the title was always "Visual Pinball Player". Newer builds only keep it for the built-in
 * frontend and use "[table file name] - Visual Pinball" otherwise. The VPX editor uses the same title for the
 * table that is edited, so the window class has to be checked for the new title.
 */
public class VpxPlayerWindow {
  private final static String PLAYER_TITLE = "Visual Pinball Player";
  private final static String TABLE_TITLE_SUFFIX = " - Visual Pinball";
  /**
   * The class of all VPX windows created with SDL, the class of the editor window is "VPinball".
   */
  private final static String PLAYER_WINDOW_CLASS = "VPPlayer";

  private VpxPlayerWindow() {
  }

  public static boolean isOpen() {
    return find() != null;
  }

  /**
   * Returns the visible player window or null if no table is running. Always null outside Windows.
   * <p>
   * Called periodically while tables are played: GetWindowText and GetClassName do not send messages to windows of
   * other processes, so a hung window can't block this call.
   */
  public static WinDef.@Nullable HWND find() {
    if (!OSUtil.isWindows()) {
      return null;
    }
    AtomicReference<WinDef.HWND> found = new AtomicReference<>();
    char[] buffer = new char[512];
    User32.INSTANCE.EnumWindows((hwnd, data) -> {
      if (!User32.INSTANCE.IsWindowVisible(hwnd)) {
        return true;
      }
      String title = getTitle(hwnd, buffer);
      //the class is only resolved for the few windows with a matching title
      if (isPlayerTitle(title) || (isTableTitle(title) && isPlayerWindow(title, getClassName(hwnd, buffer)))) {
        found.set(hwnd);
        return false; //stop enumeration
      }
      return true;
    }, null);
    return found.get();
  }

  /**
   * Brings the player window to the front, does nothing if no table is running.
   */
  public static void focus() {
    WinDef.HWND hwnd = find();
    if (hwnd != null) {
      NirCmd.focusWindow(getTitle(hwnd, new char[512]));
    }
  }

  static boolean isPlayerWindow(@NonNull String title, @NonNull String className) {
    return isPlayerTitle(title) || (isTableTitle(title) && PLAYER_WINDOW_CLASS.equals(className));
  }

  private static boolean isPlayerTitle(@NonNull String title) {
    return Strings.CI.contains(title, PLAYER_TITLE);
  }

  private static boolean isTableTitle(@NonNull String title) {
    return title.endsWith(TABLE_TITLE_SUFFIX);
  }

  private static String getTitle(WinDef.HWND hwnd, char[] buffer) {
    return new String(buffer, 0, Math.max(0, User32.INSTANCE.GetWindowText(hwnd, buffer, buffer.length)));
  }

  private static String getClassName(WinDef.HWND hwnd, char[] buffer) {
    return new String(buffer, 0, Math.max(0, User32.INSTANCE.GetClassName(hwnd, buffer, buffer.length)));
  }
}
