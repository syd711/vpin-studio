package de.mephisto.vpin.ui.support;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.connectors.mania.BugReportClient;
import de.mephisto.vpin.connectors.mania.VPinManiaClient;
import de.mephisto.vpin.connectors.mania.model.BugReport;
import de.mephisto.vpin.connectors.mania.model.BugReportStatus;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpStatusCodeException;

import java.io.File;
import java.nio.file.Files;
import java.util.Iterator;
import java.util.List;

/**
 * Creates the zip file of a bug report and either saves or sends it.
 */
class BugReportProgressModel extends ProgressModel<BugReport> {
  private final static Logger LOG = LoggerFactory.getLogger(BugReportProgressModel.class);
  private static final String DEFAULT_HOST = "https://www.vpin-mania.net/";
  /**
   * Development switch (-Dstudio.bugReportHost=<url>): sends the bug reports to this VPin Mania server instead of the one
   * of the connected Studio server, see the run configuration "Studio".
   */
  private static final String HOST_PROPERTY = "studio.bugReportHost";

  private final Iterator<BugReport> iterator;
  private final int gameId;
  @Nullable
  private final File target;

  @Nullable
  private String reportNumber;
  @Nullable
  private String error;

  /**
   * @param target the file to save the report to, null to send it
   */
  BugReportProgressModel(@NonNull BugReport report, int gameId, @Nullable File target) {
    super(Messages.get(target != null ? "dialog.bug_report.saving" : "dialog.bug_report.sending"));
    this.iterator = List.of(report).iterator();
    this.gameId = gameId;
    this.target = target;
  }

  @Override
  public int getMax() {
    return 1;
  }

  @Override
  public BugReport getNext() {
    return iterator.next();
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }

  @Override
  public String nextToString(BugReport report) {
    return Messages.get("dialog.bug_report.collecting");
  }

  @Override
  public boolean isIndeterminate() {
    return true;
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public boolean isCancelable() {
    return false;
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, BugReport report) {
    try {
      // null if the server can not be reached
      report.setServerVersion(Studio.client.getSystemService().getVersion());
      if (target != null) {
        BugReportArchiver.create(target, report, gameId, Long.MAX_VALUE);
      }
      else {
        send(report);
      }
    }
    catch (HttpStatusCodeException e) {
      LOG.error("The bug report was not accepted: {}", e.getMessage());
      error = Messages.get(e.getStatusCode().value() == 429 ? "dialog.bug_report.error_limit" : "dialog.bug_report.error_send");
    }
    catch (Exception e) {
      LOG.error("Failed to create or send the bug report: {}", e.getMessage(), e);
      error = Messages.get(target != null ? "dialog.bug_report.error_save" : "dialog.bug_report.error_send");
    }
  }

  private void send(BugReport report) throws Exception {
    BugReportClient reportClient = getManiaClient().getBugReportClient();
    BugReportStatus status = reportClient.getStatus();
    if (status == null || !status.isEnabled()) {
      error = Messages.get("dialog.bug_report.error_disabled");
      return;
    }

    File file = File.createTempFile("vpin-studio-bug-report", ".zip");
    try {
      BugReportArchiver.create(file, report, gameId, status.getMaxFileSize());
      reportNumber = reportClient.submit(report, file);
    }
    finally {
      Files.deleteIfExists(file.toPath());
    }
  }

  @NonNull
  private static VPinManiaClient getManiaClient() {
    String host = System.getProperty(HOST_PROPERTY);
    if (StringUtils.isNotBlank(host)) {
      return new VPinManiaClient(host, null);
    }
    // the client is missing if there is no connection to the server or if VPin Mania is disabled
    return Studio.maniaClient != null ? Studio.maniaClient : new VPinManiaClient(DEFAULT_HOST, null);
  }

  @Nullable
  String getReportNumber() {
    return reportNumber;
  }

  /**
   * @return the message for the user, null if the report was saved or sent
   */
  @Nullable
  String getError() {
    return error;
  }
}
