package de.mephisto.vpin.ui.vpxz.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpxz.VPXZServiceClient;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.Future;

public class VPXZUploadProgressModel extends ProgressModel<File> {
  private final static Logger LOG = LoggerFactory.getLogger(VPXZUploadProgressModel.class);

  private final Iterator<File> iterator;
  private final long repositoryId;
  private final List<File> files;
  private double percentage = 0;
  private final List<String> errors = new java.util.ArrayList<>();

  private Future<JobDescriptor> currentUploadFuture;
  private final VPXZServiceClient VPXZServiceClient;

  public VPXZUploadProgressModel(String title, long repositoryId, List<File> files) {
    super(title);
    this.repositoryId = repositoryId;
    this.files = files;
    this.iterator = files.iterator();
    VPXZServiceClient = Studio.client.getVpxzService();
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
      currentUploadFuture = VPXZServiceClient.uploadVPXZFuture(next, (int) repositoryId, percent -> {
        double total = percentage + percent;
        progressResultModel.setProgress(total / this.files.size());
      });
      JobDescriptor result = currentUploadFuture.get();
      if (result != null && result.getError() != null) {
        errors.add(next.getName() + ": " + result.getError());
        progressResultModel.addError();
      }
      else {
        progressResultModel.addProcessed();
      }
      percentage++;
    } catch (Exception e) {
      if (currentUploadFuture == null || !currentUploadFuture.isCancelled()) {
        LOG.error(".vpxz upload failed: " + e.getMessage(), e);
        errors.add(next.getName() + ": " + e.getMessage());
      }
    }
  }

  /**
   * @return the upload errors reported by the server, one per file
   */
  public List<String> getErrors() {
    return errors;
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
