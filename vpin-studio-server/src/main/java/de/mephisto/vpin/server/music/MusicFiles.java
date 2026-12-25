package de.mephisto.vpin.server.music;

import de.mephisto.vpin.restclient.util.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

/**
 * Looks up the music files a table script references ({@code Game#getAssets()}) in a music folder.
 */
public class MusicFiles {
  private final static Logger LOG = LoggerFactory.getLogger(MusicFiles.class);

  private MusicFiles() {
  }

  /**
   * Skips patterns that can not be music files. Names with a colon are script texts (e.g. "Setting BG Music:*.mp3"),
   * the FilenameUtils throw an exception for them on Windows.
   */
  static boolean isIgnoredAsset(@Nullable String asset) {
    return StringUtils.isBlank(asset) || asset.contains(":") || asset.contains("/.mp3") || asset.contains("/*.mp3");
  }

  /**
   * @param assets the references of the table script, separated by "|"
   * @return true if the music folder has at least one of the files. Patterns without any text, e.g. "*.mp3", match the
   * files of all tables and are not considered.
   */
  public static boolean containsAny(@NonNull File musicFolder, @Nullable String assets) {
    if (StringUtils.isBlank(assets) || !musicFolder.isDirectory()) {
      return false;
    }
    for (String asset : assets.split("\\|")) {
      if (!isIgnoredAsset(asset) && !StringUtils.remove(FilenameUtils.getBaseName(asset), '*').isEmpty() && exists(musicFolder, asset)) {
        return true;
      }
    }
    return false;
  }

  /**
   * @param asset the path relative to the music folder, "*" matches any text but no folder separator
   */
  static boolean exists(@NonNull File musicFolder, @NonNull String asset) {
    String path = StringUtils.stripStart(asset.replace('\\', '/'), "/");
    if (isIgnoredAsset(path) || !FileUtils.isSafeRelativePath(path)) {
      return false;
    }
    try {
      return exists(musicFolder, path.split("/"), 0);
    }
    catch (Exception e) {
      LOG.warn("Failed to check asset {} in {}: {}", asset, musicFolder.getAbsolutePath(), e.getMessage());
      return false;
    }
  }

  private static boolean exists(@NonNull File folder, @NonNull String[] segments, int index) {
    String segment = segments[index];
    boolean last = index == segments.length - 1;
    if (!segment.contains("*")) {
      File file = new File(folder, segment);
      return last ? file.isFile() : file.isDirectory() && exists(file, segments, index + 1);
    }
    File[] files = folder.listFiles(f -> last == f.isFile() && FilenameUtils.wildcardMatchOnSystem(f.getName(), segment));
    if (files == null) {
      return false;
    }
    for (File file : files) {
      if (last || exists(file, segments, index + 1)) {
        return true;
      }
    }
    return false;
  }
}
