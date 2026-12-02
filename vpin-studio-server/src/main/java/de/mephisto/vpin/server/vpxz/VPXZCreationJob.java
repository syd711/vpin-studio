package de.mephisto.vpin.server.vpxz;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.Job;
import de.mephisto.vpin.restclient.preferences.VPXZSettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.ZipUtil;
import de.mephisto.vpin.restclient.vpxz.VPXZPackageInfo;
import de.mephisto.vpin.restclient.vpxz.VpxzArchiveUtil;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.util.ServerMessages;
import net.lingala.zip4j.ZipFile;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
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

/**
 * Creates the .vpxz file of a table.
 * <p>
 * The file is packed into a temporary file next to the target and only moved over the target when it is complete:
 * a cancelled or failed export never touches an existing .vpxz file.
 */
public class VPXZCreationJob implements Job {
  private final static Logger LOG = LoggerFactory.getLogger(VPXZCreationJob.class);

  /**
   * Leaves room for the metadata entries and the final move.
   */
  private static final double MAX_PACKING_PROGRESS = 0.95;

  @NonNull
  private final VPXZSourceAdapter sourceAdapter;
  private final Game game;
  private final TableDetails tableDetails;
  private final VPXZSettings vpxzSettings;
  private final String vpxStandaloneFile;
  private final VPXZFileService vpxzFileService;
  /**
   * Resolved by the caller on the HTTP request thread, the job runs on a job worker thread without request context.
   */
  private final Locale locale;
  private volatile boolean cancelled = false;

  public VPXZCreationJob(@NonNull VPXZFileService vpxzFileService,
                         @NonNull VPXZSourceAdapter sourceAdapter,
                         @NonNull Game game,
                         @NonNull TableDetails tableDetails,
                         @NonNull VPXZSettings vpxzSettings,
                         @Nullable String vpxStandaloneFile,
                         @NonNull Locale locale) {
    this.vpxzFileService = vpxzFileService;
    this.sourceAdapter = sourceAdapter;
    this.game = game;
    this.tableDetails = tableDetails;
    this.vpxzSettings = vpxzSettings;
    this.vpxStandaloneFile = vpxStandaloneFile;
    this.locale = locale;
  }

  @Override
  public void execute(@NonNull JobDescriptor jobDescriptor) {
    create(jobDescriptor);
  }

  public void create(JobDescriptor jobDescriptor) {
    LOG.info("********************* VPXZ: {} ***********************************", game.getGameDisplayName());
    File targetFolder = new File(sourceAdapter.getVPXZSource().getLocation());
    if (!targetFolder.isDirectory()) {
      LOG.error("VPXZ folder \"{}\" not found, cancelled export of {}", targetFolder.getAbsolutePath(), game.getGameDisplayName());
      jobDescriptor.setError(ServerMessages.get("vpxz.error.folder_missing", locale, targetFolder.getAbsolutePath()));
      return;
    }

    String baseName = FilenameUtils.getBaseName(game.getGameFileName());
    File target = new File(targetFolder, baseName + VPXZSourceAdapterFolder.VPXZ_SUFFIX);
    if (target.exists() && !vpxzSettings.isOverwriteFile()) {
      target = FileUtils.uniqueFile(target);
    }

    // packed next to the target, so that the final step is a rename on the same volume
    File temporaryTarget = new File(targetFolder, target.getName() + ".tmp");
    List<String> failedFiles = new ArrayList<>();
    long start = System.currentTimeMillis();
    try {
      if (temporaryTarget.exists() && !temporaryTarget.delete()) {
        throw new IOException("Failed to delete existing temporary file " + temporaryTarget.getAbsolutePath());
      }

      jobDescriptor.setStatus(ServerMessages.get("vpxz.create.calculating", locale, game.getGameDisplayName()));
      VPXZPackageInfo packageInfo = new VPXZPackageInfo();
      List<VPXZFileService.VpxzEntry> entries = vpxzFileService.collectEntries(packageInfo, vpxzSettings, vpxStandaloneFile, game);
      long totalSize = VPXZFileService.getTotalSize(entries);
      LOG.info("Packaging {} files ({}) of {} into {}", entries.size(), FileUtils.readableFileSize(totalSize), game.getGameDisplayName(), temporaryTarget.getAbsolutePath());

      try (ZipFile zipOut = VpxzArchiveUtil.createZipFile(temporaryTarget)) {
        long packedSize = 0;
        for (VPXZFileService.VpxzEntry entry : entries) {
          if (isCancelled(jobDescriptor)) {
            LOG.info("Export of {} was cancelled, existing .vpxz files are kept.", game.getGameDisplayName());
            return;
          }

          jobDescriptor.setStatus(ServerMessages.get("vpxz.create.packing", locale, entry.file().getAbsolutePath()));
          try {
            ZipUtil.zipFileUnencrypted(entry.file(), entry.archiveName(), zipOut);
            LOG.info("Zipped {} as {}", entry.file().getAbsolutePath(), entry.archiveName());
          }
          catch (IOException ioe) {
            LOG.error("Cannot add {} to the .vpxz file of {}: {}", entry.file().getAbsolutePath(), game.getGameDisplayName(), ioe.getMessage(), ioe);
            failedFiles.add(entry.file().getName());
          }

          packedSize += entry.file().length();
          if (totalSize > 0) {
            jobDescriptor.setProgress(Math.min((double) packedSize / totalSize, 1) * MAX_PACKING_PROGRESS);
          }
        }

        if (isCancelled(jobDescriptor)) {
          LOG.info("Export of {} was cancelled, existing .vpxz files are kept.", game.getGameDisplayName());
          return;
        }

        if (!failedFiles.isEmpty()) {
          jobDescriptor.setError(ServerMessages.get("vpxz.error.files_failed", locale, game.getGameDisplayName(), String.join(", ", failedFiles)));
          return;
        }

        vpxzFileService.writeMetadata(zipOut, game, tableDetails, packageInfo);
      }

      // the new file is complete: replace the previous one in a single step
      try {
        Files.move(temporaryTarget.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      }
      catch (AtomicMoveNotSupportedException e) {
        // e.g. some network shares
        Files.move(temporaryTarget.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      LOG.info("Finished packing of {}, took {} seconds, {}", target.getAbsolutePath(), ((System.currentTimeMillis() - start) / 1000), FileUtils.readableFileSize(target.length()));

      // only this file changed, the folder is not rescanned
      sourceAdapter.refresh(target.getName());
      // capped below 1: the job queue marks the job as finished
      jobDescriptor.setProgress(0.99);
    }
    catch (Exception e) {
      LOG.error("Create .vpxz for {} failed: {}", game.getGameDisplayName(), e.getMessage(), e);
      jobDescriptor.setError(ServerMessages.get("vpxz.error.create_failed", locale, game.getGameDisplayName(), e.getMessage()));
    }
    finally {
      if (temporaryTarget.exists() && !temporaryTarget.delete()) {
        LOG.error("Failed to delete temporary .vpxz file {}", temporaryTarget.getAbsolutePath());
      }
      LOG.info("********************* /VPXZ: {} ***********************************", game.getGameDisplayName());
    }
  }

  private boolean isCancelled(JobDescriptor jobDescriptor) {
    return cancelled || jobDescriptor.isCancelled();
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
