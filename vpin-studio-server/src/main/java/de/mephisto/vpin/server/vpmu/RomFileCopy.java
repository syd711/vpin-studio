package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSet;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.util.Locale;
import java.util.Set;

/**
 * Copies ROMs. The ones of VPMU can have several GB, so they are linked instead if both folders are on the same drive: the file
 * has two names then, but needs its space only once. Deleting or replacing one of them does not affect the other one, but a
 * linked file must never be changed in place.
 */
public final class RomFileCopy {
  private final static Logger LOG = LoggerFactory.getLogger(RomFileCopy.class);

  private static final long MIN_LINK_SIZE = 50L * 1024 * 1024;
  private static final Set<String> LINK_FILE_SYSTEMS = Set.of("ntfs", "refs", "ext2", "ext3", "ext4", "btrfs", "xfs", "zfs", "f2fs", "apfs");

  private RomFileCopy() {
  }

  /**
   * Replaces the target if it exists. Its folder has to exist.
   */
  public static void copy(@NonNull File source, @NonNull File target) throws IOException {
    if (isLinkable(source, target.getAbsoluteFile().getParentFile())) {
      File link = new File(target.getAbsoluteFile().getParentFile(), target.getName() + ".studio-link");
      try {
        // an existing target is only replaced if the link could be created
        Files.deleteIfExists(link.toPath());
        Files.createLink(link.toPath(), source.toPath());
        Files.deleteIfExists(target.toPath());
        Files.move(link.toPath(), target.toPath());
        LOG.info("Linked {} to {}", target.getAbsolutePath(), source.getAbsolutePath());
        return;
      }
      catch (IOException | UnsupportedOperationException e) {
        LOG.info("{} can not be linked and is copied: {}", source.getAbsolutePath(), e.getMessage());
        Files.deleteIfExists(link.toPath());
      }
    }
    FileUtils.copyFile(source, target);
  }

  /**
   * @return the settings of a Godot game (override.cfg) next to its VPMU ROM, they have to be copied with it. Null if there are none.
   */
  @Nullable
  public static File findGodotOverride(@NonNull File rom) {
    File file = new File(rom.getAbsoluteFile().getParentFile(), UploaderAnalysis.GODOT_OVERRIDE_CFG);
    return VpmuRomSets.isSupported(FilenameUtils.getBaseName(rom.getName())) && file.isFile() ? file : null;
  }

  /**
   * @param folder the target folder, or one of its parents if it does not exist yet
   * @return true if a copy of the ROM does not need additional space
   */
  public static boolean isLinkable(@NonNull File source, @NonNull File folder) {
    return source.length() >= MIN_LINK_SIZE && isVpmuRom(source) && isSameDrive(source, folder);
  }

  private static boolean isVpmuRom(@NonNull File file) {
    VpmuRomSet set = VpmuRomSets.get(FilenameUtils.getBaseName(file.getName()));
    return set != null && set.playedByVpmu() && file.getName().toLowerCase(Locale.ROOT).endsWith(".zip");
  }

  static boolean isSameDrive(@NonNull File source, @NonNull File folder) {
    try {
      File existing = folder.getAbsoluteFile();
      while (!existing.exists() && existing.getParentFile() != null) {
        existing = existing.getParentFile();
      }
      FileStore store = Files.getFileStore(source.toPath());
      return store.equals(Files.getFileStore(existing.toPath())) && LINK_FILE_SYSTEMS.contains(store.type().toLowerCase(Locale.ROOT));
    }
    catch (IOException e) {
      LOG.debug("Failed to compare the drives of {} and {}: {}", source, folder, e.getMessage());
      return false;
    }
  }
}
