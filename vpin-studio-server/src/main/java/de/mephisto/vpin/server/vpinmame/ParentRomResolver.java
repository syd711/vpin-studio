package de.mephisto.vpin.server.vpinmame;

import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.Locale;
import java.util.Map;

/**
 * Resolves the parent ROM of a PinMAME clone. Most ROM zips of clones are split sets: they only contain the files that
 * differ from the parent, so PinMAME needs the parent zip next to them (e.g. {@code afm_113b.zip} needs
 * {@code afm_113.zip}, {@code tz_94ch.zip} needs {@code tz_92.zip}). In the per table layout of VPX 10.8.1+ the ROM is
 * looked up in pinmame/roms next to the table only, so the parent has to be copied there too.
 * <p>
 * Resolution order (port of the vpx109-migrator):
 * <ol>
 *   <li>the clone list of {@code PinMAME.exe -listclones}, when available</li>
 *   <li>a heuristic for installations without PinMAME.exe: the longest name prefix that exists as zip in the same
 *   folder, if the clone zip is small (under 2 MB) and the parent more than twice as large</li>
 * </ol>
 */
public class ParentRomResolver {

  static final long SPLIT_SET_MAX_SIZE = 2_000_000L;
  private static final int MIN_PREFIX_LENGTH = 3;

  private ParentRomResolver() {
  }

  /**
   * @param romFile     the ROM zip of the table
   * @param cloneParents clone name to parent name (lowercase), see {@link VPinMameService#getCloneParents()}, empty if
   *                    PinMAME.exe is not available
   * @return the zip of the parent in the folder of the given ROM, null if the ROM is no clone or its parent is missing
   */
  @Nullable
  public static File findParentRom(@NonNull File romFile, @NonNull Map<String, String> cloneParents) {
    File folder = romFile.getParentFile();
    if (folder == null || !romFile.isFile()) {
      return null;
    }
    String rom = FilenameUtils.getBaseName(romFile.getName()).toLowerCase(Locale.ROOT);

    String parent = cloneParents.get(rom);
    if (parent != null) {
      File parentFile = findZip(folder, parent);
      return parentFile != null && !sameFile(parentFile, romFile) ? parentFile : null;
    }
    if (!cloneParents.isEmpty() && cloneParents.containsValue(rom)) {
      // a known parent ROM itself
      return null;
    }

    long size = romFile.length();
    if (size >= SPLIT_SET_MAX_SIZE) {
      return null;
    }
    for (int length = rom.length() - 1; length >= MIN_PREFIX_LENGTH; length--) {
      File candidate = findZip(folder, rom.substring(0, length));
      if (candidate != null && !sameFile(candidate, romFile) && candidate.length() > size * 2) {
        return candidate;
      }
    }
    return null;
  }

  @Nullable
  private static File findZip(@NonNull File folder, @NonNull String rom) {
    File exact = new File(folder, rom + ".zip");
    if (exact.isFile()) {
      return exact;
    }
    String[] names = folder.list();
    if (names != null) {
      for (String name : names) {
        if (name.equalsIgnoreCase(rom + ".zip")) {
          File file = new File(folder, name);
          return file.isFile() ? file : null;
        }
      }
    }
    return null;
  }

  private static boolean sameFile(@NonNull File a, @NonNull File b) {
    return a.getAbsoluteFile().equals(b.getAbsoluteFile()) || a.getName().equalsIgnoreCase(b.getName()) && a.getAbsoluteFile().getParentFile().equals(b.getAbsoluteFile().getParentFile());
  }
}
