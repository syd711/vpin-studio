package de.mephisto.vpin.server.directb2s;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The frame (background image) of a table dedicated screen res file. The B2S server reads it from the 17th value of
 * the .res file, which is an absolute path. VPin Studio keeps the frames in the {@value #FRAMES_FOLDER} folder next to
 * the backglass, named {@code <backglass name> <frame name>}. As the path is absolute, it must be updated whenever the
 * .res file is copied, moved, renamed, restored or uploaded, and the frame has to go with it.
 */
public class ScreenResFrame {
  private final static Logger LOG = LoggerFactory.getLogger(ScreenResFrame.class);

  public static final String FRAMES_FOLDER = "_Frames";

  /**
   * index of the frame path among the values (non comment lines) of a screen res file
   */
  static final int FRAME_VALUE_INDEX = 16;

  private ScreenResFrame() {
  }

  @NonNull
  public static File getFramesFolder(@NonNull File b2sFile) {
    return new File(b2sFile.getAbsoluteFile().getParentFile(), FRAMES_FOLDER);
  }

  /**
   * The frame name for the given backglass: a frame named after the source backglass gets the name of the target
   * backglass, any other one is prefixed with it, as the frames folder is shared by all tables of the folder.
   */
  @NonNull
  static String frameName(@NonNull String name, @Nullable String sourceBaseName, @NonNull String targetBaseName) {
    if (StringUtils.isNotEmpty(sourceBaseName) && Strings.CI.startsWith(name, sourceBaseName)) {
      return targetBaseName + name.substring(sourceBaseName.length());
    }
    if (Strings.CI.startsWith(name, targetBaseName)) {
      return name;
    }
    return targetBaseName + " " + name;
  }

  /**
   * @return the frame path stored in the screen res file, null if there is none
   */
  @Nullable
  public static String readFramePath(@NonNull File resFile) {
    if (!resFile.isFile()) {
      return null;
    }
    try {
      List<String> lines = readLines(resFile);
      int index = indexOfFrameLine(lines);
      return index >= 0 ? StringUtils.trimToNull(lines.get(index)) : null;
    }
    catch (IOException e) {
      LOG.error("Cannot read screen res file {}: {}", resFile.getAbsolutePath(), e.getMessage(), e);
      return null;
    }
  }

  /**
   * Replaces the frame path of the screen res file, all other lines are kept.
   */
  static void writeFramePath(@NonNull File resFile, @NonNull String framePath) throws IOException {
    List<String> lines = readLines(resFile);
    int index = indexOfFrameLine(lines);
    if (index < 0) {
      throw new IOException("The screen res file " + resFile.getAbsolutePath() + " has no frame value");
    }
    lines.set(index, framePath);

    File tmpFile = new File(resFile.getParentFile(), resFile.getName() + ".tmp");
    String content = String.join(System.lineSeparator(), lines) + System.lineSeparator();
    Files.writeString(tmpFile.toPath(), content, StandardCharsets.UTF_8);
    try {
      Files.move(tmpFile.toPath(), resFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    catch (IOException e) {
      Files.deleteIfExists(tmpFile.toPath());
      throw e;
    }
    LOG.info("Updated the frame of {} to {}", resFile.getAbsolutePath(), framePath);
  }

  /**
   * Makes the frame of a table .res file available for the backglass it belongs to now, called after the .res file has
   * been copied, moved or renamed together with the backglass:
   * <ul>
   *   <li>a frame in the frames folder of the source backglass is copied into the frames folder of the target backglass
   *   and named after it. With {@code move}, the source frame is deleted, unless another .res file of the source
   *   folder still uses it;</li>
   *   <li>a frame that does not exist any more (restored or uploaded .res file) is looked up in the frames folder of
   *   the target backglass by its file name;</li>
   *   <li>a frame anywhere else (e.g. a folder shared by all tables) is kept as it is.</li>
   * </ul>
   * The path in the .res file is updated accordingly.
   *
   * @param resFile       the .res file of the target table
   * @param sourceB2sFile the backglass the .res file belonged to, null if unknown
   * @param targetB2sFile the backglass the .res file belongs to now (it does not need to exist)
   * @return the frame file the .res file references now, null if it has none or the frame could not be found
   */
  @Nullable
  public static File relocateFrame(@NonNull File resFile, @Nullable File sourceB2sFile, @NonNull File targetB2sFile, boolean move) {
    String framePath = readFramePath(resFile);
    if (framePath == null) {
      return null;
    }

    String sourceBaseName = sourceB2sFile != null ? FilenameUtils.getBaseName(sourceB2sFile.getName()) : null;
    String targetBaseName = FilenameUtils.getBaseName(targetB2sFile.getName());
    File targetFolder = getFramesFolder(targetB2sFile);
    File frame = new File(framePath);
    try {
      if (frame.isFile()) {
        boolean managed = sourceB2sFile != null && isSameFile(frame.getParentFile(), getFramesFolder(sourceB2sFile));
        if (!managed) {
          return frame;
        }
        File targetFrame = new File(targetFolder, frameName(frame.getName(), sourceBaseName, targetBaseName));
        if (!isSameFile(frame, targetFrame)) {
          if (!targetFolder.exists() && !targetFolder.mkdirs()) {
            throw new IOException("Cannot create frames folder " + targetFolder.getAbsolutePath());
          }
          Files.copy(frame.toPath(), targetFrame.toPath(), StandardCopyOption.REPLACE_EXISTING);
          LOG.info("Copied frame \"{}\" to \"{}\"", frame.getAbsolutePath(), targetFrame.getAbsolutePath());
          if (move) {
            deleteFrameIfUnused(frame, resFile);
          }
        }
        updatePath(resFile, framePath, targetFrame);
        return targetFrame;
      }

      // the frame of another installation or of a deleted table, it may have been put into the frames folder already
      String name = FilenameUtils.getName(framePath);
      for (File candidate : List.of(new File(targetFolder, frameName(name, sourceBaseName, targetBaseName)), new File(targetFolder, name))) {
        if (candidate.isFile()) {
          updatePath(resFile, framePath, candidate);
          return candidate;
        }
      }
      LOG.warn("The frame \"{}\" of {} does not exist.", framePath, resFile.getAbsolutePath());
      return null;
    }
    catch (IOException e) {
      LOG.error("Failed to relocate frame \"{}\" of {}: {}", framePath, resFile.getAbsolutePath(), e.getMessage(), e);
      return null;
    }
  }

  /**
   * Updates the frame path after the given folder has been renamed. A frame outside of the folder is kept.
   *
   * @return true if the .res file has been changed
   */
  public static boolean replaceFolder(@NonNull File resFile, @NonNull File oldFolder, @NonNull File newFolder) throws IOException {
    String framePath = readFramePath(resFile);
    if (framePath == null) {
      return false;
    }
    String path = new File(framePath).getAbsoluteFile().toPath().normalize().toString();
    String prefix = oldFolder.getAbsoluteFile().toPath().normalize() + File.separator;
    if (!Strings.CI.startsWith(path, prefix)) {
      return false;
    }
    writeFramePath(resFile, new File(newFolder.getAbsoluteFile(), path.substring(prefix.length())).getPath());
    return true;
  }

  /**
   * Installs a frame file from outside (e.g. extracted from an archive) for the .res file of a table: it is copied
   * into the frames folder of the backglass, named after it, and the .res file is updated.
   *
   * @param sourceBaseName the name of the backglass the frame has been named after, null if unknown
   * @return the installed frame
   */
  @NonNull
  public static File installFrame(@NonNull File resFile, @NonNull File frameFile, @NonNull String frameFileName,
                                  @Nullable String sourceBaseName, @NonNull File targetB2sFile) throws IOException {
    File targetFolder = getFramesFolder(targetB2sFile);
    if (!targetFolder.exists() && !targetFolder.mkdirs()) {
      throw new IOException("Cannot create frames folder " + targetFolder.getAbsolutePath());
    }
    File targetFrame = new File(targetFolder, frameName(frameFileName, sourceBaseName, FilenameUtils.getBaseName(targetB2sFile.getName())));
    Files.copy(frameFile.toPath(), targetFrame.toPath(), StandardCopyOption.REPLACE_EXISTING);
    LOG.info("Installed frame \"{}\" for {}", targetFrame.getAbsolutePath(), resFile.getAbsolutePath());
    updatePath(resFile, readFramePath(resFile), targetFrame);
    return targetFrame;
  }

  /**
   * Deletes the frame of a .res file that is about to be deleted, if it is in the frames folder next to the .res file
   * and no other .res file of this folder uses it. Must be called before the .res file is deleted.
   *
   * @return the frame file to delete once the .res file has gone, null if there is none
   */
  @Nullable
  public static File getFrameToDelete(@NonNull File resFile) {
    String framePath = readFramePath(resFile);
    if (framePath == null) {
      return null;
    }
    File frame = new File(framePath);
    File resFolder = resFile.getAbsoluteFile().getParentFile();
    if (!frame.isFile() || !isSameFile(frame.getParentFile(), new File(resFolder, FRAMES_FOLDER))) {
      return null;
    }
    return isUsedByOther(frame, resFile) ? null : frame;
  }

  /**
   * Deletes the frame (see {@link #getFrameToDelete(File)}) and the frames folder, if it is empty then.
   */
  public static void deleteFrame(@Nullable File frame) {
    if (frame == null || !frame.isFile()) {
      return;
    }
    try {
      Files.delete(frame.toPath());
      LOG.info("Deleted frame \"{}\"", frame.getAbsolutePath());
      File folder = frame.getParentFile();
      String[] remaining = folder.list();
      if (remaining != null && remaining.length == 0 && folder.delete()) {
        LOG.info("Deleted empty frames folder \"{}\"", folder.getAbsolutePath());
      }
    }
    catch (IOException e) {
      LOG.error("Failed to delete frame \"{}\": {}", frame.getAbsolutePath(), e.getMessage(), e);
    }
  }

  //------------------------------------------------------------------------------------------------------------------

  private static void deleteFrameIfUnused(@NonNull File frame, @NonNull File exceptResFile) {
    // the .res files using the frame are in the folder of the frames folder
    File resFolder = frame.getAbsoluteFile().getParentFile().getParentFile();
    File[] resFiles = resFolder != null ? resFolder.listFiles(ScreenResFrame::isScreenResFile) : null;
    if (resFiles != null) {
      for (File other : resFiles) {
        if (!isSameFile(other, exceptResFile) && referencesFrame(other, frame)) {
          LOG.info("Kept frame \"{}\", it is also used by {}", frame.getAbsolutePath(), other.getAbsolutePath());
          return;
        }
      }
    }
    deleteFrame(frame);
  }

  private static boolean isUsedByOther(@NonNull File frame, @NonNull File resFile) {
    File[] resFiles = resFile.getAbsoluteFile().getParentFile().listFiles(ScreenResFrame::isScreenResFile);
    if (resFiles != null) {
      return Arrays.stream(resFiles).anyMatch(other -> !isSameFile(other, resFile) && referencesFrame(other, frame));
    }
    return false;
  }

  private static boolean isScreenResFile(File file) {
    return file.isFile() && (FilenameUtils.isExtension(file.getName().toLowerCase(), "res") || file.getName().equalsIgnoreCase("ScreenRes.txt"));
  }

  private static boolean referencesFrame(@NonNull File resFile, @NonNull File frame) {
    String path = readFramePath(resFile);
    return path != null && isSameFile(new File(path), frame);
  }

  private static void updatePath(@NonNull File resFile, @Nullable String currentPath, @NonNull File frame) throws IOException {
    String newPath = frame.getAbsolutePath();
    if (!newPath.equals(currentPath)) {
      writeFramePath(resFile, newPath);
    }
  }

  static int indexOfFrameLine(@NonNull List<String> lines) {
    // same as BackglassService#readScreenRes: comment lines (incl. the version) do not count
    int value = 0;
    for (int i = 0; i < lines.size(); i++) {
      if (lines.get(i).startsWith("#")) {
        continue;
      }
      if (value++ == FRAME_VALUE_INDEX) {
        return i;
      }
    }
    return -1;
  }

  @NonNull
  private static List<String> readLines(@NonNull File resFile) throws IOException {
    // lenient: a file written with another encoding must not fail, only the frame path is replaced
    String content = new String(Files.readAllBytes(resFile.toPath()), StandardCharsets.UTF_8);
    List<String> lines = new ArrayList<>(Arrays.asList(content.split("\\R", -1)));
    // the trailing line break
    if (!lines.isEmpty() && lines.getLast().isEmpty()) {
      lines.removeLast();
    }
    return lines;
  }

  private static boolean isSameFile(@Nullable File a, @Nullable File b) {
    if (a == null || b == null) {
      return false;
    }
    return a.getAbsoluteFile().toPath().normalize().toString().equalsIgnoreCase(b.getAbsoluteFile().toPath().normalize().toString());
  }
}
