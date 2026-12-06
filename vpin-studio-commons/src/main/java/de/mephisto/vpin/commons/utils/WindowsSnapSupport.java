package de.mephisto.vpin.commons.utils;

import com.sun.jna.CallbackReference;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.UUID;

/**
 * Lets Windows move, resize and maximize an undecorated (StageStyle.TRANSPARENT) stage itself, so that the native
 * window management works with the custom title bar: Aero Snap (dragging to an edge or corner), Win + Arrow keys,
 * Snap Layouts on the maximize button (Windows 11), double click on the title bar and tools like FancyZones.
 * <p>
 * The native window procedure is subclassed: the window gets a resizable caption style (WS_CAPTION, WS_THICKFRAME,
 * min/max box), but no visible frame (WM_NCCALCSIZE makes the whole window the client area), and WM_NCHITTEST
 * reports the custom title bar as caption, the borders as resize borders and the maximize button as maximize button,
 * using the hit zones of the {@link FXResizeHelper}.
 * The window procedure runs on the JavaFX application thread (the Glass message loop), so the scene graph can be
 * read there.
 */
public class WindowsSnapSupport {
  private final static Logger LOG = LoggerFactory.getLogger(WindowsSnapSupport.class);

  /** a title bar button hovered while Windows owns the mouse (maximize button with Snap Layouts) */
  public static final PseudoClass NC_HOVER = PseudoClass.getPseudoClass("nc-hover");

  private static final int GWL_STYLE = -16;
  private static final int GWLP_WNDPROC = -4;

  private static final int WS_CAPTION = 0x00C00000;
  private static final int WS_SYSMENU = 0x00080000;
  private static final int WS_THICKFRAME = 0x00040000;
  private static final int WS_MINIMIZEBOX = 0x00020000;
  private static final int WS_MAXIMIZEBOX = 0x00010000;

  private static final int WM_NCDESTROY = 0x0082;
  private static final int WM_NCCALCSIZE = 0x0083;
  private static final int WM_NCHITTEST = 0x0084;
  private static final int WM_NCACTIVATE = 0x0086;
  private static final int WM_GETMINMAXINFO = 0x0024;
  private static final int WM_NCMOUSEMOVE = 0x00A0;
  private static final int WM_NCLBUTTONDOWN = 0x00A1;
  private static final int WM_NCLBUTTONUP = 0x00A2;
  private static final int WM_NCLBUTTONDBLCLK = 0x00A3;
  private static final int WM_NCMOUSELEAVE = 0x02A2;

  private static final int HTCLIENT = 1;
  private static final int HTCAPTION = 2;
  private static final int HTMAXBUTTON = 9;
  private static final int HTLEFT = 10;
  private static final int HTRIGHT = 11;
  private static final int HTTOP = 12;
  private static final int HTTOPLEFT = 13;
  private static final int HTTOPRIGHT = 14;
  private static final int HTBOTTOM = 15;
  private static final int HTBOTTOMLEFT = 16;
  private static final int HTBOTTOMRIGHT = 17;

  private static final int TME_LEAVE = 0x00000002;
  private static final int TME_NONCLIENT = 0x00000010;

  private static final int MONITOR_DEFAULTTONEAREST = 2;

  private static final int SWP_NOSIZE = 0x0001;
  private static final int SWP_NOMOVE = 0x0002;
  private static final int SWP_NOZORDER = 0x0004;
  private static final int SWP_NOACTIVATE = 0x0010;
  private static final int SWP_FRAMECHANGED = 0x0020;

  /** the functions jna-platform does not offer */
  private interface User32Ext extends StdCallLibrary {
    User32Ext INSTANCE = Native.load("user32", User32Ext.class, W32APIOptions.DEFAULT_OPTIONS);

    boolean IsZoomed(WinDef.HWND hWnd);

    boolean TrackMouseEvent(TRACKMOUSEEVENT lpEventTrack);
  }

  @Structure.FieldOrder({"cbSize", "dwFlags", "hwndTrack", "dwHoverTime"})
  public static class TRACKMOUSEEVENT extends Structure {
    public int cbSize;
    public int dwFlags;
    public WinDef.HWND hwndTrack;
    public int dwHoverTime;
  }

  /** the window regions of the custom frame, resolved from a scene position */
  public enum Zone {CLIENT, CAPTION, MAXIMIZE_BUTTON, LEFT, RIGHT, TOP, BOTTOM, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT}

  /** resolves the zone of a scene position, called on the JavaFX application thread */
  public interface ZoneResolver {
    Zone zoneAt(double sceneX, double sceneY);

    /** @return the node shown as maximize button, gets {@link #NC_HOVER} and is fired on click, may be null */
    Node getMaximizeButton();
  }

  private final Stage stage;
  private final ZoneResolver resolver;
  private final WinDef.HWND hwnd;
  // strong references, the native side only knows the function pointers
  private final WinUser.WindowProc windowProc;
  private Pointer defaultProc;

  private boolean maximizeButtonHovered = false;
  private boolean maximizeButtonPressed = false;

  /**
   * Installs the native window management for the given, already shown stage.
   *
   * @return the installed support, or null if not available (not Windows, 32 bit, window not found)
   */
  public static WindowsSnapSupport install(Stage stage, ZoneResolver resolver) {
    if (!isSupported() || !stage.isShowing()) {
      return null;
    }
    try {
      WinDef.HWND hwnd = findWindow(stage);
      if (hwnd == null) {
        LOG.warn("Native window of \"{}\" not found, Windows Snap is not available.", stage.getTitle());
        return null;
      }
      WindowsSnapSupport support = new WindowsSnapSupport(stage, resolver, hwnd);
      LOG.info("Installed native Windows Snap support for \"{}\".", stage.getTitle());
      return support;
    }
    catch (Throwable e) {
      LOG.error("Failed to install the Windows Snap support: {}", e.getMessage(), e);
      return null;
    }
  }

  public static boolean isSupported() {
    // SetWindowLongPtr is only exported by the 64 bit user32
    return System.getProperty("os.name", "").toLowerCase().startsWith("windows") && Native.POINTER_SIZE == 8;
  }

  /**
   * The HWND is not exposed by JavaFX: the stage gets a unique title for the lookup (the Studio windows all run on
   * the JavaFX application thread, the title is applied synchronously).
   */
  private static WinDef.HWND findWindow(Stage stage) {
    String title = stage.getTitle();
    String lookupTitle = "vpin-studio-" + UUID.randomUUID();
    try {
      stage.setTitle(lookupTitle);
      return User32.INSTANCE.FindWindow(null, lookupTitle);
    }
    finally {
      stage.setTitle(title);
    }
  }

  private WindowsSnapSupport(Stage stage, ZoneResolver resolver, WinDef.HWND hwnd) {
    this.stage = stage;
    this.resolver = resolver;
    this.hwnd = hwnd;
    this.windowProc = this::windowProc;

    defaultProc = User32.INSTANCE.SetWindowLongPtr(hwnd, GWLP_WNDPROC, CallbackReference.getFunctionPointer(windowProc));

    int style = User32.INSTANCE.GetWindowLong(hwnd, GWL_STYLE);
    style |= WS_CAPTION | WS_SYSMENU | WS_THICKFRAME | WS_MINIMIZEBOX | WS_MAXIMIZEBOX;
    User32.INSTANCE.SetWindowLong(hwnd, GWL_STYLE, style);
    // applies the style and lets WM_NCCALCSIZE remove the frame
    User32.INSTANCE.SetWindowPos(hwnd, null, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE | SWP_FRAMECHANGED);
  }

  public boolean isNativeMaximized() {
    return User32Ext.INSTANCE.IsZoomed(hwnd);
  }

  private WinDef.LRESULT windowProc(WinDef.HWND hWnd, int msg, WinDef.WPARAM wParam, WinDef.LPARAM lParam) {
    try {
      switch (msg) {
        case WM_NCCALCSIZE: {
          // no visible frame: the whole window is client area (and stays the size Glass renders)
          return new WinDef.LRESULT(0);
        }
        case WM_NCACTIVATE: {
          // -1: no non client repaint, a caption must never be drawn
          return callDefault(hWnd, msg, wParam, new WinDef.LPARAM(-1));
        }
        case WM_NCHITTEST: {
          return new WinDef.LRESULT(hitTest(lParam));
        }
        case WM_GETMINMAXINFO: {
          WinDef.LRESULT result = callDefault(hWnd, msg, wParam, lParam);
          applyMaximizedBounds(hWnd, new Pointer(lParam.longValue()));
          return result;
        }
        case WM_NCMOUSEMOVE: {
          setMaximizeButtonHovered(wParam.intValue() == HTMAXBUTTON);
          break;
        }
        case WM_NCMOUSELEAVE: {
          setMaximizeButtonHovered(false);
          maximizeButtonPressed = false;
          break;
        }
        case WM_NCLBUTTONDOWN:
        case WM_NCLBUTTONDBLCLK: {
          if (wParam.intValue() == HTMAXBUTTON) {
            // the click is handled by the JavaFX button, Windows must not track a caption button of its own
            maximizeButtonPressed = true;
            return new WinDef.LRESULT(0);
          }
          break;
        }
        case WM_NCLBUTTONUP: {
          if (wParam.intValue() == HTMAXBUTTON && maximizeButtonPressed) {
            maximizeButtonPressed = false;
            Node maximizeButton = resolver.getMaximizeButton();
            if (maximizeButton instanceof javafx.scene.control.ButtonBase button) {
              Platform.runLater(button::fire);
            }
            return new WinDef.LRESULT(0);
          }
          maximizeButtonPressed = false;
          break;
        }
        case WM_NCDESTROY: {
          Pointer proc = defaultProc;
          User32.INSTANCE.SetWindowLongPtr(hWnd, GWLP_WNDPROC, proc);
          return User32.INSTANCE.CallWindowProc(proc, hWnd, msg, wParam, lParam);
        }
        default:
          break;
      }
    }
    catch (Throwable e) {
      LOG.error("Native window message {} failed: {}", msg, e.getMessage(), e);
    }
    return callDefault(hWnd, msg, wParam, lParam);
  }

  private WinDef.LRESULT callDefault(WinDef.HWND hWnd, int msg, WinDef.WPARAM wParam, WinDef.LPARAM lParam) {
    return User32.INSTANCE.CallWindowProc(defaultProc, hWnd, msg, wParam, lParam);
  }

  private int hitTest(WinDef.LPARAM lParam) {
    long value = lParam.longValue();
    int screenX = (short) (value & 0xFFFF);
    int screenY = (short) ((value >> 16) & 0xFFFF);

    WinDef.RECT rect = new WinDef.RECT();
    if (!User32.INSTANCE.GetWindowRect(hwnd, rect)) {
      return HTCLIENT;
    }
    double scaleX = stage.getOutputScaleX() > 0 ? stage.getOutputScaleX() : 1;
    double scaleY = stage.getOutputScaleY() > 0 ? stage.getOutputScaleY() : 1;
    double sceneX = (screenX - rect.left) / scaleX;
    double sceneY = (screenY - rect.top) / scaleY;

    Zone zone = resolver.zoneAt(sceneX, sceneY);
    if (zone == null) {
      return HTCLIENT;
    }
    boolean maximized = isNativeMaximized();
    switch (zone) {
      case CAPTION:
        return HTCAPTION;
      case MAXIMIZE_BUTTON:
        return HTMAXBUTTON;
      case CLIENT:
        return HTCLIENT;
      default:
        // a maximized window has no resize borders, the top border belongs to the title bar
        if (maximized) {
          return zone == Zone.TOP || zone == Zone.TOP_LEFT || zone == Zone.TOP_RIGHT ? HTCAPTION : HTCLIENT;
        }
        return switch (zone) {
          case LEFT -> HTLEFT;
          case RIGHT -> HTRIGHT;
          case TOP -> HTTOP;
          case BOTTOM -> HTBOTTOM;
          case TOP_LEFT -> HTTOPLEFT;
          case TOP_RIGHT -> HTTOPRIGHT;
          case BOTTOM_LEFT -> HTBOTTOMLEFT;
          case BOTTOM_RIGHT -> HTBOTTOMRIGHT;
          default -> HTCLIENT;
        };
    }
  }

  /**
   * Maximized, the window fills the work area of its monitor (not the whole screen, it is a popup window without
   * a frame that would hang over the screen edges).
   */
  private void applyMaximizedBounds(WinDef.HWND hWnd, Pointer minMaxInfo) {
    WinUser.HMONITOR monitor = User32.INSTANCE.MonitorFromWindow(hWnd, MONITOR_DEFAULTTONEAREST);
    if (monitor == null) {
      return;
    }
    WinUser.MONITORINFO info = new WinUser.MONITORINFO();
    if (!User32.INSTANCE.GetMonitorInfo(monitor, info).booleanValue()) {
      return;
    }
    // MINMAXINFO: POINT ptReserved, ptMaxSize, ptMaxPosition, ... (relative to the monitor)
    minMaxInfo.setInt(8, info.rcWork.right - info.rcWork.left);
    minMaxInfo.setInt(12, info.rcWork.bottom - info.rcWork.top);
    minMaxInfo.setInt(16, info.rcWork.left - info.rcMonitor.left);
    minMaxInfo.setInt(20, info.rcWork.top - info.rcMonitor.top);
  }

  private void setMaximizeButtonHovered(boolean hovered) {
    if (hovered == maximizeButtonHovered) {
      return;
    }
    maximizeButtonHovered = hovered;
    if (hovered) {
      // the leave is only reported for a tracked non client area
      TRACKMOUSEEVENT track = new TRACKMOUSEEVENT();
      track.cbSize = track.size();
      track.dwFlags = TME_LEAVE | TME_NONCLIENT;
      track.hwndTrack = hwnd;
      User32Ext.INSTANCE.TrackMouseEvent(track);
    }
    Node maximizeButton = resolver.getMaximizeButton();
    if (maximizeButton != null) {
      Platform.runLater(() -> maximizeButton.pseudoClassStateChanged(NC_HOVER, hovered));
    }
  }

  /**
   * The deepest visible, not mouse transparent node at the scene position (popups are separate windows).
   */
  static Node pick(Node node, double sceneX, double sceneY) {
    if (node == null || !node.isVisible() || node.isMouseTransparent()) {
      return null;
    }
    javafx.geometry.Bounds bounds = node.localToScene(node.getBoundsInLocal());
    if (bounds == null || !bounds.contains(sceneX, sceneY)) {
      return null;
    }
    if (node instanceof javafx.scene.Parent parent) {
      List<Node> children = parent.getChildrenUnmodifiable();
      for (int i = children.size() - 1; i >= 0; i--) {
        Node picked = pick(children.get(i), sceneX, sceneY);
        if (picked != null) {
          return picked;
        }
      }
    }
    javafx.geometry.Point2D local = node.sceneToLocal(sceneX, sceneY);
    return local != null && node.contains(local) ? node : null;
  }
}
