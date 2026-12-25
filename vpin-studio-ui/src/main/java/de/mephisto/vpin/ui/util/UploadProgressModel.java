package de.mephisto.vpin.ui.util;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.InstallProgressListener;
import de.mephisto.vpin.ui.Studio;
import javafx.application.Platform;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClientResponseException;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

abstract public class UploadProgressModel extends ProgressModel<File> {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private File file;
  private List<File> files;
  private Iterator<File> iterator;

  public UploadProgressModel(File file, String title) {
    super(title);
    this.file = file;
    this.iterator = Collections.singletonList(this.file).iterator();
  }

  public UploadProgressModel(List<File> files, String title) {
    super(title);
    this.files = files;
    this.iterator = files.iterator();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    return files != null ? files.size() : 1;
  }

  @Override
  public File getNext() {
    return iterator.next();
  }

  @Override
  public String nextToString(File file) {
    return files != null? file.getName() : Messages.get("dialog.uploading_named", file.getName());
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }

  /**
   * Shows the progress of the upload, followed by the progress of the server unpacking the file.
   */
  protected InstallProgressListener createInstallListener(ProgressResultModel progressResultModel, File file) {
    return new InstallProgressListener() {
      @Override
      public void process(double percent) {
        progressResultModel.setProgress(percent);
      }

      @Override
      public void installing(double percent) {
        progressResultModel.setStatusMessage(Messages.get("dialog.unpacking_please_wait", file.getName()));
        progressResultModel.setProgress(percent);
      }
    };
  }

  /**
   * Shows that the upload failed, with the message of the server if there is one.
   */
  protected static void showUploadError(@NonNull Exception e) {
    String message = getErrorMessage(e);
    Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.upload_failed", message)));
  }

  static String getErrorMessage(@NonNull Exception e) {
    if (e instanceof RestClientResponseException responseException) {
      try {
        Map<?, ?> body = responseException.getResponseBodyAs(Map.class);
        if (body != null && body.get("message") != null && !String.valueOf(body.get("message")).isBlank()) {
          return String.valueOf(body.get("message"));
        }
      }
      catch (Exception ex) {
        LOG.warn("Unreadable error response: {}", ex.getMessage());
      }
    }
    return String.valueOf(e.getMessage());
  }

  @Override
  public void finalizeModel(ProgressResultModel progressResultModel) {
    FileUtils.deleteIfTempFile(file);
    FileUtils.deleteIfTempFile(files);

    super.finalizeModel(progressResultModel);
  }
}
