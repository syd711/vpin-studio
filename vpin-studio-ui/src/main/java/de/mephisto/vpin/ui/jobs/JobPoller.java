package de.mephisto.vpin.ui.jobs;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.JobFinishedEvent;
import de.mephisto.vpin.ui.events.StudioEventListener;
import javafx.application.Platform;
import javafx.concurrent.Service;
import javafx.concurrent.Task;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.CustomMenuItem;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class JobPoller implements StudioEventListener {
  private final static Logger LOG = LoggerFactory.getLogger(JobPoller.class);
  private final static String ACTIVE_STYLE_CLASS = "sm-job-active";
  private final static int MAX_TITLE_LENGTH = 36;
  private final static int MIN_WIDTH_EM = 11;
  public static final int JOB_DELAY = 800;

  private static JobPoller instance;

  private final MenuButton jobMenu;
  private final ProgressIndicator jobProgress;

  private final List<JobDescriptor> clientJobs = Collections.synchronizedList(new ArrayList<>());
  private final Service service;

  private final AtomicBoolean polling = new AtomicBoolean(false);
  private JobsMenuHeaderController headerController;

  private final List<JobUpdatesListener> listeners = new ArrayList<>();

  public void addListener(JobUpdatesListener listener) {
    this.listeners.add(listener);
  }

  public void removeListener(JobUpdatesListener listener) {
    this.listeners.remove(listener);
  }

  private final Queue<JobDescriptor> finishedJobs = new ConcurrentLinkedQueue<>();

  /**
   * The server jobs that were still running at the last poll, set before the finished jobs are announced.
   */
  private volatile List<JobDescriptor> activeJobs = Collections.emptyList();

  public static void destroy() {
    if (instance != null) {
      instance.service.cancel();
      instance = null;
    }
  }

  public static void create(MenuButton jobMenu, ProgressIndicator jobProgress) {
    if (instance == null) {
      instance = new JobPoller(jobMenu, jobProgress);
      EventManager.getInstance().addListener(instance);
    }
  }

  private JobPoller(MenuButton jobMenu, ProgressIndicator jobProgress) {
    this.jobMenu = jobMenu;
    this.jobProgress = jobProgress;

    try {
      FXMLLoader loader = new FXMLLoader(JobsMenuHeaderController.class.getResource("jobs-header.fxml"));
      loader.setResources(Messages.getBundle());
      BorderPane root = loader.load();
      root.getStyleClass().add("dropin-menu-item");
      headerController = loader.getController();
      headerController.setData(this);

      CustomMenuItem item = new CustomMenuItem();
      item.setContent(root);
      jobMenu.getItems().add(item);
    }
    catch (IOException e) {
      LOG.error("Failed to load job container: " + e.getMessage(), e);
    }

    List<JobDescriptor> preload = getAllJobs();
    List<JobDescriptor> existingFinished = preload.stream().filter(j -> j.isFinished() || j.isCancelled()).collect(Collectors.toList());
    finishedJobs.addAll(existingFinished);

    service = new Service() {
      @Override
      protected Task createTask() {
        return new Task() {
          @Override
          protected Object call() throws Exception {
            Thread.currentThread().setName("Job Polling Thread");
            LOG.info("Started JobPoller service.");
            boolean poll = true;

            while (poll) {
              Thread.sleep(JOB_DELAY);
              List<JobDescriptor> allJobs = getAllJobs();
              List<JobDescriptor> activeJobs = allJobs.stream().filter(j -> (!j.isFinished() && !j.isCancelled())).collect(Collectors.toList());
              LOG.info("JobPoller is waiting for " + activeJobs.size() + " running jobs.");
              // reuse the jobs fetched above instead of requesting them a second time
              Platform.runLater(() -> applyJobsUI(allJobs));
              poll = !activeJobs.isEmpty();
              notifyListeners(activeJobs, allJobs);
            }
            LOG.info("JobPoller finished all jobs");
            refreshJobsUI();
            return true;
          }
        };
      }
    };

    service.onSucceededProperty().addListener((observable, oldValue, newValue) -> {
      service.reset();
      LOG.info("JobPoller has been resetted after success.");
    });

    setPolling();
  }

  private void notifyListeners(List<JobDescriptor> activeJobs, List<JobDescriptor> allJobs) {
    this.activeJobs = activeJobs;
    for (JobUpdatesListener listener : listeners) {
      listener.jobsRefreshed(activeJobs);
    }

    for (JobDescriptor job : allJobs) {
      if ((job.isCancelled() || job.isFinished()) && !finishedJobs.contains(job)) {
        finishedJobs.add(job);
        EventManager.getInstance().notifyJobFinished(job);

        if (job.getJobType() == JobType.TABLE_BACKUP && job.isFinished() && !job.isCancelled() && job.getGameId() > 0) {
          client.getBackupService().invalidateBackupCache();
          EventManager.getInstance().notifyTableChange(job.getGameId(), null);
        }
      }
    }
  }

  public void notifyJobFinished(JobDescriptor jobDescriptor) {
    if (!finishedJobs.contains(jobDescriptor)) {
      finishedJobs.add(jobDescriptor);
      EventManager.getInstance().notifyJobFinished(jobDescriptor.getJobType(), jobDescriptor.getGameId(), jobDescriptor.isCancelled(), jobDescriptor.isFinished());
    }
  }

  /**
   * True if a server job of this type was still running at the last poll, e.g. to react only once to a batch of jobs.
   */
  public boolean hasActiveJobs(@NonNull JobType jobType) {
    return activeJobs.stream().anyMatch(j -> j.getJobType() == jobType);
  }

  public static JobPoller getInstance() {
    return instance;
  }

  public boolean isPolling() {
    return polling.get();
  }

  public void setPolling() {
    if (!polling.get()) {
      jobProgress.setProgress(-1);
      jobProgress.setVisible(true);
      jobProgress.setDisable(false);

      if (!service.isRunning()) {
        service.restart();
      }
      polling.set(true);
    }
  }

  public void refreshJobsUI() {
    JFXFuture.supplyAsync(this::getAllJobs).thenAcceptLater(this::applyJobsUI);
  }

  private void applyJobsUI(List<JobDescriptor> allJobs) {
    List<JobDescriptor> activeJobList = allJobs.stream().filter(j -> (!j.isFinished() && !j.isCancelled())).collect(Collectors.toList());
    polling.set(!activeJobList.isEmpty());
    jobMenu.setDisable(allJobs.isEmpty());
    headerController.setVisible(!allJobs.isEmpty());

    jobProgress.setProgress(activeJobList.isEmpty() ? 0 : -1);
    jobProgress.setVisible(!activeJobList.isEmpty());
    jobProgress.setDisable(activeJobList.isEmpty());
    refreshJobButton(activeJobList);

    //remove dismissed jobs
    List<MenuItem> items = new ArrayList<>(jobMenu.getItems());
    List<MenuItem> toRemove = new ArrayList<>();
    for (MenuItem item : items) {
      if (item.getUserData() == null) {
        continue;
      }

      JobDescriptor descriptor = ((JobsContainerController) item.getUserData()).getDescriptor();
      if (!allJobs.contains(descriptor)) {
        toRemove.add(item);
      }
    }

    jobMenu.getItems().removeAll(toRemove);
    if (jobMenu.isShowing() && !toRemove.isEmpty()) {
      jobMenu.requestLayout();
    }

    //update or add jobs
    List<CustomMenuItem> itemsToAdd = new ArrayList<>();
    for (JobDescriptor descriptor : allJobs) {
      Optional<MenuItem> menuItem = items.stream().filter(c -> c.getUserData() != null && ((JobsContainerController) c.getUserData()).getDescriptor().equals(descriptor)).findFirst();
      if (menuItem.isPresent()) {
        JobsContainerController controller = (JobsContainerController) menuItem.get().getUserData();
        controller.setData(this, descriptor);
        continue;
      }

      try {
        FXMLLoader loader = new FXMLLoader(JobsContainerController.class.getResource("jobs-container.fxml"));
        loader.setResources(Messages.getBundle());
        VBox root = loader.load();
        JobsContainerController containerController = loader.getController();
        containerController.setData(this, descriptor);
        CustomMenuItem item = new CustomMenuItem();
        item.setUserData(containerController);
        item.setContent(root);
        itemsToAdd.add(item);
      }
      catch (IOException e) {
        LOG.error("Failed to load job container: " + e.getMessage(), e);
      }
    }

    jobMenu.getItems().addAll(itemsToAdd);
  }

  /**
   * Highlights the toolbar button while jobs are running: name of a single job (otherwise the number of jobs),
   * percentage and a progress line at the bottom of the button.
   */
  private void refreshJobButton(List<JobDescriptor> activeJobs) {
    jobMenu.getStyleClass().remove(ACTIVE_STYLE_CLASS);
    if (activeJobs.isEmpty()) {
      jobMenu.setStyle(null);
      jobMenu.setText(Messages.get("toolbar.no_active_jobs"));
      jobMenu.setMinWidth(Region.USE_PREF_SIZE);
      jobMenu.getTooltip().setText(Messages.get("toolbar.job_overview"));
      return;
    }

    jobMenu.getStyleClass().add(ACTIVE_STYLE_CLASS);
    // the name of the job is cut off if the toolbar is too small, the percentage in front of it stays visible
    jobMenu.setMinWidth(MIN_WIDTH_EM * jobMenu.getFont().getSize());
    jobMenu.getTooltip().setText(activeJobs.stream().map(JobDescriptor::getTitle).filter(StringUtils::isNotBlank).limit(10).collect(Collectors.joining("\n")));

    String text;
    if (activeJobs.size() > 1) {
      text = Messages.get("toolbar.active_jobs", activeJobs.size());
    }
    else if (StringUtils.isBlank(activeJobs.get(0).getTitle())) {
      text = Messages.get("toolbar.active_job", 1);
    }
    else {
      text = StringUtils.abbreviate(activeJobs.get(0).getTitle(), "…", MAX_TITLE_LENGTH);
    }

    // the other jobs are usually still queued, so the first one with a progress is the running one
    int percent = activeJobs.stream().mapToInt(j -> (int) (j.getProgress() * 100)).filter(p -> p > 0).findFirst().orElse(0);
    if (percent > 0) {
      jobMenu.setText(percent + "% · " + text);
      jobMenu.setStyle("-fx-background-color: linear-gradient(to right, -c-warn " + percent + "%, -c-warn-bg " + percent + "%), -c-warn-bg;");
    }
    else {
      jobMenu.setText(text);
      jobMenu.setStyle(null);
    }
  }

  private List<JobDescriptor> getAllJobs() {
    List<JobDescriptor> jobs = new ArrayList<>();
    jobs.addAll(client.getJobsService().getJobs());
    jobs.addAll(clientJobs);
    return jobs;
  }

  public void dismissAll() {
    client.getJobsService().dismissAll();
    for (JobDescriptor clientJob : new ArrayList<>(clientJobs)) {
      if (clientJob.isFinished() || clientJob.isCancelled()) {
        clientJobs.remove(clientJob);
        finishedJobs.remove(clientJob);
      }
    }
  }

  public void cancelAll() {
    client.getJobsService().cancelAll();
    for (JobDescriptor jobDescriptor : new ArrayList<>(clientJobs)) {
      if (!jobDescriptor.isFinished() && !jobDescriptor.isCancelled()) {
        client.getJobsService().cancel(jobDescriptor.getUuid());
      }
    }
  }

  public void dismiss(JobDescriptor job) {
    clientJobs.remove(job);
  }

  public void queueJob(JobDescriptor jobDescriptor) {
    clientJobs.add(jobDescriptor);

    new Thread(() -> {
      jobDescriptor.execute(client);
    }).start();

    JobPoller.getInstance().setPolling();
  }

  @Override
  public void jobFinished(@NonNull JobFinishedEvent event) {
    refreshJobsUI();
  }
}
