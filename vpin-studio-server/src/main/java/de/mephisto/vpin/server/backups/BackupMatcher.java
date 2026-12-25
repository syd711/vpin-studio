package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.games.Game;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Decides which backups belong to which table. The display name is not unique (several versions of the same
 * table usually share it), so a backup belongs to a table when the game file name stored in its manifest matches,
 * or when the table has been moved to another emulator, see {@link #isBackupOfMovedTable(TableDetails, Game)}.
 */
public class BackupMatcher {

  private static final String INVALID_CHARS = "[\\\\/:*?\"<>|]";

  public static boolean isBackupOf(@Nullable TableDetails manifest, @NonNull Game game) {
    if (manifest == null || StringUtils.isEmpty(manifest.getGameFileName()) || StringUtils.isEmpty(game.getGameFileName())) {
      return false;
    }
    if (!normalize(manifest.getGameFileName()).equalsIgnoreCase(normalize(game.getGameFileName()))) {
      return isBackupOfMovedTable(manifest, game);
    }
    // restored into another emulator, the manifest still carries the old one, so only compare when both are known
    if (manifest.getEmulatorId() <= 0 || game.getEmulatorId() <= 0 || manifest.getEmulatorId() == game.getEmulatorId()) {
      return true;
    }
    // moved to another emulator with the same path (no folder of its own there)
    return isBackupOfMovedTable(manifest, game);
  }

  /**
   * Like {@link #isBackupOf(TableDetails, Game)}, but a backup of another emulator only belongs to a moved table if the
   * table it was made of no longer exists: a table with the same file and display name may be installed on both
   * emulators (e.g. kept on 10.8 while trying 10.9), each one has its own backups then.
   *
   * @param sourceTableExists whether the table of the manifest (its emulator and game file name) is still installed
   */
  public static boolean isBackupOf(@Nullable TableDetails manifest, @NonNull Game game, @NonNull Predicate<TableDetails> sourceTableExists) {
    if (!isBackupOf(manifest, game)) {
      return false;
    }
    return !isBackupOfMovedTable(manifest, game) || !sourceTableExists.test(manifest);
  }

  /**
   * A table moved to (or restored into) another emulator keeps its file name and display name, but usually gets its own
   * folder there (always for VPX 10.8.1/10.9), so the path of the manifest may no longer match. Its backups still belong
   * to it when the file name and the display name are the same and the emulators differ. On the same emulator only a table
   * of the tables folder that was restored into its own folder matches. A copy
   * matches too, {@link #isBackupOf(TableDetails, Game, Predicate)} excludes it as long as the original is installed.
   */
  static boolean isBackupOfMovedTable(@NonNull TableDetails manifest, @NonNull Game game) {
    if (manifest.getEmulatorId() <= 0 || game.getEmulatorId() <= 0) {
      return false;
    }
    if (manifest.getEmulatorId() == game.getEmulatorId()) {
      return isBackupOfTableInOwnFolder(manifest, game);
    }
    if (StringUtils.isBlank(manifest.getGameDisplayName()) || !manifest.getGameDisplayName().trim().equalsIgnoreCase(StringUtils.trimToEmpty(game.getGameDisplayName()))) {
      return false;
    }
    return FilenameUtils.getName(normalize(manifest.getGameFileName())).equalsIgnoreCase(FilenameUtils.getName(normalize(game.getGameFileName())));
  }

  /**
   * A backup of a table of the tables folder ("Table.vpx") is restored into a folder of its own on VPX 10.8.1+, named after
   * the table file and with an index if that folder exists ("Table (1)/Table.vpx"), see {@link BackupInstallerJob}.
   */
  private static boolean isBackupOfTableInOwnFolder(@NonNull TableDetails manifest, @NonNull Game game) {
    String backupPath = normalize(manifest.getGameFileName());
    String gamePath = normalize(game.getGameFileName());
    int separator = gamePath.indexOf('/');
    if (backupPath.contains("/") || separator <= 0 || !gamePath.substring(separator + 1).equalsIgnoreCase(backupPath)) {
      return false;
    }
    String folder = gamePath.substring(0, separator);
    String tableName = FilenameUtils.getBaseName(backupPath);
    return folder.toLowerCase().startsWith(tableName.toLowerCase()) && folder.substring(tableName.length()).matches("( \\(\\d+\\))*");
  }

  /**
   * @return the base name of the backup file for the given display name: path separators and characters
   * that are invalid for Windows file names are replaced, e.g. "AC/DC (Premium)" becomes "AC-DC (Premium)"
   */
  @NonNull
  public static String toBackupBaseName(@Nullable String displayName, @NonNull String gameFileName) {
    String name = displayName == null ? "" : displayName.replaceAll(INVALID_CHARS, "-").trim();
    // trailing dots and blanks are dropped by Windows
    name = name.replaceAll("[. ]+$", "");
    if (StringUtils.isEmpty(name)) {
      name = FilenameUtils.getBaseName(gameFileName.replace('\\', '/'));
    }
    return name;
  }

  private static String normalize(String gameFileName) {
    return gameFileName.replace('\\', '/');
  }
}
