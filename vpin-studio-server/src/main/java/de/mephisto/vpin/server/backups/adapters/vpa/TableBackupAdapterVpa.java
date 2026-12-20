package de.mephisto.vpin.server.backups.adapters.vpa;

import de.mephisto.vpin.commons.utils.TrashBin;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import de.mephisto.vpin.restclient.backups.BackupPackageInfo;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.preferences.BackupSettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.ZipUtil;
import de.mephisto.vpin.server.backups.BackupDescriptor;
import de.mephisto.vpin.server.backups.BackupMatcher;
import de.mephisto.vpin.server.backups.BackupSource;
import de.mephisto.vpin.server.backups.BackupSourceAdapter;
import de.mephisto.vpin.server.backups.adapters.TableBackupAdapter;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.util.ServerMessages;
import net.lingala.zip4j.ZipFile;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

public class TableBackupAdapterVpa implements TableBackupAdapter {
  private final static Logger LOG = LoggerFactory.getLogger(TableBackupAdapterVpa.class);

  /**
   * Upper bound for the progress while packing, the remaining steps are the rename and the cache invalidation.
   */
  private static final double MAX_PACKING_PROGRESS = 0.95;

  private final VpaService vpaService;
  private final BackupSourceAdapter sourceAdapter;
  private final Game game;
  private final TableDetails tableDetails;
  private final BackupSettings backupSettings;
  private final Locale locale;
  private final Predicate<TableDetails> sourceTableExists;
  private volatile boolean cancelled = false;

  public TableBackupAdapterVpa(@NonNull VpaService vpaService,
                               @NonNull BackupSourceAdapter sourceAdapter,
                               @NonNull Game game,
                               @NonNull TableDetails tableDetails,
                               @NonNull BackupSettings backupSettings,
                               @NonNull Locale locale,
                               @NonNull Predicate<TableDetails> sourceTableExists) {
    this.sourceTableExists = sourceTableExists;
    this.vpaService = vpaService;
    this.sourceAdapter = sourceAdapter;
    this.game = game;
    this.tableDetails = tableDetails;
    this.backupSettings = backupSettings;
    this.locale = locale;
  }

  public void createBackup(JobDescriptor jobDescriptor) {
    LOG.info("********************* Table Backup: {} ***********************************", game.getGameDisplayName());
    BackupSource backupSource = sourceAdapter.getBackupSource();
    File targetFolder = new File(backupSource.getLocation());
    if (!targetFolder.isDirectory()) {
      LOG.error("Backup folder \"{}\" not found, cancelled backup of {}", targetFolder.getAbsolutePath(), game.getGameDisplayName());
      jobDescriptor.setError(ServerMessages.get("backup.error.folder_missing", locale, targetFolder.getAbsolutePath()));
      return;
    }

    jobDescriptor.setStatus(ServerMessages.get("backup.job.running", locale, game.getGameDisplayName()));

    // the existing backups of this table, identified by the manifest, not by the file name; the backup of a table with
    // the same name on another emulator only if that one has been moved here, never one of a table still installed
    List<File> ownBackups = new ArrayList<>();
    for (BackupDescriptor descriptor : sourceAdapter.getBackupDescriptors()) {
      if (BackupMatcher.isBackupOf(descriptor.getTableDetails(), game, sourceTableExists)) {
        ownBackups.add(new File(targetFolder, descriptor.getFilename()));
      }
    }

    String baseName = BackupMatcher.toBackupBaseName(game.getGameDisplayName(), game.getGameFileName());
    File target = new File(targetFolder, baseName + ".vpa");
    // never write over the backup of another table, and only over an own one when overwriting is enabled
    if (target.exists() && !(backupSettings.isOverwriteBackup() && ownBackups.contains(target))) {
      target = FileUtils.uniqueFile(target);
    }

    // packed next to the target, so that the final step is an atomic rename on the same volume
    File temporaryTarget = new File(targetFolder, target.getName() + ".tmp");
    List<String> failedFiles = new ArrayList<>();
    long start = System.currentTimeMillis();
    try {
      if (temporaryTarget.exists() && !temporaryTarget.delete()) {
        throw new IOException("Failed to delete existing temporary file " + temporaryTarget.getAbsolutePath());
      }

      long totalSizeExpected = vpaService.calculateTotalSize(game);
      LOG.info("Calculated total approx. size of {} for the archive of {}", FileUtils.readableFileSize(totalSizeExpected), game.getGameDisplayName());
      LOG.info("Packaging {} into {}", game.getGameDisplayName(), temporaryTarget.getAbsolutePath());

      BackupPackageInfo packageInfo = new BackupPackageInfo();
      try (ZipFile zipOut = vpaService.createProtectedArchive(temporaryTarget)) {
        vpaService.createBackup(packageInfo, jobDescriptor, (fileToZip, fileName) -> {
          if (isCancelled(jobDescriptor)) {
            return;
          }

          jobDescriptor.setStatus(ServerMessages.get("upload.job.processing", locale, fileToZip.getAbsolutePath()));
          if (totalSizeExpected > 0 && temporaryTarget.exists()) {
            double progress = (double) temporaryTarget.length() / totalSizeExpected;
            jobDescriptor.setProgress(Math.min(progress, MAX_PACKING_PROGRESS));
          }
          try {
            ZipUtil.zipFileEncrypted(fileToZip, fileName, zipOut);
          }
          catch (IOException ioe) {
            LOG.error("Cannot add {} to the backup of {}: {}", fileToZip.getAbsolutePath(), game.getGameDisplayName(), ioe.getMessage(), ioe);
            failedFiles.add(fileToZip.getName());
          }
        }, game, tableDetails);

        if (isCancelled(jobDescriptor)) {
          LOG.info("Backup of {} was cancelled, existing backups are kept.", game.getGameDisplayName());
          return;
        }

        if (!failedFiles.isEmpty()) {
          jobDescriptor.setError(ServerMessages.get("backup.error.files_failed", locale, game.getGameDisplayName(), String.join(", ", failedFiles)));
          return;
        }

        writePackageInfo(packageInfo, zipOut);
      }

      // the new backup is complete: replace the previous one in a single step
      try {
        Files.move(temporaryTarget.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      }
      catch (AtomicMoveNotSupportedException e) {
        // e.g. some network shares
        Files.move(temporaryTarget.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      LOG.info("Finished packing of {}, took {} seconds, {}", target.getAbsolutePath(), ((System.currentTimeMillis() - start) / 1000), FileUtils.readableFileSize(target.length()));

      if (backupSettings.isOverwriteBackup()) {
        for (File ownBackup : ownBackups) {
          if (!ownBackup.equals(target) && ownBackup.exists()) {
            LOG.info("Removing previous backup {}", ownBackup.getAbsolutePath());
            if (!TrashBin.moveTo(ownBackup) && ownBackup.exists()) {
              LOG.error("Failed to delete previous backup file {}", ownBackup.getAbsolutePath());
            }
          }
        }
      }

      // capped below 1: TableBackupJob still has to invalidate the backup cache
      // after this returns, and progress >= 1 marks the job as finished for pollers
      jobDescriptor.setProgress(0.99);
    }
    catch (Exception e) {
      LOG.error("Create VPA for {} failed: {}", game.getGameDisplayName(), e.getMessage(), e);
      jobDescriptor.setError(ServerMessages.get("backup.error.create_failed", locale, game.getGameDisplayName(), e.getMessage()));
    }
    finally {
      if (temporaryTarget.exists() && !temporaryTarget.delete()) {
        LOG.error("Failed to delete temporary backup file {}", temporaryTarget.getAbsolutePath());
      }
      LOG.info("********************* /Table Backup: {} ***********************************", game.getGameDisplayName());
    }
  }

  private void writePackageInfo(BackupPackageInfo packageInfo, ZipFile zipOut) throws IOException {
    JsonMapper objectMapper = JsonMapper.builder()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
        .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
        .build();
    String packageInfoJson = objectMapper.writeValueAsString(packageInfo);

    File manifestFile = File.createTempFile("package-info", ".json");
    try {
      Files.write(manifestFile.toPath(), packageInfoJson.getBytes());
      ZipUtil.zipFileEncrypted(manifestFile, BackupPackageInfo.PACKAGE_INFO_JSON_FILENAME, zipOut);
    }
    finally {
      if (!manifestFile.delete()) {
        manifestFile.deleteOnExit();
      }
    }
  }

  private boolean isCancelled(JobDescriptor jobDescriptor) {
    return cancelled || jobDescriptor.isCancelled();
  }

  public void simulateBackup() throws IOException {
    BackupPackageInfo packageInfo = new BackupPackageInfo();
    vpaService.createBackup(packageInfo, new JobDescriptor(), (fileToZip, fileName) -> {
      LOG.info("Added to backup: \"{}\" [Source {}]", fileName, fileToZip.getAbsolutePath());
    }, game, tableDetails);
  }

  @Override
  public void cancel(JobDescriptor jobDescriptor) {
    this.cancelled = true;
  }

  @Override
  public boolean isCancelable() {
    return true;
  }
}
