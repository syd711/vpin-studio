package de.mephisto.vpin.ui.tables.vps;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vps.VpsDownloadProgress;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class VpsDBDownloadProgressModel extends ProgressModel<File> {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final long POLL_INTERVAL_MS = 200;

  private final Iterator<File> iterator;

  public VpsDBDownloadProgressModel(String title, List<File> files) {
    super(title);
    this.iterator = files.iterator();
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
    return Messages.get("dialog.download_vps_database");
  }

  @Override
  public int getMax() {
    return 1;
  }

  @Override
  public void finalizeModel(ProgressResultModel progressResultModel) {
    super.finalizeModel(progressResultModel);
    EventManager.getInstance().notifyTablesChanged();
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, File next) {
    progressResultModel.setProgress(0);
    ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor(r -> {
      Thread thread = new Thread(r, "VPS Download Progress Poller");
      thread.setDaemon(true);
      return thread;
    });
    poller.scheduleWithFixedDelay(() -> poll(progressResultModel), POLL_INTERVAL_MS, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS);
    try {
      Studio.client.getVpsService().update();
    }
    catch (Exception e) {
      LOG.error("VPS database download failed: " + e.getMessage(), e);
      Platform.runLater(() -> {
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.download_failed"), Messages.get("msg.vps_database_download_failed", e.getMessage()));
      });
    }
    finally {
      poller.shutdownNow();
    }
  }

  private void poll(ProgressResultModel progressResultModel) {
    try {
      VpsDownloadProgress progress = Studio.client.getVpsService().getDownloadProgress();
      if (progress == null || !progress.isActive()) {
        return;
      }

      String done = FileUtils.byteCountToDisplaySize(progress.getDone());
      if (progress.getTotal() > 0) {
        progressResultModel.setProgress(Math.min(1d, (double) progress.getDone() / progress.getTotal()));
        progressResultModel.setStatusMessage(Messages.get("component.progress.download", done, FileUtils.byteCountToDisplaySize(progress.getTotal())));
      }
      else {
        progressResultModel.setIndeterminate();
        progressResultModel.setStatusMessage(Messages.get("component.progress.download_unknown", done));
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to read VPS download progress: {}", e.getMessage());
    }
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }
}
