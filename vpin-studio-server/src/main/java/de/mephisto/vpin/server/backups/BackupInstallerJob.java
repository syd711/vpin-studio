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
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

  public BackupInstallerJob(@NonNull BackupDescriptor backupDescriptor,
                            @NonNull UniversalUploadService universalUploadService,
                            @NonNull GameService gameService,
                            @NonNull GameEmulator gameEmulator,
                            @NonNull CardService cardService,
                            @NonNull Locale locale,
                            boolean replaceExisting) {
    this.backupDescriptor = backupDescriptor;
    this.universalUploadService = universalUploadService;
    this.gameService = gameService;
    this.gameEmulator = gameEmulator;
    this.cardService = cardService;
    this.locale = locale;
    this.replaceExisting = replaceExisting;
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
      UploadDescriptor uploadDescriptor = new UploadDescriptor();
      uploadDescriptor.setOriginalUploadFileName(backupDescriptor.getFilename());
      uploadDescriptor.setEmulatorId(gameEmulator.getId());
      uploadDescriptor.setTempFilename(backupDescriptor.getAbsoluteFileName());
      uploadDescriptor.setBackupRestoreMode(true);
      uploadDescriptor.setAutoFill(false);
      uploadDescriptor.setAsync(false);

      // a table that is still installed is replaced, unless it should be installed a second time
      Game existingGame = replaceExisting ? gameService.getGameByFilename(gameEmulator.getId(), gameFileName) : null;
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
          uploadDescriptor.setSubfolderName(gameFileName.substring(0, separatorIndex).replace('\\', '/'));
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
}
