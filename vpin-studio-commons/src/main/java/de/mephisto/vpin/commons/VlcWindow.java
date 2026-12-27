package de.mephisto.vpin.commons;

import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Rectangle;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Gives the video window of a VLC process a fixed size, VLC has no option for it. VLC fits the video into the window and
 * fills the rest with black.
 */
class VlcWindow {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static long POLL_INTERVAL_MS = 50;
  /** the video may be loaded from the internet */
  private final static long OPEN_TIMEOUT_MS = 30000;
  /** VLC resizes its window again while the video starts */
  private final static long WATCH_DURATION_MS = 5000;

  private VlcWindow() {
  }

  /**
   * Waits in the background until the window is open.
   *
   * @param bounds the bounds in physical pixels
   */
  static void place(@NonNull Process process, @NonNull Rectangle bounds) {
    Thread thread = new Thread(() -> placeWindow(process, bounds), "VLC Window Placement");
    thread.setDaemon(true);
    thread.start();
  }

  private static void placeWindow(@NonNull Process process, @NonNull Rectangle bounds) {
    try {
      long end = System.currentTimeMillis() + OPEN_TIMEOUT_MS;
      boolean placed = false;
      while (process.isAlive() && System.currentTimeMillis() < end) {
        WinDef.HWND hwnd = find(process.pid());
        if (hwnd != null) {
          WinDef.RECT current = new WinDef.RECT();
          if (User32.INSTANCE.GetWindowRect(hwnd, current) && !bounds.equals(current.toRectangle())) {
            User32.INSTANCE.SetWindowPos(hwnd, null, bounds.x, bounds.y, bounds.width, bounds.height,
                WinUser.SWP_NOZORDER | WinUser.SWP_NOACTIVATE);
          }
          if (!placed) {
            placed = true;
            end = System.currentTimeMillis() + WATCH_DURATION_MS;
            LOG.info("Placed the VLC window at {}", bounds);
          }
        }
        Thread.sleep(POLL_INTERVAL_MS);
      }
      if (!placed) {
        LOG.warn("The VLC window was not found, VLC is running: {}", process.isAlive());
      }
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (Throwable e) {
      LOG.error("Failed to place the VLC window: {}", e.getMessage(), e);
    }
  }

  private static WinDef.@Nullable HWND find(long pid) {
    AtomicReference<WinDef.HWND> found = new AtomicReference<>();
    User32.INSTANCE.EnumWindows((hwnd, data) -> {
      IntByReference processId = new IntByReference();
      User32.INSTANCE.GetWindowThreadProcessId(hwnd, processId);
      if (processId.getValue() == pid && User32.INSTANCE.IsWindowVisible(hwnd)) {
        found.set(hwnd);
        return false; //stop enumeration
      }
      return true;
    }, null);
    return found.get();
  }
}
