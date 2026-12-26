package de.mephisto.vpin.commons.utils;

import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.List;

public class NirCmd {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static void focusWindow(String title) {
    List<String> commands = Arrays.asList("nircmd.exe", "win", "activate", "ititle", "\"" + title + "\"");
    run(commands);
  }

  public static void setTopMost(String title) {
    List<String> commands = Arrays.asList("nircmd.exe", "win", "settopmost", "ititle", "\"" + title + "\"", "1");
    run(commands);
  }

  public static void muteSystem(boolean mute) {
    List<String> commands = Arrays.asList("nircmd.exe", "mutesysvolume", mute ? "1" : "0");
    run(commands);
  }

  public static void setVolume(int volume) {
    int vol = 65535 * volume / 100;
    List<String> commands = Arrays.asList("nircmd.exe", "setvolume", "0", String.valueOf(vol), String.valueOf(vol));
    run(commands);
  }

  public static void setTaskBarVisible(boolean visible) {
    List<String> commands = Arrays.asList("nircmd.exe", "win", "hide", "class", "Shell_TrayWnd");
    if (visible) {
      commands = Arrays.asList("nircmd.exe", "win", "show", "class", "Shell_TrayWnd");
    }
    run(commands);
  }

  /**
   * nircmd.exe is a Windows tool, so every call is a no-op elsewhere.
   */
  private static void run(List<String> commands) {
    if (!OSUtil.isWindows()) {
      return;
    }
    SystemCommandExecutor executor = new SystemCommandExecutor(commands);
    executor.setDir(new File("./resources"));
    executor.executeCommandAsync();
  }

}
