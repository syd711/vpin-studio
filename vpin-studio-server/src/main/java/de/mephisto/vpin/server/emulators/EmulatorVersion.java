package de.mephisto.vpin.server.emulators;

import java.io.IOException;
import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.utils.FileVersion;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.vpx.VpxBuild;
import de.mephisto.vpin.server.games.GameEmulator;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Resolves the version of an emulator from the file version of its executable.
 * For VPX, the version decides about the file layout: VPX 10.8.1 introduced the per table file layout,
 * see VPX-10.8.1-FileLayout.md.
 */
public class EmulatorVersion {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * The executables of a VPX installation, 64 bit first, as the 32 bit builds are rarely used.
   */
  private static final String[] VPX_EXES = SystemInfo.VPX_EXES;

  private static final String[] LINUX_VPX_EXES = {"VPinballX_BGFX", "VPinballX_GL", "VPinballX"};

  private static final int[] VPX_PER_TABLE_FILE_LAYOUT_VERSION = {10, 8, 1};
  private static final int[] VPX_109_COMMAND_LINE_VERSION = {10, 9, 0};

  /**
   * @return the file version of the executable of the emulator, e.g. "10.8.1.3788", or null if it can't be
   * determined, which is always the case on macOS
   */
  @Nullable
  public static String resolve(@NonNull GameEmulator emulator) {
    if (OSUtil.isLinux()) {
      return emulator.isVpxEmulator() ? resolveLinux(emulator) : null;
    }
    if (!OSUtil.isWindows()) {
      return null;
    }

    for (File exe : getCandidates(emulator)) {
      String version = readVersion(exe);
      if (version != null) {
        return version;
      }
    }

    // renamed executables only: several VPX versions may be installed side by side (e.g. "VPinballX64_10.8.1.exe" and
    // "VPinballX64_10.9.exe"), the name order says nothing about the one in use, so the newest one wins
    if (emulator.isVpxEmulator()) {
      return newestVersion(getRenamedVpxExes(emulator.getInstallationFolder()));
    }
    return null;
  }

  @Nullable
  private static String resolveLinux(@NonNull GameEmulator emulator) {
    for (File exe : getLinuxCandidates(emulator.getExe(), emulator.getInstallationFolder())) {
      String version = readVersion(exe);
      if (version != null) {
        return version;
      }
    }
    return newestVersion(getRenamedLinuxVpxExes(emulator.getInstallationFolder()));
  }

  /**
   * The executable configured for the emulator first, it may be a launcher script though.
   */
  @NonNull
  static List<File> getLinuxCandidates(@Nullable File exe, @Nullable File installationFolder) {
    List<File> candidates = new ArrayList<>();
    if (exe != null) {
      candidates.add(exe);
    }
    if (installationFolder != null) {
      for (String name : LINUX_VPX_EXES) {
        candidates.add(new File(installationFolder, name));
      }
    }
    return candidates;
  }

  /**
   * @param exe the executable configured for the emulator, a launcher script is ignored
   * @return the VPX executable for Linux, one with an unknown version only if it has a default name, null if there is none
   */
  @Nullable
  public static File findLinuxVpxExe(@Nullable File exe, @NonNull File installationFolder) {
    List<File> candidates = new ArrayList<>(getLinuxCandidates(exe, installationFolder));
    candidates.addAll(getRenamedLinuxVpxExes(installationFolder));
    for (File candidate : candidates) {
      if (readLinuxVersion(candidate) != null) {
        return candidate;
      }
    }
    return getLinuxCandidates(null, installationFolder).stream().filter(File::isFile).findFirst().orElse(null);
  }

  @Nullable
  private static String readLinuxVersion(@NonNull File exe) {
    try {
      return exe.isFile() ? LinuxVpxVersion.read(exe) : null;
    }
    catch (IOException e) {
      LOG.warn("Failed to read the version of \"{}\": {}", exe.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  @NonNull
  static List<File> getRenamedLinuxVpxExes(@Nullable File installationFolder) {
    File[] files = installationFolder != null ? installationFolder.listFiles(f -> f.isFile() && f.getName().startsWith("VPinballX")
        && !f.getName().endsWith(".ini") && !List.of(LINUX_VPX_EXES).contains(f.getName())) : null;
    return files != null ? List.of(files) : List.of();
  }

  /**
   * @return the highest file version of the given executables, null if none can be read
   */
  @Nullable
  static String newestVersion(@NonNull List<File> exes) {
    String newest = null;
    for (File exe : exes) {
      String version = readVersion(exe);
      if (version != null && (newest == null || compare(version, newest) > 0)) {
        newest = version;
      }
    }
    return newest;
  }

  /**
   * @return the build of the VPX installation the emulator starts, null if unknown
   */
  @Nullable
  public static VpxBuild resolveBuild(@NonNull GameEmulator emulator) {
    if (!emulator.isVpxEmulator()) {
      return null;
    }
    // a launcher configured as executable says nothing about the build
    return getCandidates(emulator).stream()
        .filter(f -> f.isFile() && f.getName().toLowerCase().startsWith("vpinballx"))
        .findFirst().map(EmulatorVersion::getBuild).orElse(null);
  }

  @NonNull
  public static VpxBuild getBuild(@NonNull File exe) {
    File folder = exe.getParentFile();
    // the script editor is only part of the builds with the Windows editor; if a DX9 build is installed too, it may be its one
    boolean legacyEditor = new File(folder, "SciLexerVP64.dll").isFile() && !new File(folder, "VPinballX64.exe").isFile();
    return VpxBuild.ofExecutable(exe.getName(), legacyEditor);
  }

  /**
   * @return the file version of the default executable of a VPX installation, null if unknown
   */
  @Nullable
  public static String resolve(@NonNull File installationFolder) {
    File exe = OSUtil.isWindows() ? findVpxExe(installationFolder) : null;
    return exe != null ? readVersion(exe) : null;
  }

  /**
   * @return the file versions of all 64 bit VPX executables in the folder, several VPX versions may be installed into it
   */
  @NonNull
  public static List<String> getInstalled64BitVersions(@NonNull File installationFolder) {
    File[] exes = OSUtil.isWindows()
        ? installationFolder.listFiles((dir, name) -> name.toLowerCase().matches("vpinballx.*64.*\\.exe")) : null;
    List<String> versions = new ArrayList<>();
    for (File exe : exes != null ? exes : new File[0]) {
      String version = readVersion(exe);
      if (version != null && !versions.contains(version)) {
        versions.add(version);
      }
    }
    return versions;
  }

  /**
   * @return the default executable of a VPX installation, 64 bit first, null if there is none
   */
  @Nullable
  public static File findVpxExe(@NonNull File installationFolder) {
    for (String name : VPX_EXES) {
      File exe = new File(installationFolder, name);
      if (exe.isFile()) {
        return exe;
      }
    }
    return null;
  }

  /**
   * @return the file version of the executable, null if it does not exist or can't be determined
   */
  @Nullable
  public static String resolveExe(@NonNull File exe) {
    return OSUtil.isWindows() || OSUtil.isLinux() ? readVersion(exe) : null;
  }

  @Nullable
  private static String readVersion(@NonNull File exe) {
    try {
      if (exe.isFile()) {
        String version = OSUtil.isLinux() ? LinuxVpxVersion.read(exe) : FileVersion.fetch(exe);
        if (!StringUtils.isEmpty(version) && !version.startsWith("0.")) {
          return version;
        }
      }
    }
    catch (Throwable e) {
      LOG.warn("Failed to read the version of \"{}\": {}", exe.getAbsolutePath(), e.getMessage());
    }
    return null;
  }

  /**
   * Compares dotted version strings numerically ("10.9.0.1" &gt; "10.8.1.3788"), missing segments are 0.
   */
  static int compare(@NonNull String a, @NonNull String b) {
    String[] x = a.trim().split("\\.");
    String[] y = b.trim().split("\\.");
    for (int i = 0; i < Math.max(x.length, y.length); i++) {
      int c = Integer.compare(segment(x, i), segment(y, i));
      if (c != 0) {
        return c;
      }
    }
    return 0;
  }

  private static int segment(String[] segments, int index) {
    if (index >= segments.length) {
      return 0;
    }
    try {
      return Integer.parseInt(segments[index].replaceAll("\\D.*", ""));
    }
    catch (NumberFormatException e) {
      return 0;
    }
  }

  /**
   * The executable configured for the emulator first, it may be a launcher script though.
   * For VPX, the default executables of the installation folder are checked next, renamed ones are checked by
   * {@link #resolve(GameEmulator)} afterwards.
   */
  private static List<File> getCandidates(@NonNull GameEmulator emulator) {
    List<File> candidates = new ArrayList<>();
    File exe = emulator.getExe();
    if (exe != null && exe.getName().toLowerCase().endsWith(".exe")) {
      candidates.add(exe);
    }
    if (emulator.isVpxEmulator()) {
      for (String name : VPX_EXES) {
        candidates.add(new File(emulator.getInstallationFolder(), name));
      }
    }
    return candidates;
  }

  /**
   * Executables of VPX with another name than the default ones (e.g. "VPinballX64_10.9.exe" next to an older one), the
   * 64 bit ones first. Without them, all VPX 10.9 handling would be off when the emulator starts a launcher script.
   */
  static List<File> getRenamedVpxExes(@Nullable File installationFolder) {
    File[] exes = installationFolder != null ? installationFolder.listFiles((dir, name) -> {
      String lower = name.toLowerCase();
      return lower.startsWith("vpinballx") && lower.endsWith(".exe") && java.util.Arrays.stream(VPX_EXES).noneMatch(name::equalsIgnoreCase);
    }) : null;
    if (exes == null) {
      return List.of();
    }
    return java.util.Arrays.stream(exes)
        .sorted(java.util.Comparator.comparing((File f) -> !f.getName().contains("64")).thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER))
        .toList();
  }

  /**
   * @return true if the given VPX version supports the per table file layout, i.e. it is 10.8.1 or newer
   */
  public static boolean isVpxPerTableFileLayoutSupported(@Nullable String version) {
    return isAtLeast(version, VPX_PER_TABLE_FILE_LAYOUT_VERSION);
  }

  /**
   * VPX 10.9 reworked the command line: -Primary and the true fullscreen options are gone ("Invalid Parameter")
   * and -Minimized/-ExtMinimized are only accepted together with the Win32 editor, not with -Play.
   *
   * @return true if the given VPX version is 10.9 or newer
   */
  public static boolean isVpx109CommandLine(@Nullable String version) {
    return isAtLeast(version, VPX_109_COMMAND_LINE_VERSION);
  }

  /**
   * @return the VPX version the Studio handles the installation as, for log messages
   */
  @NonNull
  static String getVpxVersionLabel(@Nullable String version) {
    if (StringUtils.isEmpty(version)) {
      return "unknown version (handled as older than 10.9)";
    }
    String[] segments = version.trim().split("\\.");
    String label = "VPX " + segment(segments, 0) + "." + segment(segments, 1);
    return isVpx109CommandLine(version) || label.equals("VPX 10.8") ? label : label + " (older than 10.8)";
  }

  private static boolean isAtLeast(@Nullable String version, int[] required) {
    if (StringUtils.isEmpty(version)) {
      return false;
    }

    String[] segments = version.trim().split("\\.");
    for (int i = 0; i < required.length; i++) {
      int value;
      try {
        value = i < segments.length ? Integer.parseInt(segments[i].replaceAll("\\D.*", "")) : 0;
      }
      catch (NumberFormatException e) {
        return false;
      }
      if (value != required[i]) {
        return value > required[i];
      }
    }
    return true;
  }
}
