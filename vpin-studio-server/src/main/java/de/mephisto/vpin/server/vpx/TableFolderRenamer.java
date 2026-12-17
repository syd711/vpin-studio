package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.server.directb2s.BackglassDisplaysFile;
import de.mephisto.vpin.server.directb2s.ScreenResFrame;
import de.mephisto.vpin.server.frontend.standalone.StandaloneMediaAccessStrategy;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Renames a table folder on disk, together with the files in it that are named after the folder:
 * <ul>
 *   <li>the files next to the table (backglass, .info, .ini, ...), unless a table of the folder has the same name: they
 *   belong to this table then and keep their name</li>
 *   <li>the media of the medias folder, {@code (Type) <folder name>.ext}</li>
 * </ul>
 * The absolute frame path of the .res files is updated too. All steps can be reverted with {@link #undo()}.
 */
public class TableFolderRenamer {
  private final static Logger LOG = LoggerFactory.getLogger(TableFolderRenamer.class);

  private interface Step {
    void run() throws IOException;
  }

  private final File folder;
  private final File target;
  private final Deque<Step> undoSteps = new ArrayDeque<>();

  public TableFolderRenamer(@NonNull File folder, @NonNull String name) {
    this.folder = folder.getAbsoluteFile();
    this.target = new File(this.folder.getParentFile(), name);
  }

  @NonNull
  public File getTarget() {
    return target;
  }

  /**
   * Renames the folder and its files. If a step fails, the previous ones are reverted.
   */
  public void rename() throws IOException {
    if (!folder.isDirectory()) {
      throw new IOException("The table folder \"" + folder.getAbsolutePath() + "\" does not exist.");
    }
    //a name that differs in its case only is the same folder on Windows
    if (target.exists() && !Files.isSameFile(folder.toPath(), target.toPath())) {
      throw new IOException("The folder \"" + target.getName() + "\" already exists.");
    }

    try {
      move(folder, target);
    }
    catch (IOException e) {
      LOG.error("Failed to rename table folder \"{}\": {}", folder.getAbsolutePath(), e.getMessage(), e);
      throw new IOException("The folder \"" + folder.getName() + "\" can't be renamed, a file in it may be in use.", e);
    }

    try {
      renameCompanionFiles();
      renameMedias();
      updateResFiles();
    }
    catch (IOException e) {
      undo();
      throw e;
    }
    LOG.info("Renamed table folder \"{}\" to \"{}\"", folder.getAbsolutePath(), target.getAbsolutePath());
  }

  /**
   * Reverts everything in reverse order. A failing step does not keep the others from being reverted.
   */
  public void undo() {
    while (!undoSteps.isEmpty()) {
      try {
        undoSteps.pop().run();
      }
      catch (IOException e) {
        LOG.error("Failed to revert the renaming of table folder \"{}\": {}", folder.getAbsolutePath(), e.getMessage(), e);
      }
    }
  }

  private void renameCompanionFiles() throws IOException {
    File[] files = target.listFiles(File::isFile);
    if (files == null) {
      return;
    }
    for (File file : files) {
      if (isTable(file) && FilenameUtils.getBaseName(file.getName()).equalsIgnoreCase(folder.getName())) {
        LOG.info("The files named \"{}\" belong to the table of this name, they are not renamed.", folder.getName());
        return;
      }
    }
    for (File file : files) {
      //"Twister (1).directb2s" is a version of the backglass "Twister.directb2s", "Twister.B2SPro.displays.xml" belongs to "Twister.B2SPro"
      String fileName = BackglassDisplaysFile.toBackglassFileName(file.getName());
      String baseName = FilenameUtils.getBaseName(fileName);
      if (isTable(file) || (!baseName.equalsIgnoreCase(folder.getName()) && !FileUtils.baseUniqueFile(fileName).equalsIgnoreCase(folder.getName()))) {
        continue;
      }
      renameFile(file, target.getName() + file.getName().substring(folder.getName().length()));
    }
  }

  private void renameMedias() throws IOException {
    File[] files = new File(target, VpxMediasFolder.NAME).listFiles(File::isFile);
    if (files == null) {
      return;
    }
    for (File file : files) {
      String name = StandaloneMediaAccessStrategy.renameMediaFileName(file.getName(), folder.getName(), target.getName());
      if (name != null) {
        renameFile(file, name);
      }
    }
  }

  private void updateResFiles() throws IOException {
    File[] files = target.listFiles(f -> f.isFile() && FilenameUtils.isExtension(f.getName().toLowerCase(), "res", "txt"));
    if (files == null) {
      return;
    }
    for (File file : files) {
      if (file.getName().toLowerCase().endsWith(".txt") && !file.getName().equalsIgnoreCase("ScreenRes.txt")) {
        continue;
      }
      if (ScreenResFrame.replaceFolder(file, folder, target)) {
        undoSteps.push(() -> ScreenResFrame.replaceFolder(file, target, folder));
      }
    }
  }

  private void renameFile(@NonNull File file, @NonNull String name) throws IOException {
    File renamed = new File(file.getParentFile(), name);
    if (renamed.exists() && !Files.isSameFile(file.toPath(), renamed.toPath())) {
      LOG.warn("Kept \"{}\", \"{}\" already exists.", file.getAbsolutePath(), renamed.getName());
      return;
    }
    move(file, renamed);
  }

  private void move(@NonNull File from, @NonNull File to) throws IOException {
    moveFile(from, to);
    undoSteps.push(() -> moveFile(to, from));
  }

  /**
   * Files.move() does nothing if both names are the same file, so a change of the case needs a temporary name.
   */
  private static void moveFile(@NonNull File from, @NonNull File to) throws IOException {
    if (!from.getName().equalsIgnoreCase(to.getName())) {
      Files.move(from.toPath(), to.toPath());
      return;
    }
    if (from.getName().equals(to.getName())) {
      return;
    }
    File tmp = new File(from.getParentFile(), from.getName() + ".renaming");
    Files.move(from.toPath(), tmp.toPath());
    try {
      Files.move(tmp.toPath(), to.toPath());
    }
    catch (IOException e) {
      Files.move(tmp.toPath(), from.toPath());
      throw e;
    }
  }

  private static boolean isTable(@NonNull File file) {
    return FilenameUtils.isExtension(file.getName().toLowerCase(), "vpx", "vpt");
  }
}
