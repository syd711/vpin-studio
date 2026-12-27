package de.mephisto.vpin.commons;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Prints the displays SDL 3 finds, the same way VPX does it (vpinball {@code Window::GetDisplays}). It is the main class
 * of the process started by {@link SdlLinuxDisplays} and must not use the logger, it would write into the server log.
 */
public final class SdlDisplayTool {
  static final String DRIVER = "SDL_DRIVER";
  static final String DISPLAY = "SDL_DISPLAY";
  static final String ERROR = "SDL_ERROR";

  private static final int SDL_INIT_VIDEO = 0x20;

  /** The bool of C is a single byte, the boolean of JNA would read four */
  interface Sdl extends Library {
    byte SDL_InitSubSystem(int flags);

    void SDL_Quit();

    String SDL_GetError();

    String SDL_GetCurrentVideoDriver();

    Pointer SDL_GetDisplays(IntByReference count);

    String SDL_GetDisplayName(int displayId);

    byte SDL_GetDisplayBounds(int displayId, int[] rect);

    void SDL_free(Pointer pointer);
  }

  private SdlDisplayTool() {
  }

  /**
   * @param args the SDL libraries, the first one that can be loaded is used
   */
  public static void main(String[] args) {
    Sdl sdl = null;
    for (String library : args) {
      try {
        sdl = Native.load(library, Sdl.class, Map.of(Library.OPTION_STRING_ENCODING, "UTF-8"));
        break;
      }
      catch (LinkageError e) {
        // the second line is the reason, JNA appends further attempts and the whole classpath
        print(ERROR, String.valueOf(e.getMessage()).lines().limit(2).collect(Collectors.joining(" ")));
      }
    }
    if (sdl == null) {
      return;
    }
    if (sdl.SDL_InitSubSystem(SDL_INIT_VIDEO) == 0) {
      print(ERROR, sdl.SDL_GetError());
      return;
    }
    print(DRIVER, sdl.SDL_GetCurrentVideoDriver());

    IntByReference count = new IntByReference();
    Pointer displays = sdl.SDL_GetDisplays(count);
    if (displays == null) {
      print(ERROR, sdl.SDL_GetError());
    }
    else {
      for (int displayId : displays.getIntArray(0, count.getValue())) {
        int[] rect = new int[4];
        String name = sdl.SDL_GetDisplayName(displayId);
        if (name != null && sdl.SDL_GetDisplayBounds(displayId, rect) != 0) {
          print(DISPLAY, rect[0] + "\t" + rect[1] + "\t" + name);
        }
      }
      sdl.SDL_free(displays);
    }
    sdl.SDL_Quit();
  }

  private static void print(String type, String value) {
    byte[] line = (type + "\t" + String.valueOf(value).replace('\n', ' ') + "\n").getBytes(StandardCharsets.UTF_8);
    System.out.write(line, 0, line.length);
    System.out.flush();
  }
}
