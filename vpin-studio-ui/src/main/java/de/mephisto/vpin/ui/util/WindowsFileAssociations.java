package de.mephisto.vpin.ui.util;

import com.sun.jna.Native;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import de.mephisto.vpin.restclient.util.OSUtil;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.Set;

/**
 * What Windows does when a file is opened (double click, "start"): resolved with the shell API, so the per-user choice
 * ("Open with" → "Always") is respected, not only the system wide default of the file type.
 */
public class WindowsFileAssociations {
  private final static Logger LOG = LoggerFactory.getLogger(WindowsFileAssociations.class);

  private static final int ASSOCF_NONE = 0;
  private static final int ASSOCSTR_COMMAND = 1;
  private static final int S_OK = 0;

  /**
   * Programs that run the file instead of showing it
   */
  private static final Set<String> SCRIPT_HOSTS = Set.of("wscript.exe", "cscript.exe", "mshta.exe", "cmd.exe", "powershell.exe", "pwsh.exe",
      "rundll32.exe", "regedit.exe", "msiexec.exe");
  /**
   * Shown when no program is associated
   */
  private static final Set<String> NO_PROGRAM = Set.of("openwith.exe");

  interface Shlwapi extends StdCallLibrary {
    Shlwapi INSTANCE = Native.load("shlwapi", Shlwapi.class, W32APIOptions.UNICODE_OPTIONS);

    int AssocQueryString(int flags, int str, String assoc, String extra, char[] out, IntByReference outLength);
  }

  /**
   * @param extension the file extension with or without dot, e.g. "vbs"
   * @return the command line of the default action of the extension, null if there is none or it can't be resolved
   */
  @Nullable
  public static String getOpenCommand(String extension) {
    if (!OSUtil.isWindows()) {
      return null;
    }
    String ext = extension.startsWith(".") ? extension : "." + extension;
    try {
      char[] buffer = new char[2048];
      IntByReference length = new IntByReference(buffer.length);
      int result = Shlwapi.INSTANCE.AssocQueryString(ASSOCF_NONE, ASSOCSTR_COMMAND, ext, null, buffer, length);
      if (result != S_OK) {
        LOG.info("No open command for {} (HRESULT {})", ext, Integer.toHexString(result));
        return null;
      }
      return Native.toString(buffer);
    }
    catch (Throwable e) {
      LOG.warn("Resolving the open command for {} failed: {}", ext, e.getMessage());
      return null;
    }
  }

  /**
   * @return true if opening a file of this type starts a program that shows it (an editor or viewer), false if the
   * file would be executed (e.g. .vbs with the default WScript association), no program is associated or the
   * association can't be resolved
   */
  public static boolean isOpenedByProgram(String extension) {
    String command = getOpenCommand(extension);
    boolean opened = isProgramCommand(command);
    LOG.info("Open command for {}: {} -> {}", extension, command, opened ? "opened by a program" : "executed / no program");
    return opened;
  }

  /**
   * @param command a command line like <code>"C:\Program Files\Notepad++\notepad++.exe" "%1"</code>
   */
  static boolean isProgramCommand(@Nullable String command) {
    if (command == null || command.isBlank()) {
      return false;
    }
    String executable = getExecutable(command);
    if (executable.isEmpty() || executable.startsWith("%")) {
      // "%1" %*: the file is an executable itself (.bat, .exe)
      return false;
    }
    String name = FilenameUtils.getName(executable.replace('\\', '/')).toLowerCase(Locale.ROOT);
    if (!name.contains(".")) {
      name = name + ".exe";
    }
    return !SCRIPT_HOSTS.contains(name) && !NO_PROGRAM.contains(name);
  }

  static String getExecutable(String command) {
    String trimmed = command.trim();
    if (trimmed.startsWith("\"")) {
      int end = trimmed.indexOf('"', 1);
      return end > 0 ? trimmed.substring(1, end) : trimmed.substring(1);
    }
    // unquoted: the path may contain blanks, it ends with the executable's extension
    String lower = trimmed.toLowerCase(Locale.ROOT);
    int exe = lower.indexOf(".exe");
    if (exe > 0) {
      return trimmed.substring(0, exe + 4);
    }
    int space = trimmed.indexOf(' ');
    return space > 0 ? trimmed.substring(0, space) : trimmed;
  }
}
