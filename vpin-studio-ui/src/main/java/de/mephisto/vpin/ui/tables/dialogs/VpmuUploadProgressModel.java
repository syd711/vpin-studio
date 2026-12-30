package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.vpmu.VpmuUpload;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CancellationException;

/**
 * Uploads the software files of a machine. The progress is the one of all files, as their sizes can be very different.
 */
public class VpmuUploadProgressModel extends ProgressModel<File> {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuUploadProgressModel.class);

  private final List<File> files;
  private final Iterator<File> iterator;
  private final long totalSize;

  private final List<String> uploads = new ArrayList<>();
  private long uploadedSize = 0;
  private boolean cancelled = false;
  @Nullable
  private volatile String error;

  public VpmuUploadProgressModel(@NonNull List<File> files) {
    super(Messages.get("tables.vpmu.uploading"));
    this.files = files;
    this.iterator = files.iterator();
    this.totalSize = Math.max(1, files.stream().mapToLong(File::length).sum());
  }

  /**
   * @return the message of the error, null if all files have been uploaded or if the upload has been cancelled
   */
  @Nullable
  public String getError() {
    return error;
  }

  /**
   * @return the ids of the uploaded files
   */
  @NonNull
  public synchronized List<String> getUploads() {
    return List.copyOf(uploads);
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    return files.size();
  }

  @Override
  public boolean hasNext() {
    return error == null && !isCancelled() && iterator.hasNext();
  }

  @Override
  public File getNext() {
    return iterator.next();
  }

  @Override
  public String nextToString(File file) {
    return file.getName();
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, File file) {
    long size = file.length();
    long offset = uploadedSize;
    try {
      VpmuUpload upload = Studio.client.getVpmuService().upload(file, percent -> {
        if (isCancelled()) {
          // called while the file is read, ends the request
          throw new CancellationException("Upload cancelled");
        }
        long sent = offset + Math.round(percent * size);
        progressResultModel.setProgress((double) sent / totalSize);
        progressResultModel.setStatusMessage(Messages.get("tables.vpmu.upload_status", file.getName(),
            FileUtils.readableFileSize(sent), FileUtils.readableFileSize(totalSize)));
      });
      uploadedSize += size;
      add(upload.getId());
      progressResultModel.addProcessed();
    }
    catch (Exception e) {
      // the thread is interrupted before this model is notified about the cancellation
      if (isCancelled() || Thread.currentThread().isInterrupted()) {
        LOG.info("Upload of {} cancelled.", file.getName());
        return;
      }
      LOG.error("Upload of {} failed: {}", file.getAbsolutePath(), e.getMessage(), e);
      progressResultModel.addError();
      error = String.valueOf(e.getMessage());
      deleteUploads();
    }
  }

  private void add(@NonNull String id) {
    synchronized (this) {
      uploads.add(id);
    }
    // cancelled while the server was finishing the last file
    if (isCancelled()) {
      deleteUploads();
    }
  }

  @Override
  public void cancel() {
    synchronized (this) {
      cancelled = true;
    }
    // called on the FX thread
    Thread.ofVirtual().name("VPMU upload cleanup").start(this::deleteUploads);
  }

  private synchronized boolean isCancelled() {
    return cancelled;
  }

  private void deleteUploads() {
    // set by a cancellation, the requests would fail
    Thread.interrupted();
    List<String> ids;
    synchronized (this) {
      ids = List.copyOf(uploads);
      uploads.clear();
    }
    for (String id : ids) {
      try {
        Studio.client.getVpmuService().deleteUpload(id);
      }
      catch (Exception e) {
        // the server also deletes them with its next start
        LOG.warn("Failed to delete upload {}: {}", id, e.getMessage());
      }
    }
  }
}
