package de.mephisto.vpin.ui.jobs;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

public class JobsContainerController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(JobsContainerController.class);

  @FXML
  private Label nameLabel;

  @FXML
  private Label infoLabel;

  @FXML
  private Button stopBtn;

  @FXML
  private Button removeBtn;

  @FXML
  private Button openBtn;

  @FXML
  private ProgressBar progressBar;

  @FXML
  private HBox progressBox;

  @FXML
  private Label progressLabel;

  @FXML
  private Label statusLabel;

  private JobDescriptor jobDescriptor;

  private boolean finalizedJob = false;
  private boolean cancelled = false;
  private JobPoller poller;

  @FXML
  private void onOpen() {
    if (jobDescriptor.getGameId() > 0) {
      NavigationOptions options = new NavigationOptions(jobDescriptor.getGameId());
      NavigationController.navigateTo(NavigationItem.Tables, options);
    }
  }

  @FXML
  private void onRemove() {
    if (jobDescriptor.isFinished()) {
      client.getJobsService().dismiss(jobDescriptor.getUuid());
      poller.dismiss(jobDescriptor);
      removeBtn.setDisable(true);
      poller.refreshJobsUI();
    }
  }

  @FXML
  private void onStop() {
    cancelled = true;
    client.getJobsService().cancel(jobDescriptor.getUuid());
    stopBtn.setDisable(true);
    setCancelled();

    poller.notifyJobFinished(jobDescriptor);
  }

  public void setCancelled() {
    stopBtn.setDisable(true);
    showResult(WidgetFactory.createExclamationIcon(), Messages.get("jobs.jobs_container.job_cancelled"));
  }

  /**
   * Replaces the status text and the progress bar with the result of the job.
   */
  private void showResult(FontIcon icon, String text) {
    infoLabel.setVisible(false);
    progressBox.setVisible(false);
    statusLabel.setVisible(true);
    statusLabel.setGraphic(icon);
    statusLabel.setText(text);
    statusLabel.setTooltip(new Tooltip(text));
  }

  /**
   * Shows the status text and the progress of a running job, a job without both is still queued.
   */
  private void showProgress() {
    String status = jobDescriptor.getStatus();
    double progress = jobDescriptor.getProgress();
    boolean hasStatus = !StringUtils.isEmpty(status);
    boolean hasProgress = progress > 0;

    infoLabel.setVisible(hasStatus);
    infoLabel.setText(status);
    infoLabel.setTooltip(hasStatus ? new Tooltip(status) : null);

    progressBox.setVisible(hasStatus || hasProgress);
    progressBar.setProgress(hasProgress ? progress : ProgressBar.INDETERMINATE_PROGRESS);
    progressLabel.setVisible(hasProgress);
    progressLabel.setText((int) (progress * 100) + "%");

    statusLabel.setVisible(!hasStatus && !hasProgress);
  }

  public void setData(JobPoller poller, JobDescriptor jobDescriptor) {
    this.poller = poller;
    if (finalizedJob) {
      return;
    }

    this.jobDescriptor = jobDescriptor;
    Platform.runLater(() -> {
      nameLabel.setText(this.jobDescriptor.getTitle());
      nameLabel.setTooltip(new Tooltip(jobDescriptor.getTitle()));
      openBtn.setVisible(jobDescriptor.getGameId() > 0);

      if (!jobDescriptor.isCancelable()) {
        stopBtn.setDisable(true);
        stopBtn.setTooltip(new Tooltip(Messages.get("dialog.job_cannot_be_canceled")));
      }

      if (jobDescriptor.getProgress() == 1 || jobDescriptor.getError() != null) {
        finalizedJob = true;

        if (jobDescriptor.getError() != null) {
          showResult(WidgetFactory.createExclamationIcon(), jobDescriptor.getError());
        }
        else if (jobDescriptor.isCancelled() || cancelled) {
          setCancelled();
        }
        else {
          showResult(WidgetFactory.createCheckboxIcon(ThemeColors.SUCCESS_LIGHT), Messages.get("jobs.jobs_container.job_successful"));
        }

        openBtn.setDisable(jobDescriptor.getGameId() <= 0);
        stopBtn.setDisable(true);
        removeBtn.setDisable(false);

        poller.notifyJobFinished(jobDescriptor);
      }
      else if (!jobDescriptor.isCancelled() && !cancelled) {
        showProgress();
      }

      if (jobDescriptor.isCancelled()) {
        setCancelled();
      }
    });
  }

  public JobDescriptor getDescriptor() {
    return jobDescriptor;
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    openBtn.managedProperty().bindBidirectional(openBtn.visibleProperty());
    statusLabel.managedProperty().bindBidirectional(statusLabel.visibleProperty());
    infoLabel.managedProperty().bindBidirectional(infoLabel.visibleProperty());
    progressBox.managedProperty().bindBidirectional(progressBox.visibleProperty());
    progressLabel.managedProperty().bindBidirectional(progressLabel.visibleProperty());
    infoLabel.setVisible(false);
    progressBox.setVisible(false);
    statusLabel.setText(Messages.get("jobs.jobs_container.queued"));
    openBtn.setDisable(true);
    removeBtn.setDisable(true);
  }
}
