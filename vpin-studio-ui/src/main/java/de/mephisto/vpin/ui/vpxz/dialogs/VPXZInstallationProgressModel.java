package de.mephisto.vpin.ui.vpxz.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpxz.VPXZDescriptorRepresentation;
import de.mephisto.vpin.restclient.vpxz.VPXZInstallStatus;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Starts the installation of a .vpxz file on the mobile device and follows the server status until it is finished,
 * failed or cancelled. The final status is available via {@link #getFinalStatus()}.
 */
public class VPXZInstallationProgressModel extends ProgressModel<VPXZDescriptorRepresentation> {
  private final static Logger LOG = LoggerFactory.getLogger(VPXZInstallationProgressModel.class);

  private static final long POLL_INTERVAL_MS = 600;
  /**
   * The server answers with a running status right away, this only guards against a server that lost the installation.
   */
  private static final long MAX_IDLE_MS = 10_000;

  private final Iterator<VPXZDescriptorRepresentation> iterator;
  private final List<VPXZDescriptorRepresentation> descriptors;
  private final AtomicBoolean cancelled = new AtomicBoolean(false);
  private volatile VPXZInstallStatus finalStatus;

  public VPXZInstallationProgressModel(String title, VPXZDescriptorRepresentation model) {
    super(title);
    this.descriptors = List.of(model);
    this.iterator = descriptors.iterator();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public VPXZDescriptorRepresentation getNext() {
    return iterator.next();
  }

  @Override
  public String nextToString(VPXZDescriptorRepresentation model) {
    return Messages.get("dialog.uploading_named", model.getFilename());
  }

  @Override
  public int getMax() {
    return descriptors.size();
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, VPXZDescriptorRepresentation next) {
    try {
      VPXZInstallStatus status = client.getVpxzService().install(next);
      long idleSince = System.currentTimeMillis();
      while (status != null && !cancelled.get() && (status.isRunning() || status.getState() == VPXZInstallStatus.State.IDLE)) {
        double progress = status.getProgress();
        boolean extracting = status.getState() == VPXZInstallStatus.State.EXTRACTING;
        Platform.runLater(() -> {
          if (extracting) {
            progressResultModel.setIndeterminate();
            progressResultModel.setStatusMessage(Messages.get("vpxz.vpxz.extracting_on_device", next.getFilename()));
          }
          else {
            progressResultModel.setProgress(progress);
          }
        });

        if (status.getState() != VPXZInstallStatus.State.IDLE) {
          idleSince = System.currentTimeMillis();
        }
        else if (System.currentTimeMillis() - idleSince > MAX_IDLE_MS) {
          break;
        }

        Thread.sleep(POLL_INTERVAL_MS);
        status = client.getVpxzService().getInstallStatus();
      }
      finalStatus = status;
      LOG.info("VPXZ installation finished: {}", status);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (Exception e) {
      LOG.error("VPXZ installation failed: {}", e.getMessage(), e);
      finalStatus = new VPXZInstallStatus(VPXZInstallStatus.State.FAILED, next.getFilename(), 0, e.getMessage());
    }
  }

  /**
   * @return the last status of the installation, null if the server could not be reached
   */
  public VPXZInstallStatus getFinalStatus() {
    if (cancelled.get() && (finalStatus == null || finalStatus.isRunning())) {
      return new VPXZInstallStatus(VPXZInstallStatus.State.CANCELLED, null, 0, null);
    }
    return finalStatus;
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }

  @Override
  public void cancel() {
    cancelled.set(true);
    client.getVpxzService().cancelInstall();
  }
}
