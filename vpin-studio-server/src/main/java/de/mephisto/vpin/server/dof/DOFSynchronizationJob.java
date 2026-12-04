package de.mephisto.vpin.server.dof;

import de.mephisto.vpin.restclient.dof.DOFSettings;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.Job;
import de.mephisto.vpin.restclient.util.RarUtil;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.htmlunit.BrowserVersion;
import org.htmlunit.Page;
import org.htmlunit.UnexpectedPage;
import org.htmlunit.WebClient;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import de.mephisto.vpin.server.util.ServerMessages;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.util.Locale;

public class DOFSynchronizationJob implements Job {
  private final static Logger LOG = LoggerFactory.getLogger(DOFSynchronizationJob.class);

  private final static String DOWNLOAD_URL = "https://configtool.vpuniverse.com/api.php?query=getconfig&apikey=";
  private final static String MASKED_KEY = "XXXXXXXXXXX";

  /** manual and queued synchronizations must not write the config at the same time */
  private final static Object LOCK = new Object();

  @NonNull
  private final DOFSettings settings;

  // Resolved eagerly in the constructor, which usually runs on the HTTP request thread.
  // execute() runs later on the async job-worker thread, where RequestContextHolder is empty.
  private final Locale locale;

  public DOFSynchronizationJob(@NonNull DOFSettings dofSettings) {
    this.settings = dofSettings;
    this.locale = resolveLocale();
  }

  @Override
  public void execute(JobDescriptor result) {
    synchronized (LOCK) {
      File tempFolder = null;
      try {
        String installationPath = settings.getInstallationPath();
        File targetFolder = StringUtils.isEmpty(installationPath) ? null : new File(installationPath, "Config");
        if (targetFolder == null || !targetFolder.exists()) {
          result.setError(ServerMessages.get("dof.sync.error.invalid_folder", locale, targetFolder == null ? "-" : targetFolder.getAbsolutePath()));
          return;
        }

        LOG.info("Downloading {}{}", DOWNLOAD_URL, MASKED_KEY);
        result.setStatus(ServerMessages.get("dof.sync.downloading", locale, DOWNLOAD_URL + MASKED_KEY));

        tempFolder = Files.createTempDirectory("dof-sync").toFile();
        File zipFile = new File(tempFolder, "directoutputconfig.zip");
        int status = download(DOWNLOAD_URL + settings.getApiKey(), zipFile);
        if (status == 401 || status == 403) {
          LOG.warn("DOF config download was rejected with status {}, the API key is invalid.", status);
          result.setError(ServerMessages.get("dof.sync.error.invalid_api_key", locale));
          return;
        }
        if (!zipFile.exists()) {
          LOG.warn("DOF config download failed, status {}", status);
          result.setError(ServerMessages.get("dof.sync.error.download_failed", locale));
          return;
        }

        if (result.isCancelled()) {
          return;
        }

        LOG.info("Extracting DOF config folder {}", targetFolder.getAbsolutePath());
        result.setStatus(ServerMessages.get("dof.sync.status", locale, installationPath));

        // the existing config is only replaced once the archive has been extracted completely
        File extracted = new File(tempFolder, "config");
        if (!RarUtil.unrar(zipFile, extracted) || !containsConfig(extracted)) {
          LOG.error("The downloaded DOF config is not a valid archive, the existing config is kept.");
          result.setError(ServerMessages.get("dof.sync.error.extract_failed", locale));
          return;
        }
        FileUtils.copyDirectory(extracted, targetFolder, null, false);
        result.setProgress(1);
      }
      catch (Exception e) {
        // messages may contain the download URL, so neither the raw message nor the stack trace is logged
        String message = maskApiKey(e.getClass().getSimpleName() + ": " + e.getMessage());
        LOG.error("Failed to synchronize the DOF config: {}", message);
        result.setError(ServerMessages.get("dof.sync.error.execute_failed", locale, message));
      }
      finally {
        FileUtils.deleteQuietly(tempFolder);
        LOG.info("DOF sync job finished.");
      }
    }
  }

  /**
   * Writes the target file only if the server answered with a file.
   *
   * @return the HTTP status code
   */
  protected int download(@NonNull String downloadUrl, @NonNull File targetFile) throws Exception {
    try (WebClient webClient = new WebClient(BrowserVersion.FIREFOX)) {
      // the exception message would contain the URL including the API key
      webClient.getOptions().setThrowExceptionOnFailingStatusCode(false);
      Page page = webClient.getPage(downloadUrl);
      int status = page.getWebResponse().getStatusCode();
      if (status == 200 && page instanceof UnexpectedPage downloadPage) {
        try (InputStream in = downloadPage.getInputStream()) {
          Files.copy(in, targetFile.toPath());
        }
      }
      return status;
    }
  }

  private static boolean containsConfig(@NonNull File folder) {
    File[] files = folder.listFiles((dir, name) -> name.toLowerCase().endsWith(".ini"));
    return files != null && Arrays.stream(files).anyMatch(f -> f.length() > 0);
  }

  private String maskApiKey(@NonNull String message) {
    return StringUtils.isEmpty(settings.getApiKey()) ? message : message.replace(settings.getApiKey(), MASKED_KEY);
  }

  @Override
  public void cancel(JobDescriptor jobDescriptor) {
    Job.super.cancel(jobDescriptor);
    LOG.info("Cancelled {}", this);
  }

  private Locale resolveLocale() {
    try {
      ServletRequestAttributes attrs =
          (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attrs != null) {
        String lang = attrs.getRequest().getHeader("Accept-Language");
        return ServerMessages.parseLocale(lang);
      }
    }
    catch (Exception ignored) {}
    return Locale.ENGLISH;
  }

}
