package de.mephisto.vpin.server.vpx;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The background image of a layout file (.nix) created by the Studio: {@code <table>.nix.<png|jpg|webp>} next to the
 * table. The layout file contains its name, so both have to be changed together.
 */
public final class NixiePictures {
  private final static Logger LOG = LoggerFactory.getLogger(NixiePictures.class);

  static final List<String> SUFFIXES = List.of("png", "jpg", "jpeg", "webp");

  private NixiePictures() {
  }

  /** the existing background images of the table */
  @NonNull
  public static List<File> find(@NonNull File tableFile) {
    return find(tableFile.getParentFile(), FilenameUtils.getBaseName(tableFile.getName()));
  }

  @NonNull
  private static List<File> find(@NonNull File folder, @NonNull String baseName) {
    List<File> result = new ArrayList<>();
    for (String suffix : SUFFIXES) {
      File file = new File(folder, baseName + ".nix." + suffix);
      if (file.isFile()) {
        result.add(file);
      }
    }
    return result;
  }

  /**
   * To be called after the layout file has been copied: copies the images too and changes their names in the new file.
   */
  public static void copy(@NonNull File sourceTable, @NonNull File targetTable) throws IOException {
    String target = FilenameUtils.getBaseName(targetTable.getName());
    for (File file : find(sourceTable)) {
      File copy = new File(targetTable.getParentFile(), target + ".nix." + FilenameUtils.getExtension(file.getName()));
      if (!copy.getAbsoluteFile().equals(file.getAbsoluteFile())) {
        FileUtils.copyFile(file, copy);
        replaceName(targetTable.getParentFile(), target, file.getName(), copy.getName());
      }
    }
  }

  /**
   * To be called after the layout file has been renamed.
   */
  public static void rename(@NonNull File folder, @NonNull String oldBaseName, @NonNull String newBaseName) {
    for (File file : find(folder, oldBaseName)) {
      File renamed = new File(folder, newBaseName + ".nix." + FilenameUtils.getExtension(file.getName()));
      try {
        if (file.renameTo(renamed)) {
          replaceName(folder, newBaseName, file.getName(), renamed.getName());
        }
        else {
          LOG.error("Failed to rename {} to {}", file.getAbsolutePath(), renamed.getName());
        }
      }
      catch (IOException e) {
        LOG.error("Failed to update the layout file for {}: {}", renamed.getAbsolutePath(), e.getMessage(), e);
      }
    }
  }

  private static void replaceName(@NonNull File folder, @NonNull String baseName, @NonNull String oldName, @NonNull String newName) throws IOException {
    File layout = new File(folder, baseName + ".nix");
    if (layout.isFile() && !oldName.equals(newName)) {
      String text = Files.readString(layout.toPath(), StandardCharsets.UTF_8);
      Files.writeString(layout.toPath(), text.replace("./" + oldName, "./" + newName), StandardCharsets.UTF_8);
    }
  }
}
