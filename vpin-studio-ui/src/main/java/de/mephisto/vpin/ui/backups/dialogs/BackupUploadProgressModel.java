package de.mephisto.vpin.ui.backups.dialogs;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.backups.BackupServiceClient;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.Future;

public class BackupUploadProgressModel extends ProgressModel<File> {
  private final static Logger LOG = LoggerFactory.getLogger(BackupUploadProgressModel.class);

  private final Iterator<File> iterator;
  private final long repositoryId;
  private final List<File> files;
  private double percentage = 0;

  private Future<JobDescriptor> currentUploadFuture;
  private final BackupServiceClient backupServiceClient;

  public BackupUploadProgressModel(String title, long repositoryId, List<File> files) {
    super(title);
    this.repositoryId = repositoryId;
    this.files = files;
    this.iterator = files.iterator();
    backupServiceClient = Studio.client.getBackupService();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public File getNext() {
    return iterator.next();
  }

  @Override
  public String nextToString(File file) {
    return Messages.get("dialog.uploading_named", file.getName());
  }

  @Override
  public int getMax() {
    return files.size();
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, File next) {
    try {
      currentUploadFuture = backupServiceClient.uploadBackupFuture(next, (int) repositoryId, percent -> {
        double total = percentage + percent;
        progressResultModel.setProgress(total / this.files.size());
      });
      JobDescriptor job = currentUploadFuture.get();
      if (job != null && !StringUtils.isEmpty(job.getError())) {
        throw new Exception(job.getError());
      }

      progressResultModel.addProcessed();
      percentage++;
    } catch (Exception e) {
      progressResultModel.addError();
      if (currentUploadFuture == null || !currentUploadFuture.isCancelled()) {
        LOG.error("Archive upload failed: " + e.getMessage(), e);
        Platform.runLater(() -> {
          WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.uploading_archive_failed"), Messages.get("dialog.please_check_the_log_file_for_details_2"), Messages.get("msg.error", e.getMessage()));
        });
      }
    }
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }

  @Override
  public void cancel() {
    if (currentUploadFuture != null && !currentUploadFuture.isDone()) {
      currentUploadFuture.cancel(true);

      LOG.warn("Upload cancelled");
    }
  }
}
