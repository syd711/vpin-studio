package de.mephisto.vpin.restclient.util;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.text.DecimalFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FileUtils {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  private final static Character[] INVALID_WINDOWS_SPECIFIC_CHARS = {'"', '*', '<', '>', '?', '|', '/', '\\', ':'};
  private final static Character[] INVALID_WINDOWS_SPECIFIC_CHARS_WITH_PATH = {'"', '*', '<', '>', '?', '|', '/', ':'};

  /**
   * Builds a game file name relative to the tables folder, as stored by the frontends:
   * "Folder\Table.vpx" on Windows, "Folder/Table.vpx" elsewhere.
   */
  public static String joinGameFileName(@NonNull String folder, @NonNull String name) {
    return folder + File.separator + name;
  }

  /**
   * @return the index of the last '\' or '/' in a relative game file name, -1 if there is none
   */
  public static int lastSeparatorIndex(@NonNull String name) {
    return Math.max(name.lastIndexOf('\\'), name.lastIndexOf('/'));
  }

  public static boolean checkedCopy(@NonNull File source, @NonNull File target) {
    try {
      if (!target.exists() || source.length() != target.length()) {
        if (target.exists() && !target.delete()) {
          LOG.error("Failed to delete target file {} of checked copy {}", target.getAbsolutePath(), source.getAbsolutePath());
          return false;
        }
        org.apache.commons.io.FileUtils.copyFile(source, target);
        LOG.info("Copied {}/({}) to {}", source.getAbsolutePath(), source.length(), target.getAbsolutePath());
        return true;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to execute checked copy: {}", e.getMessage(), e);
    }
    return true;
  }

  public static String replaceWindowsChars(String name) {
    for (Character invalidWindowsSpecificChar : INVALID_WINDOWS_SPECIFIC_CHARS) {
      if (name.contains(String.valueOf(invalidWindowsSpecificChar))) {
        name = name.replaceAll(Pattern.quote(String.valueOf(invalidWindowsSpecificChar)), "-");
      }
    }
    return name;
  }

  /**
   * A valid folder name for the given text, e.g. "Star Wars: Episode I" becomes "Star Wars - Episode I".
   */
  @NonNull
  public static String toFolderName(@Nullable String text) {
    if (text == null) {
      return "";
    }
    String name = text.replace(":", " - ").replaceAll("[\\\\/*?\"<>|\\p{Cntrl}]", "").replaceAll("\\s+", " ").trim();
    // Windows drops trailing dots and spaces of folder names
    return name.replaceAll("[. ]+$", "");
  }

  public static boolean isFileBelowFolder(String folder, String file) {
    String path = folder;
    if (!path.endsWith("/")) {
      path += "/";
    }

    return file.startsWith(path);
  }

  /**
   * Returns true if the given relative path (e.g. a folder name read from a table script or a ROM name)
   * resolves to a location strictly below the folder it is resolved against: not blank, not absolute,
   * no ".." segments and not only consisting of "." segments.
   */
  public static boolean isSafeRelativePath(@Nullable String path) {
    if (path == null || path.isBlank()) {
      return false;
    }
    String p = path.trim().replace('\\', '/');
    if (p.startsWith("/") || p.matches("^[a-zA-Z]:.*")) {
      return false;
    }
    boolean hasName = false;
    for (String segment : p.split("/")) {
      if (segment.equals("..")) {
        return false;
      }
      if (!segment.isEmpty() && !segment.equals(".")) {
        hasName = true;
      }
    }
    return hasName;
  }

  /**
   * Returns true if the given file or folder resolves to a location strictly below the given parent folder.
   * The parent folder itself, anything outside of it and unresolvable paths return false.
   * Use this before deleting a folder whose name has been derived from table data (script, ROM name, etc.).
   */
  public static boolean isStrictlyBelow(@Nullable File parent, @Nullable File fileOrFolder) {
    if (parent == null || fileOrFolder == null) {
      return false;
    }
    try {
      java.nio.file.Path base = parent.getCanonicalFile().toPath();
      java.nio.file.Path target = fileOrFolder.getCanonicalFile().toPath();
      return !target.equals(base) && target.startsWith(base);
    }
    catch (IOException e) {
      LOG.warn("Failed to resolve \"{}\" against \"{}\": {}", fileOrFolder, parent, e.getMessage());
      return false;
    }
  }

  /**
   * Protects the extraction of archives against entries like "../file" that would be written outside of the target folder.
   */
  public static void checkExtractionTarget(@NonNull File targetFolder, @NonNull File file) throws IOException {
    if (!file.toPath().toAbsolutePath().normalize().startsWith(targetFolder.toPath().toAbsolutePath().normalize())) {
      throw new IOException("Archive entry \"" + file + "\" is outside of the target folder \"" + targetFolder + "\"");
    }
  }

  public static boolean isTempFile(File file) {
    String filename = file.getName();
    return Strings.CI.endsWith(filename, "tmp")
        || Strings.CI.endsWith(filename, "crdownload")
        || Strings.CI.endsWith(filename, ".part") // Firefox
        || Strings.CI.endsWith(filename, ".partial")
        || Strings.CI.endsWith(filename, ".opdownload") // Opera
        || Strings.CI.endsWith(filename, ".download") // Safari
        || Strings.CI.startsWith(filename, ".");
    //Should that be case sensitive? Originally was startsWith vs. startsWithIgnoreCase
  }

  public static boolean deleteIfTempFile(@Nullable File file) {
    String tempDir = System.getProperty("java.io.tmpdir");
    if (file != null && file.exists() && file.getAbsolutePath().startsWith(tempDir)) {
      if (file.delete()) {
        LOG.info("Deleted temporary upload file \"" + file.getAbsolutePath() + "\"");
        return true;
      }
      else {
        LOG.error("Failed to deleted temporary upload file \"" + file.getAbsolutePath() + "\"");
      }
    }
    return false;
  }

  public static void deleteIfTempFile(@Nullable List<File> files) {
    if (files != null) {
      for (File f : files) {
        deleteIfTempFile(f);
      }
    }
  }

  public static File createMatchingTempFile(File file) throws IOException {
    File tmpFolder = new File(System.getProperty("java.io.tmpdir"));
    File tempFile = new File(tmpFolder, file.getName());
    if (tempFile.exists() && !tempFile.delete()) {
      throw new IOException("Could not delete existing temp file \"" + tempFile.getAbsolutePath() + "\"");
    }
    return tempFile;
  }

  public static void cloneFile(File original, File targetSubFolder, String updatedName) throws IOException {
    if (original.exists()) {
      String suffix = FilenameUtils.getExtension(original.getName());
      String directB2SFileName = FilenameUtils.getBaseName(updatedName) + "." + suffix;
      File clone = new File(original.getParentFile(), directB2SFileName);
      if (targetSubFolder != null) {
        clone = new File(targetSubFolder, directB2SFileName);
      }
      org.apache.commons.io.FileUtils.copyFile(original, clone);
      LOG.info("Cloned " + clone.getAbsolutePath());
    }
  }

  public static boolean renameToBaseName(File file, String name) {
    String suffix = FilenameUtils.getExtension(file.getName());
    String targetName = name + "." + suffix;
    File newFile = new File(file.getParentFile(), targetName);

    return rename(file, newFile);
  }

  public static boolean assetRename(File file, String oldBaseName, String newBaseName) {
    String suffix = FilenameUtils.getExtension(file.getName());
    String baseName = FilenameUtils.getBaseName(file.getName());

    //append the possible 01... to the base name
    String baseNameSuffix = baseName.substring(oldBaseName.length());
    String targetName = newBaseName + baseNameSuffix + "." + suffix;
    File newFile = new File(file.getParentFile(), targetName);

    return rename(file, newFile);
  }

//  public static boolean delete(@Nullable File file) {
//    if (file != null && file.exists()) {
//      if (file.delete()) {
//        LOG.info("Deleted " + file.getAbsolutePath());
//      }
//      else {
//        LOG.warn("Failed to delete " + file.getAbsolutePath());
//        return false;
//      }
//    }
//    return true;
//  }

  public static boolean rename(File file, File newFile) {
    if (file.exists()) {
      try {
        Files.createDirectories(newFile.getParentFile().toPath());
        Files.move(file.toPath(), newFile.toPath());
        LOG.info("Renamed file \"" + file.getAbsolutePath() + "\" to \"" + newFile.getAbsolutePath() + "\"");
        return true;
      }
      catch (IOException ioe) {
        LOG.warn("Renaming file \"" + file.getAbsolutePath() + "\" to \"" + newFile.getAbsolutePath() + "\" failed. " + ioe.getMessage());
        return false;
      }
    }
    LOG.warn("Renaming file \"" + file.getAbsolutePath() + "\" to \"" + newFile.getAbsolutePath() + "\" failed, the file does not exist.");
    return false;
  }

  public static boolean isEmpty(File folder) {
    if (folder.exists()) {
      File[] files = folder.listFiles();
      return files == null || files.length == 0;
    }
    return true;
  }

  public static boolean isValidFilename(@NonNull String name) {
    for (Character c : INVALID_WINDOWS_SPECIFIC_CHARS) {
      if (name.contains(String.valueOf(c))) {
        return false;
      }
    }
    return true;
  }

  private static final Pattern RESERVED_WINDOWS_NAMES = Pattern.compile("(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?", Pattern.CASE_INSENSITIVE);

  /**
   * A single folder name that is valid on Windows: no path, no reserved device name, no dot or blank at the end.
   */
  public static boolean isValidFolderName(@NonNull String name) {
    return !name.isBlank() && name.equals(name.trim()) && !name.endsWith(".") && isValidFilename(name)
        && name.chars().noneMatch(c -> c < 32) && !RESERVED_WINDOWS_NAMES.matcher(name).matches();
  }

  public static boolean isValidFilenameWithPath(@NonNull String name) {
    for (Character c : INVALID_WINDOWS_SPECIFIC_CHARS_WITH_PATH) {
      if (name.contains(String.valueOf(c))) {
        return false;
      }
    }
    return true;
  }

  public static String readableFileSize(long size) {
    if (size <= 0) return "0";
    final String[] units = new String[]{"B", "kB", "MB", "GB", "TB"};
    int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
    return new DecimalFormat("#,##0.#").format(size / Math.pow(1024, digitGroups)) + " " + units[digitGroups];
  }

  public static File writeBatch(String name, String content) throws IOException {
    File path;
    if (!OSUtil.isMac()) {
      path = new File("./" + name);
    }
    else {
      path = new File(System.getProperty("MAC_WRITE_PATH") + name);
    }

    if (path.exists() && !path.delete()) {
      LOG.error("Failed to delete existing .bat file {}", path.getAbsolutePath());
    }
    Files.write(path.toPath(), content.getBytes());
    LOG.info("Written .bat file {}", path.getAbsolutePath());
    return path;
  }

//  public static boolean deleteFolder(File folder) {
//    if (folder == null || !folder.exists()) {
//      return true;
//    }
//    try {
//      LOG.info("Deleting folder {}", folder.getAbsolutePath());
//      org.apache.commons.io.FileUtils.deleteDirectory(folder);
//    }
//    catch (IOException e) {
//      return false;
//    }
//    return true;
//  }

  public static File uniqueFile(File target) {
    int index = 1;
    String originalBaseName = FilenameUtils.getBaseName(target.getName());
    String suffix = FilenameUtils.getExtension(target.getName());

    while (target.exists()) {
      target = new File(target.getParentFile(), originalBaseName + " (" + index + ")." + suffix);
      index++;
    }
    return target;
  }

  public static File uniqueFolder(File target) {
    int index = 1;
    while (target.exists() && target.isDirectory()) {
      target = new File(target.getParentFile(), target.getName() + " (" + index + ")");
      index++;
    }
    return target;
  }

  //-----------------------------------------------
  public static Pattern assetPattern = Pattern.compile("\\d\\d$");

  public static boolean isDefaultAsset(String filename) {
    String basename = FilenameUtils.getBaseName(filename);
    String baseAssetName = baseUniqueAsset(filename);
    return basename.equals(baseAssetName);
  }

  public static boolean isAssetOf(String filename, String baseAssetName) {
    String basename = baseUniqueAsset(filename);
    return Strings.CI.startsWith(basename, baseAssetName);
  }

  public static String baseUniqueAsset(String filename) {
    String basename = FilenameUtils.removeExtension(filename).trim();
    Matcher match = assetPattern.matcher(basename);
    if (match.find()) {
      basename = match.replaceAll("").trim();
    }
    return basename;
  }

  public static File uniqueAsset(File target) {
    int index = 1;
    String originalBaseName = FilenameUtils.getBaseName(target.getName());
    String suffix = FilenameUtils.getExtension(target.getName());

    while (target.exists()) {
      String segment = String.format("%02d", index++);
      target = new File(target.getParentFile(), originalBaseName + segment + "." + suffix);
    }
    return target;
  }

  //----------------------------------

  // up to 3 digits, a year like "(1996)" stays part of the name
  static Pattern filePattern = Pattern.compile(" \\(\\d{1,3}\\)$");

  public static boolean equalsUniqueFile(String file1, String file2) {
    return Strings.CI.equals(fromUniqueFile(file1), fromUniqueFile(file2));
  }

  /**
   * subfolder/Ace Of Speed (Original 2019) (2).directb2s => subfolder/Ace Of Speed (Original 2019).directb2s
   */
  public static String fromUniqueFile(String filename) {
    String basename = FilenameUtils.removeExtension(filename).trim();
    Matcher match = filePattern.matcher(basename);
    if (match.find()) {
      basename = match.replaceAll("");
    }
    return basename + "." + FilenameUtils.getExtension(filename);
  }

  /**
   * subfolder/Ace Of Speed (Original 2019) (2).directb2s => subfolder/Ace Of Speed (Original 2019)
   */
  public static String baseUniqueFile(String filename) {
    String basename = FilenameUtils.removeExtension(filename).trim();
    Matcher match = filePattern.matcher(basename);
    if (match.find()) {
      basename = match.replaceAll("");
    }
    return basename;
  }

  public static boolean isMainFilename(String filename) {
    return filename.equals(fromUniqueFile(filename));
  }

  public static boolean baseNameMatches(@Nullable String file1, @Nullable String file2) {
    if (file1 == null || file2 == null) {
      return false;
    }

    String base1 = FilenameUtils.getBaseName(file1);
    String base2 = FilenameUtils.getBaseName(file2);
    return base1.equalsIgnoreCase(base2);
  }

  public static void findFileRecursive(File directory, List<String> extensions, String term, List<File> result) {
    if (!directory.isDirectory()) {
      return;
    }

    File[] files = directory.listFiles();
    if (files != null) {
      for (File file : files) {
        if (file.isDirectory()) {
          findFileRecursive(file, extensions, term, result);
        }
        else {
          String ext = FilenameUtils.getExtension(file.getName());
          if (extensions.contains(ext.toLowerCase()) && file.getName().toLowerCase().contains(term.toLowerCase())) {
            result.add(file);
          }
        }
      }
    }
  }
}
