package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.Updater;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.utils.runtime.RuntimeUpdater;
import de.mephisto.vpin.restclient.system.RuntimeUpdateStatus;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Iterator;

/**
 * Downloads and stages the Java runtime of the server (via REST) or of this client, then restarts it through the
 * update script that swaps the runtime. The result is the error message if it failed.
 */
public class RuntimeUpdateProgressModel extends ProgressModel<String> {
  private final static Logger LOG = LoggerFactory.getLogger(RuntimeUpdateProgressModel.class);

  private final boolean server;
  private final Iterator<String> iterator;

  public RuntimeUpdateProgressModel(boolean server, String targetVersion) {
    super(Messages.get(server ? "updater.runtime_server_title" : "updater.runtime_client_title", targetVersion));
    this.server = server;
    this.iterator = List.of(targetVersion).iterator();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public boolean isIndeterminate() {
    return false;
  }

  @Override
  public int getMax() {
    return 1;
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }

  @Override
  public String getNext() {
    return iterator.next();
  }

  @Override
  public String nextToString(String version) {
    return Messages.get("updater.runtime_downloading", version);
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, String version) throws Exception {
    boolean started = server ? Studio.client.getSystemService().startRuntimeUpdate()
        : RuntimeUpdater.stageAsync(RuntimeUpdater.loadLatestManifest(false));
    if (!started) {
      progressResultModel.addProcessed(Messages.get("updater.runtime_not_started"));
      return;
    }

    RuntimeUpdateStatus status;
    do {
      Thread.sleep(1000);
      status = server ? Studio.client.getSystemService().getRuntimeUpdateStatus() : RuntimeUpdater.getStatus();
      progressResultModel.setProgress(status.getProgress() / 100d);
      progressResultModel.setStatusMessage(Messages.get("updater.runtime_state_" + status.getState().name().toLowerCase(), version));
    }
    while (!status.isFinished() && !progressResultModel.isCancelled());

    if (status.getState() != RuntimeUpdateStatus.State.STAGED) {
      progressResultModel.addProcessed(status.getError() != null ? status.getError() : Messages.get("updater.runtime_not_started"));
      return;
    }

    progressResultModel.setIndeterminate();
    progressResultModel.setStatusMessage(Messages.get("updater.runtime_installing"));
    if (server) {
      if (!Studio.client.getSystemService().installRuntimeUpdate()) {
        progressResultModel.addProcessed(Messages.get("updater.runtime_not_started"));
        return;
      }
      // the update script swaps the runtime and restarts the server
      Thread.sleep(10000);
      while (!progressResultModel.isCancelled()) {
        Thread.sleep(2000);
        if (Studio.client.getSystemService().getVersion() != null) {
          break;
        }
      }
    }
    else {
      LOG.info("Restarting the client to install runtime {}", version);
      Studio.releaseInstanceLock();
      Updater.installClientUpdate(null, null);
    }
  }
}
