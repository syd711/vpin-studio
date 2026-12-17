package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import org.apache.commons.io.FileUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * The DMD positions of a .B2SPro backglass, saved by the B2S Pro plugin of VPX in the file
 * {@code <name>.B2SPro.displays.xml} next to it. The file belongs to exactly one backglass file, so it has to be
 * renamed, copied and deleted together with it. The positions of .directb2s backglasses are stored in the backglass.
 */
public class BackglassDisplaysFile {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassDisplaysFile.class);

  public static final String SUFFIX = ".displays.xml";

  private BackglassDisplaysFile() {
  }

  @NonNull
  public static File of(@NonNull File backglassFile) {
    return new File(backglassFile.getParentFile(), backglassFile.getName() + SUFFIX);
  }

  public static boolean exists(@NonNull File backglassFile) {
    return BackglassFileType.isB2SPro(backglassFile.getName()) && of(backglassFile).isFile();
  }

  /**
   * @return the name of the backglass file for the name of a displays file, all other names are returned unchanged
   */
  @NonNull
  public static String toBackglassFileName(@NonNull String fileName) {
    if (fileName.toLowerCase().endsWith(SUFFIX)) {
      String backglassFileName = fileName.substring(0, fileName.length() - SUFFIX.length());
      if (BackglassFileType.isB2SPro(backglassFileName)) {
        return backglassFileName;
      }
    }
    return fileName;
  }

  /**
   * To be called after the backglass has been renamed. A leftover file of a former backglass is replaced.
   */
  public static void renamed(@NonNull File oldBackglassFile, @NonNull File newBackglassFile) {
    if (!exists(oldBackglassFile)) {
      return;
    }
    File source = of(oldBackglassFile);
    File target = of(newBackglassFile);
    try {
      // Files.move() does nothing if only the case differs
      if (source.getName().equalsIgnoreCase(target.getName()) && source.renameTo(target)) {
        return;
      }
      Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      LOG.info("Renamed \"{}\" to \"{}\"", source.getAbsolutePath(), target.getAbsolutePath());
    }
    catch (IOException e) {
      LOG.error("Failed to rename \"{}\" to \"{}\": {}", source.getAbsolutePath(), target.getAbsolutePath(), e.getMessage(), e);
    }
  }

  /**
   * To be called after two backglass files have been swapped.
   */
  public static void swapped(@NonNull File backglassFile1, @NonNull File backglassFile2) {
    if (!exists(backglassFile1) || !exists(backglassFile2)) {
      if (exists(backglassFile1)) {
        renamed(backglassFile1, backglassFile2);
      }
      else {
        renamed(backglassFile2, backglassFile1);
      }
      return;
    }
    File file1 = of(backglassFile1);
    File file2 = of(backglassFile2);
    try {
      byte[] content1 = Files.readAllBytes(file1.toPath());
      byte[] content2 = Files.readAllBytes(file2.toPath());
      Files.write(file1.toPath(), content2);
      Files.write(file2.toPath(), content1);
    }
    catch (IOException e) {
      LOG.error("Failed to swap \"{}\" and \"{}\": {}", file1.getAbsolutePath(), file2.getAbsolutePath(), e.getMessage(), e);
    }
  }

  /**
   * To be called after the backglass has been copied.
   */
  public static void copied(@NonNull File sourceBackglassFile, @NonNull File targetBackglassFile) throws IOException {
    File source = of(sourceBackglassFile);
    File target = of(targetBackglassFile);
    if (exists(sourceBackglassFile) && !source.getAbsoluteFile().equals(target.getAbsoluteFile())) {
      FileUtils.copyFile(source, target);
      LOG.info("Copied \"{}\" to \"{}\"", source.getAbsolutePath(), target.getAbsolutePath());
    }
  }

  /**
   * To be called after the backglass has been deleted.
   */
  public static void deleted(@NonNull File backglassFile) {
    if (!exists(backglassFile)) {
      return;
    }
    File file = of(backglassFile);
    if (file.delete()) {
      LOG.info("Deleted \"{}\"", file.getAbsolutePath());
    }
    else {
      LOG.error("Failed to delete \"{}\"", file.getAbsolutePath());
    }
  }
}
