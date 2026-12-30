package de.mephisto.vpin.server.altcolor;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

/**
 * Loads a .cRZ file with libserum 2.x, which writes the .cROMc file next to it. It is the main class of the process started
 * by {@link SerumConverterService} and must not use the logger, it would write into the server log.
 */
public final class SerumConverterTool {
  /** FLAG_REQUEST_32P_FRAMES and FLAG_REQUEST_64P_FRAMES */
  private static final byte ALL_FRAMES = 3;

  interface Serum extends Library {
    Pointer Serum_Load(String altColorPath, String romName, byte flags);

    String Serum_GetLastErrorMessage();

    void Serum_Dispose();
  }

  private SerumConverterTool() {
  }

  /**
   * @param args the library, the altcolor folder, the name of the subfolder and file. The library reads the last two with
   *             the code page of the system, they should be ASCII.
   */
  public static void main(String[] args) {
    try {
      Serum serum = Native.load(args[0], Serum.class);
      if (serum.Serum_Load(args[1], args[2], ALL_FRAMES) == null) {
        System.out.println("Serum_Load failed: " + serum.Serum_GetLastErrorMessage());
        System.exit(1);
      }
      serum.Serum_Dispose();
    }
    catch (LinkageError e) {
      System.out.println(e.getMessage());
      System.exit(2);
    }
  }
}
