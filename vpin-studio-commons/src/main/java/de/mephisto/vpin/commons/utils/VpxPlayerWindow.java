package de.mephisto.vpin.commons.utils;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;
import de.mephisto.vpin.restclient.util.OSUtil;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Rectangle;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Finds the playfield window of a running VPX table through the Win32 API.
 * <p>
 * Up to VPX 10.9 build 7447 the title was always "Visual Pinball Player". Newer builds only keep it for the built-in
 * frontend and use "[table file name] - Visual Pinball" otherwise. The VPX editor uses the same title for the
 * table that is edited, so the window class has to be checked for the new title.
 * <p>
 * In VR, there is no playfield window: VPX 10.9 shows its "desktop display" window instead, also if nothing is mirrored
 * into it. It is configured as the playfield window and always has the same title.
 */
public class VpxPlayerWindow {
  private final static Logger LOG = LoggerFactory.getLogger(VpxPlayerWindow.class);

  private final static long ACTIVATION_TIMEOUT_MS = 500;

  private final static String PLAYER_TITLE = "Visual Pinball Player";
  /**
   * The window of tables played in VR.
   */
  public final static String VR_TITLE = "Visual Pinball Desktop Display";
  /**
   * The window of tables played in VR up to the VPX 10.9 builds of October 2026.
   */
  private final static String VR_PREVIEW_TITLE = "Visual Pinball VR Preview";
  private final static String TABLE_TITLE_SUFFIX = " - Visual Pinball";
  /**
   * The class of all VPX windows created with SDL, the class of the editor window is "VPinball".
   */
  private final static String PLAYER_WINDOW_CLASS = "VPPlayer";

  /**
   * The titles of the windows VPX 10.9 opens next to the playfield (vpinball RenderOutput::SetMode). They are created
   * hidden and only shown once the table draws something on them.
   */
  public final static String BACKGLASS_TITLE = "Visual Pinball Backglass";
  public final static String SCORE_VIEW_TITLE = "Visual Pinball Score View";
  public final static String TOPPER_TITLE = "Visual Pinball Topper";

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
   * @return the bounds of the player window in physical pixels, null if no table is running
   */
  @Nullable
  public static Rectangle getBounds() {
    return getBounds(find());
  }

  /**
   * @param title the exact title, e.g. {@link #BACKGLASS_TITLE}
   * @return the bounds of the visible window in physical pixels, null if there is none
   */
  @Nullable
  public static Rectangle getBounds(@NonNull String title) {
    if (!OSUtil.isWindows()) {
      return null;
    }
    AtomicReference<WinDef.HWND> found = new AtomicReference<>();
    char[] buffer = new char[512];
    User32.INSTANCE.EnumWindows((hwnd, data) -> {
      if (User32.INSTANCE.IsWindowVisible(hwnd) && title.equals(getTitle(hwnd, buffer))) {
        found.set(hwnd);
        return false; //stop enumeration
      }
      return true;
    }, null);
    return getBounds(found.get());
  }

  @Nullable
  private static Rectangle getBounds(WinDef.@Nullable HWND hwnd) {
    WinDef.RECT rect = new WinDef.RECT();
    if (hwnd == null || !User32.INSTANCE.GetWindowRect(hwnd, rect)) {
      return null;
    }
    Rectangle bounds = rect.toRectangle();
    //minimized windows are parked at -32000/-32000
    return bounds.width <= 0 || bounds.height <= 0 || bounds.x <= -32000 ? null : bounds;
  }

  /**
   * Brings the player window to the front and waits until it is there. The window handle is used, because the editor
   * has the same title for the same table.
   * <p>
   * Another window of the VPX process, e.g. a virtual DMD, is not enough: VPX 10.8.1 stays paused until the playfield
   * window itself has the focus.
   *
   * @return true if VPX gets the keyboard inputs now, false if no table is running or if Windows refused it
   */
  public static boolean activate() {
    WinDef.HWND hwnd = find();
    if (hwnd == null) {
      return false;
    }
    if (isForeground(hwnd)) {
      return true;
    }
    if (getBounds(hwnd) == null) {
      User32.INSTANCE.ShowWindow(hwnd, WinUser.SW_RESTORE);
    }
    User32.INSTANCE.SetForegroundWindow(hwnd);
    if (waitForForeground(hwnd)) {
      return true;
    }

    // Windows only allows this for the process that owns the foreground window, so share its input state
    WinDef.HWND foreground = User32.INSTANCE.GetForegroundWindow();
    WinDef.DWORD foregroundThread = new WinDef.DWORD(foreground != null ? User32.INSTANCE.GetWindowThreadProcessId(foreground, null) : 0);
    WinDef.DWORD ownThread = new WinDef.DWORD(Kernel32.INSTANCE.GetCurrentThreadId());
    boolean attached = foregroundThread.intValue() != 0 && !foregroundThread.equals(ownThread)
        && User32.INSTANCE.AttachThreadInput(ownThread, foregroundThread, true);
    try {
      User32.INSTANCE.BringWindowToTop(hwnd);
      User32.INSTANCE.SetForegroundWindow(hwnd);
    }
    finally {
      if (attached) {
        User32.INSTANCE.AttachThreadInput(ownThread, foregroundThread, false);
      }
    }
    if (waitForForeground(hwnd)) {
      return true;
    }

    NirCmd.focusWindow(getTitle(hwnd, new char[512]));
    if (waitForForeground(hwnd)) {
      return true;
    }

    foreground = User32.INSTANCE.GetForegroundWindow();
    LOG.warn("The VPX window could not be activated, the foreground window is \"{}\".",
        foreground != null ? getTitle(foreground, new char[512]) : "-");
    return isSameProcess(foreground, hwnd);
  }

  private static boolean waitForForeground(WinDef.HWND hwnd) {
    long end = System.currentTimeMillis() + ACTIVATION_TIMEOUT_MS;
    while (!isForeground(hwnd)) {
      if (System.currentTimeMillis() >= end) {
        return false;
      }
      try {
        Thread.sleep(20);
      }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return false;
      }
    }
    return true;
  }

  private static boolean isForeground(WinDef.HWND hwnd) {
    return hwnd.equals(User32.INSTANCE.GetForegroundWindow());
  }

  /**
   * The backglass, ScoreView and topper windows of VPX pass the keyboard inputs to the table too.
   */
  private static boolean isSameProcess(WinDef.@Nullable HWND foreground, WinDef.HWND hwnd) {
    return foreground != null && getProcessId(foreground) == getProcessId(hwnd);
  }

  private static int getProcessId(WinDef.HWND hwnd) {
    IntByReference processId = new IntByReference();
    User32.INSTANCE.GetWindowThreadProcessId(hwnd, processId);
    return processId.getValue();
  }

  static boolean isPlayerWindow(@NonNull String title, @NonNull String className) {
    return isPlayerTitle(title) || (isTableTitle(title) && PLAYER_WINDOW_CLASS.equals(className));
  }

  private static boolean isPlayerTitle(@NonNull String title) {
    return Strings.CI.contains(title, PLAYER_TITLE) || VR_TITLE.equals(title) || VR_PREVIEW_TITLE.equals(title);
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
