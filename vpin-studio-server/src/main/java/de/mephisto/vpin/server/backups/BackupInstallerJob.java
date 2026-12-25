package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.jobs.Job;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.UniversalUploadService;
import de.mephisto.vpin.server.highscores.cards.CardService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.List;
import java.util.Locale;

public class BackupInstallerJob implements Job {
  private final static Logger LOG = LoggerFactory.getLogger(BackupInstallerJob.class);

  private final BackupDescriptor backupDescriptor;
  private final UniversalUploadService universalUploadService;
  private final GameService gameService;
  private final GameEmulator gameEmulator;
  private final CardService cardService;
  private final Locale locale;
  private final boolean replaceExisting;
  private final VpxSettingsService vpxSettingsService;
  private final List<String> enablePlugins;

  public BackupInstallerJob(@NonNull BackupDescriptor backupDescriptor,
                            @NonNull UniversalUploadService universalUploadService,
                            @NonNull GameService gameService,
                            @NonNull GameEmulator gameEmulator,
                            @NonNull CardService cardService,
                            @NonNull Locale locale,
                            boolean replaceExisting,
                            @NonNull VpxSettingsService vpxSettingsService,
                            @NonNull List<String> enablePlugins) {
    this.backupDescriptor = backupDescriptor;
    this.universalUploadService = universalUploadService;
    this.gameService = gameService;
    this.gameEmulator = gameEmulator;
    this.cardService = cardService;
    this.locale = locale;
    this.replaceExisting = replaceExisting;
    this.vpxSettingsService = vpxSettingsService;
    this.enablePlugins = enablePlugins;
  }

  @Override
  public void execute(JobDescriptor result) {
    Thread.currentThread().setName("Backup Installer for " + backupDescriptor.getFilename());

    TableDetails tableDetails = backupDescriptor.getTableDetails();
    String gameFileName = tableDetails != null ? tableDetails.getGameFileName() : null;
    if (StringUtils.isEmpty(gameFileName)) {
      // listed, but the manifest could not be read, e.g. created with another account
      result.setError(ServerMessages.get("backup.error.unreadable", locale, backupDescriptor.getFilename()));
      return;
    }

    try {
      vpxSettingsService.enablePlugins(gameEmulator, enablePlugins);

      UploadDescriptor uploadDescriptor = new UploadDescriptor();
      uploadDescriptor.setOriginalUploadFileName(backupDescriptor.getFilename());
      uploadDescriptor.setEmulatorId(gameEmulator.getId());
      uploadDescriptor.setTempFilename(backupDescriptor.getAbsoluteFileName());
      uploadDescriptor.setBackupRestoreMode(true);
      uploadDescriptor.setAutoFill(false);
      uploadDescriptor.setAsync(false);

      // a table that is still installed is replaced, unless it should be installed a second time
      Game existingGame = replaceExisting ? findExistingGame(tableDetails, gameFileName) : null;
      if (existingGame != null) {
        LOG.info("Restoring backup \"{}\" over the existing table \"{}\"", backupDescriptor.getFilename(), existingGame.getGameDisplayName());
        uploadDescriptor.setGameId(existingGame.getId());
        uploadDescriptor.setUploadType(UploadType.uploadAndReplace);
      }
      else {
        // the table goes back into the folder it was backed up from (stored with '\' on Windows, '/' elsewhere)
        int separatorIndex = FileUtils.lastSeparatorIndex(gameFileName);
        if (separatorIndex > 0) {
          uploadDescriptor.setFolderBasedImport(true);
          uploadDescriptor.setSubfolderName(resolveSubfolder(gameEmulator, gameFileName));
        }
        else if (isPerTableEmulator(gameEmulator)) {
          // VPX 10.8.1+ keeps each table in its own folder; VPX 10.9 finds the ROM, ALT sound, PUP pack, ... of a table
          // only there, see GameMediaService#uploadAndImport. Named after the table file, like an uploaded table.
          String folderName = FilenameUtils.getBaseName(gameFileName.replace('\\', '/'));
          uploadDescriptor.setFolderBasedImport(true);
          uploadDescriptor.setSubfolderName(FileUtils.uniqueFolder(new File(gameEmulator.getGamesFolder(), folderName)).getName());
          LOG.info("Restoring \"{}\" into the table folder \"{}\" of the emulator \"{}\"", gameFileName,
              uploadDescriptor.getSubfolderName(), gameEmulator.getName());
        }
        uploadDescriptor.setUploadType(UploadType.uploadAndImport);
      }

      universalUploadService.process(uploadDescriptor);
      if (!StringUtils.isEmpty(uploadDescriptor.getError())) {
        result.setError(ServerMessages.get("backup.error.restore_failed", locale, uploadDescriptor.getError()));
        return;
      }

      Game game = gameService.getGame(uploadDescriptor.getGameId());
      if (game != null) {
        cardService.generateHighscoreCard(game);
      }
    }
    catch (Exception e) {
      LOG.error("Restore of \"{}\" failed: {}", backupDescriptor.getFilename(), e.getMessage(), e);
      result.setError(ServerMessages.get("backup.error.restore_failed", locale, e.getMessage()));
    }
  }

  /**
   * The folder the table was backed up from. If it still has this table there, a second one gets its own folder on
   * VPX 10.8.1+: both would share the NVRAM, user files, ... next to them otherwise.
   */
  static String resolveSubfolder(@NonNull GameEmulator emulator, @NonNull String gameFileName) {
    String path = gameFileName.replace('\\', '/');
    String subfolder = path.substring(0, path.lastIndexOf('/'));
    if (!isPerTableEmulator(emulator) || !new File(emulator.getGamesFolder(), path).exists()) {
      return subfolder;
    }
    String name = FileUtils.uniqueFolder(new File(emulator.getGamesFolder(), subfolder)).getName();
    int parent = subfolder.lastIndexOf('/');
    return parent > 0 ? subfolder.substring(0, parent + 1) + name : name;
  }

  /**
   * A table with the same name on another emulator is only the moved table of the backup if the backed up table is gone:
   * one still installed on its own emulator is another table, which must not be replaced.
   */
  private boolean isSourceTableInstalled(@NonNull TableDetails manifest) {
    if (manifest.getEmulatorId() <= 0 || manifest.getGameFileName() == null) {
      return false;
    }
    String fileName = manifest.getGameFileName();
    return gameService.getGameByFilename(manifest.getEmulatorId(), fileName) != null
        || (fileName.contains("/") && gameService.getGameByFilename(manifest.getEmulatorId(), fileName.replace('/', '\\')) != null);
  }

  /**
   * The installed table the backup belongs to: the one with its file name, or the table that has been moved to this
   * emulator since the backup was made (it got its own folder there), see {@link BackupMatcher}. A moved table is only
   * replaced when exactly one table matches.
   */
  @Nullable
  private Game findExistingGame(@NonNull TableDetails tableDetails, @NonNull String gameFileName) {
    Game game = gameService.getGameByFilename(gameEmulator.getId(), gameFileName);
    if (game != null) {
      return game;
    }
    List<Game> moved = gameService.getGamesByEmulator(gameEmulator.getId()).stream()
        .filter(candidate -> BackupMatcher.isBackupOf(tableDetails, candidate, this::isSourceTableInstalled))
        .toList();
    if (moved.size() == 1) {
      LOG.info("Backup \"{}\" belongs to \"{}\", which has been moved to \"{}\"", backupDescriptor.getFilename(),
          moved.getFirst().getGameFileName(), gameEmulator.getName());
      return moved.getFirst();
    }
    if (moved.size() > 1) {
      LOG.warn("Backup \"{}\" matches {} tables of \"{}\", none of them is replaced", backupDescriptor.getFilename(), moved.size(), gameEmulator.getName());
    }
    return null;
  }

  static boolean isPerTableEmulator(@NonNull GameEmulator emulator) {
    return emulator.isVpxEmulator() && emulator.getGamesFolder() != null && emulator.isPerTableFileStructureSupported();
  }
}
