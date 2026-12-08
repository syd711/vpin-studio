package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.games.EmulatorCrash;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reads the "crash.txt" VPX writes next to its executable when it crashes.
 */
public class VPXCrashReport {
  private final static Logger LOG = LoggerFactory.getLogger(VPXCrashReport.class);

  public static final String CRASH_FILE = "crash.txt";

  /**
   * File times may be rounded, so a report written right after the launch is accepted with this tolerance.
   */
  private static final long TIME_TOLERANCE_MS = 2000;

  /**
   * Modules of the call stack that are never the culprit.
   */
  private static final Set<String> SYSTEM_MODULES = Set.of("ntdll.dll", "kernel32.dll", "kernelbase.dll", "ucrtbase.dll",
      "msvcrt.dll", "msvcp140.dll", "vcruntime140.dll", "vcruntime140_1.dll", "user32.dll", "win32u.dll", "combase.dll");

  /**
   * NTSTATUS error codes (0xC...) are crashes, unlike a regular exit or a kill (exit code 1).
   */
  public static boolean isCrashExitCode(int exitCode) {
    return (exitCode & 0xC0000000) == 0xC0000000;
  }

  /**
   * @return the crash written by the given executable since the given time, null if there is none
   */
  @Nullable
  public static EmulatorCrash read(@NonNull File vpxExe, long since) {
    File crashFile = new File(vpxExe.getParentFile(), CRASH_FILE);
    if (!crashFile.isFile() || crashFile.lastModified() + TIME_TOLERANCE_MS < since) {
      return null;
    }
    try {
      List<String> lines = Files.readAllLines(crashFile.toPath(), StandardCharsets.UTF_8);
      EmulatorCrash crash = parse(lines, vpxExe.getName());
      crash.setCrashReport(crashFile.getAbsolutePath());
      return crash;
    }
    catch (Exception e) {
      LOG.error("Failed to read VPX crash report {}: {}", crashFile.getAbsolutePath(), e.getMessage(), e);
      EmulatorCrash crash = new EmulatorCrash();
      crash.setCrashReport(crashFile.getAbsolutePath());
      return crash;
    }
  }

  @NonNull
  static EmulatorCrash parse(@NonNull List<String> lines, @NonNull String exeName) {
    EmulatorCrash crash = new EmulatorCrash();
    boolean inCallStack = false;
    boolean framesSeen = false;
    for (String line : lines) {
      String trimmed = line.trim();
      if (trimmed.startsWith("Crash report VPX - ")) {
        crash.setVersion(StringUtils.substringAfter(trimmed, "Crash report VPX - ").trim());
      }
      else if (trimmed.startsWith("Reason:")) {
        String reason = StringUtils.substringAfter(trimmed, "Reason:").trim();
        //the address does not help the user
        crash.setReason(reason.contains(" at ") ? StringUtils.substringBefore(reason, " at ").trim() : reason);
      }
      else if (trimmed.equals("Call stack")) {
        inCallStack = true;
      }
      else if (inCallStack) {
        if (trimmed.isEmpty() || trimmed.startsWith("=")) {
          //the call stack ends with the first blank line after its frames
          inCallStack = !(trimmed.isEmpty() && framesSeen);
          continue;
        }
        framesSeen = true;
        if (crash.getModule() == null) {
          readFrame(crash, trimmed, exeName);
        }
      }
    }
    return crash;
  }

  /**
   * A frame is "address module symbol + offset source (args)".
   */
  private static void readFrame(@NonNull EmulatorCrash crash, @NonNull String frame, @NonNull String exeName) {
    String[] tokens = frame.split("\\s+");
    if (tokens.length < 2) {
      return;
    }
    String module = tokens[1];
    String lower = module.toLowerCase(Locale.ROOT);
    if (!(lower.endsWith(".dll") || lower.endsWith(".exe")) || lower.equalsIgnoreCase(exeName) || SYSTEM_MODULES.contains(lower)) {
      return;
    }
    crash.setModule(module);
    if (tokens.length > 2 && !tokens[2].startsWith("(") && !tokens[2].equals("+")) {
      crash.setFunction(tokens[2]);
    }
  }
}
