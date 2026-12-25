package de.mephisto.vpin.commons;

import de.mephisto.vpin.commons.utils.FileVersion;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.*;
import java.util.function.Function;

/**
 * A folder with one or more VPX executables. Several versions may share it: VPX 10.9 has no VPinballX64.exe anymore, so
 * the one of 10.8 is kept when 10.9 is extracted into the same folder.
 *
 * @param executables the newest minor version first, never empty
 */
public record VpxInstallation(@NonNull File folder, @NonNull List<Executable> executables) {
  private final static Logger LOG = LoggerFactory.getLogger(VpxInstallation.class);

  /**
   * @param version the file version, e.g. "10.9.0.7468", null if unknown
   */
  public record Executable(@NonNull String name, @Nullable String version) {
  }

  private static final Comparator<String> VERSION_ORDER = (a, b) -> {
    Integer c = VpxVersions.compare(a, b);
    return c != null ? c : Boolean.compare(a != null, b != null);
  };

  /** The version is only compared after the name: the 32 bit build must not win because it is a few builds newer */
  private static final Comparator<Executable> EXECUTABLE_ORDER = Comparator
      .comparing((Executable e) -> VpxVersions.getMinorVersion(e.version()), VERSION_ORDER.reversed())
      .thenComparingInt(e -> getDefaultIndex(e.name()))
      .thenComparing(Executable::version, VERSION_ORDER.reversed())
      .thenComparing(Executable::name, String.CASE_INSENSITIVE_ORDER);

  /**
   * @return the installation of the folder, null if it has no VPX executable
   */
  @Nullable
  public static VpxInstallation of(@Nullable File folder) {
    return of(folder, VpxInstallation::readVersion);
  }

  @Nullable
  static VpxInstallation of(@Nullable File folder, @NonNull Function<File, String> versionReader) {
    // "vpinballxPOV.exe" is a copy some tools use to export .pov files
    File[] files = folder != null ? folder.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).matches("vpinballx(?!pov).*\\.exe")) : null;
    if (files == null || files.length == 0) {
      return null;
    }
    return new VpxInstallation(folder, Arrays.stream(files)
        .map(f -> new Executable(f.getName(), versionReader.apply(f)))
        .sorted(EXECUTABLE_ORDER)
        .toList());
  }

  /**
   * @param known         executables or folders that are known, e.g. the ones registered in Windows
   * @param parentFolders folders whose subfolders "VisualPinball*" / "Visual Pinball*" are checked, too
   * @return the installations, the ones with the newest minor version first
   */
  @NonNull
  static List<VpxInstallation> find(@NonNull Collection<File> known, @NonNull Collection<File> parentFolders, @NonNull Function<File, String> versionReader) {
    Map<String, File> folders = new LinkedHashMap<>();
    Set<File> parents = new LinkedHashSet<>(parentFolders);
    for (File file : known) {
      File folder = file.isFile() ? file.getAbsoluteFile().getParentFile() : file.getAbsoluteFile();
      folders.putIfAbsent(toKey(folder), folder);
      if (folder.isDirectory() && folder.getParentFile() != null) {
        parents.add(folder.getParentFile());
      }
    }
    for (File parent : parents) {
      File[] children = parent.listFiles(f -> f.isDirectory() && f.getName().toLowerCase(Locale.ROOT).replace(" ", "").startsWith("visualpinball"));
      if (children != null) {
        Arrays.sort(children);
        for (File child : children) {
          folders.putIfAbsent(toKey(child), child);
        }
      }
    }
    return folders.values().stream()
        .map(folder -> of(folder, versionReader))
        .filter(Objects::nonNull)
        .sorted(Comparator.comparing(i -> VpxVersions.getMinorVersion(i.executables().getFirst().version()), VERSION_ORDER.reversed()))
        .toList();
  }

  @NonNull
  private static String toKey(@NonNull File folder) {
    return folder.toPath().toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);
  }

  /**
   * @return the executable the server uses if none is configured, null if all of them are renamed
   */
  @Nullable
  public Executable getDefaultExecutable() {
    return executables.stream()
        .filter(e -> getDefaultIndex(e.name()) < SystemInfo.VPX_EXES.length)
        .min(Comparator.comparingInt(e -> getDefaultIndex(e.name())))
        .orElse(null);
  }

  /**
   * @return the tables folder the server uses if none is configured, may not exist
   */
  @NonNull
  public File getDefaultTablesFolder() {
    return new File(folder, "Tables");
  }

  private static int getDefaultIndex(@NonNull String name) {
    for (int i = 0; i < SystemInfo.VPX_EXES.length; i++) {
      if (SystemInfo.VPX_EXES[i].equalsIgnoreCase(name)) {
        return i;
      }
    }
    return SystemInfo.VPX_EXES.length;
  }

  @Nullable
  static String readVersion(@NonNull File exe) {
    if (!OSUtil.isWindows()) {
      return null;
    }
    try {
      String version = FileVersion.fetch(exe);
      return version != null && !version.startsWith("0.") ? version : null;
    }
    catch (Throwable e) {
      LOG.warn("Failed to read the version of \"{}\": {}", exe.getAbsolutePath(), e.getMessage());
      return null;
    }
  }
}
