package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * What the Standalone mode expects in the installation folder of an emulator: there is no frontend with launch scripts
 * and games folders, so the executable, the tables folder and the tables are detected by the emulator type.
 */
public class StandaloneEmulatorLayout {
  private final static Logger LOG = LoggerFactory.getLogger(StandaloneEmulatorLayout.class);

  static final String FP_EXE = "Future Pinball.exe";
  /** The BAM loader first, like PinUP Popper: it starts "Future Pinball.exe" itself */
  private static final String[] FP_EXES = {"BAM/FPLoader.exe", FP_EXE};
  private static final String VP9_EXE = "VPinball995.exe";
  /** The only name the MameService starts */
  static final String MAME_EXE = "mame.exe";

  private StandaloneEmulatorLayout() {
  }

  /**
   * @return true if the Studio starts the tables with an executable of the installation folder that can be selected, the
   * other ones are started via Steam or have a fixed executable
   */
  public static boolean isExecutableSupported(@NonNull EmulatorType type) {
    return type.isVpxEmulator() || type.isFpEmulator();
  }

  /**
   * @return true if every table is a file in the tables folder, otherwise the tables come from a bundled list (see
   * {@link de.mephisto.vpin.server.frontend.popper.pupgames.PUPGameImporter}) or are unknown
   */
  public static boolean isTableFileSupported(@NonNull EmulatorType type) {
    return type.isVpxEmulator() || type.isFpEmulator() || type.isMameEmulator();
  }

  /**
   * @return the extension of the table files, empty for emulators without any
   */
  @NonNull
  public static String getGameExtension(@NonNull EmulatorType type) {
    return type.isMameEmulator() ? "zip" : StringUtils.defaultString(type.getExtension());
  }

  /**
   * @return the tables folder of an installation if none is configured, may not exist
   */
  @NonNull
  public static File getDefaultTablesFolder(@NonNull EmulatorType type, @NonNull File installFolder) {
    return switch (type) {
      case VisualPinball, VisualPinball9, FuturePinball -> StandaloneConnector.getDefaultTablesFolder(installFolder);
      case MAME -> new File(installFolder, "roms");
      case ZenFX3 -> new File(installFolder, "data/steam");
      default -> installFolder;
    };
  }

  /**
   * @param configured the configured executable, absolute or relative to the installation folder, null to detect it
   * @return the executable, a file that does not exist if there is none, null if the type has no selectable executable
   */
  @Nullable
  public static File resolveExe(@NonNull EmulatorType type, @NonNull File installFolder, @Nullable String configured, boolean windows) {
    if (!isExecutableSupported(type)) {
      return null;
    }
    if (type == EmulatorType.VisualPinball) {
      return StandaloneConnector.resolveExe(installFolder, configured, windows);
    }

    if (StringUtils.isNotEmpty(configured)) {
      File file = new File(configured);
      if (!file.isAbsolute()) {
        file = new File(installFolder, configured);
      }
      if (file.isFile()) {
        return file;
      }
      LOG.error("The configured executable {} does not exist, searching the installation folder.", file.getAbsolutePath());
    }

    if (type.isFpEmulator()) {
      for (String name : FP_EXES) {
        File file = new File(installFolder, name);
        if (file.isFile()) {
          return file;
        }
      }
      return new File(installFolder, FP_EXES[0]);
    }

    File vp9Exe = new File(installFolder, VP9_EXE);
    if (!vp9Exe.isFile()) {
      // other builds, e.g. VPinball994.exe or "VPinball99_PhysMod5_Updated.exe"
      File[] files = installFolder.listFiles((dir, name) -> name.toLowerCase().matches("vpinball9.*\\.exe"));
      if (files != null && files.length > 0) {
        return Arrays.stream(files).max(Comparator.comparing(f -> f.getName().toLowerCase())).get();
      }
    }
    return vp9Exe;
  }

  /**
   * @return true if the installation folder has the executable the tables are started with. Always true for the types
   * that are not started with one of this folder.
   */
  public static boolean isExecutableFound(@NonNull EmulatorType type, @NonNull File installFolder, boolean windows) {
    if (type.isMameEmulator()) {
      return new File(installFolder, MAME_EXE).isFile();
    }
    File exe = resolveExe(type, installFolder, null, windows);
    return exe == null || exe.isFile();
  }

  /**
   * @return the table files relative to the tables folder
   */
  @NonNull
  public static List<String> findTableFiles(@NonNull EmulatorType type, @NonNull File tablesFolder) {
    if (!isTableFileSupported(type) || !tablesFolder.isDirectory()) {
      return Collections.emptyList();
    }
    Path tables = tablesFolder.toPath();
    Collection<File> files = FileUtils.listFiles(tablesFolder, new String[]{getGameExtension(type)}, true);
    List<String> result = new ArrayList<>(files.size());
    for (File file : files) {
      result.add(tables.relativize(file.toPath()).toString());
    }
    return result;
  }
}
