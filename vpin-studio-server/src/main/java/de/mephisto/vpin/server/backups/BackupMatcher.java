package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.games.Game;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Decides which backups belong to which table. The display name is not unique (several versions of the same
 * table usually share it), so a backup belongs to a table when the game file name stored in its manifest matches.
 */
public class BackupMatcher {

  private static final String INVALID_CHARS = "[\\\\/:*?\"<>|]";

  public static boolean isBackupOf(@Nullable TableDetails manifest, @NonNull Game game) {
    if (manifest == null || StringUtils.isEmpty(manifest.getGameFileName()) || StringUtils.isEmpty(game.getGameFileName())) {
      return false;
    }
    if (!normalize(manifest.getGameFileName()).equalsIgnoreCase(normalize(game.getGameFileName()))) {
      return false;
    }
    // restored into another emulator, the manifest still carries the old one, so only compare when both are known
    return manifest.getEmulatorId() <= 0 || game.getEmulatorId() <= 0 || manifest.getEmulatorId() == game.getEmulatorId();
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
