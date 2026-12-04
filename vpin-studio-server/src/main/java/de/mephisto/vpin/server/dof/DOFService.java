package de.mephisto.vpin.server.dof;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.components.ComponentSummary;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.dof.DOFSettings;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.util.DateUtil;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.time.*;
import java.util.stream.Stream;

import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import de.mephisto.vpin.server.util.ServerMessages;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;

@Service
public class DOFService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(DOFService.class);

  public static final String COM_OBJECT_DLL = "DirectOutputComObject.dll";

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private JobService jobService;

  public DOFSettings saveSettings(DOFSettings settings) {
    try {
      preferencesService.savePreference(settings);
      return getSettings();
    }
    catch (Exception e) {
      LOG.error("Saving dof settings failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Saving dof settings failed: " + e.getMessage());
    }
  }

  public DOFSettings getSettings() {
    try {
      DOFSettings settings = preferencesService.getJsonPreference(PreferenceNames.DOF_SETTINGS, DOFSettings.class);
      settings.setValidDOFFolder(StringUtils.isEmpty(settings.getInstallationPath()) || new File(settings.getInstallationPath(), "config").exists());
      return settings;
    }
    catch (Exception e) {
      LOG.error("Getting dof settings failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Get of settings failed: " + e.getMessage());
    }
  }

  public JobDescriptor asyncSync() {
    DOFSynchronizationJob job = new DOFSynchronizationJob(getSettings());
    JobDescriptor jobDescriptor = new JobDescriptor(JobType.DOF_SYNC);
    jobDescriptor.setTitle(ServerMessages.get("dof.sync.title", resolveLocale()));
    jobDescriptor.setJob(job);

    jobService.offer(jobDescriptor);
    LOG.info("Offered DOF Sync job.");
    return jobDescriptor;
  }

  public JobDescriptor sync(boolean wait) {
    if (wait) {
      DOFSynchronizationJob job = new DOFSynchronizationJob(getSettings());
      JobDescriptor result = new JobDescriptor();
      result.setTitle(ServerMessages.get("dof.sync.title", resolveLocale()));
      result.setJob(job);
      job.execute(result);
      return result;
    }

    return asyncSync();
  }

  private boolean isValidInstallation(DOFSettings settings) {
    if (StringUtils.isEmpty(settings.getInstallationPath())) {
      return false;
    }
    return new File(settings.getInstallationPath(), "config").exists();
  }

  /**
   * The config is due if it has never been synchronized or if the last synchronization is older than the interval.
   */
  static boolean isSyncDue(@NonNull File mappingsFile, int intervalDays, @NonNull Instant now) {
    if (!mappingsFile.exists()) {
      return true;
    }
    return Instant.ofEpochMilli(mappingsFile.lastModified()).plus(Duration.ofDays(intervalDays)).isBefore(now);
  }

  @Nullable
  public File getInstallationFolder() {
    DOFSettings settings = preferencesService.getJsonPreference(PreferenceNames.DOF_SETTINGS, DOFSettings.class);
    if (StringUtils.isEmpty(settings.getInstallationPath())) {
      return null;
    }

    return new File(settings.getInstallationPath());
  }

  public boolean isValid() {
    return getBinariesFolder() != null;
  }

  /**
   * Returns the folder with the DOF DLLs, the 64-bit version is preferred.
   */
  @Nullable
  public File getBinariesFolder() {
    File folder = getInstallationFolder();
    if (folder == null) {
      return null;
    }
    return Stream.of(folder, new File(folder, "x64"), new File(folder, "x86")).filter(DOFService::hasBinaries).findFirst().orElse(null);
  }

  /**
   * The MSI installer puts the DLLs into the subfolders "x64" and "x86", the ZIP releases have them in the root folder.
   */
  public static boolean isMultiPlatformInstallation(@NonNull File installationFolder) {
    return !hasBinaries(installationFolder)
        && (hasBinaries(new File(installationFolder, "x64")) || hasBinaries(new File(installationFolder, "x86")));
  }

  private static boolean hasBinaries(@NonNull File folder) {
    return new File(folder, COM_OBJECT_DLL).exists();
  }

  public ComponentSummary getComponentSummary() {
    ComponentSummary summary = new ComponentSummary();
    summary.setType(ComponentType.dof);

    if (isValid()) {
      File tableMappingsfile = new File(getInstallationFolder(), "Config/tablemappings.xml");
      if (tableMappingsfile.exists()) {
        summary.addEntry("tablemappings.xml", tableMappingsfile.getAbsolutePath());
        summary.addEntry(ServerMessages.msg("component.summary.last_modified"), DateUtil.formatDateTime(OffsetDateTime.ofInstant(Instant.ofEpochMilli(tableMappingsfile.lastModified()), ZoneId.systemDefault())));
      }
    }
    else {
      summary.addEntry("tablemappings.xml", "-");
      summary.addEntry(ServerMessages.msg("component.summary.last_modified"), "-");
    }

    return summary;
  }

  @Override
  public void afterPropertiesSet() {
    new Thread(() -> {
      try {
        long start = System.currentTimeMillis();
        Thread.currentThread().setName("DOF Synchronizer");
        DOFSettings settings = getSettings();
        if (!settings.getSyncEnabled()) {
          return;
        }

        int interval = settings.getInterval();
        String key = settings.getApiKey();
        if (interval > 0 && !StringUtils.isEmpty(key)) {
          boolean doSync = false;
          if (isValidInstallation(settings)) {
            doSync = isSyncDue(new File(settings.getInstallationPath(), "Config/tablemappings.xml"), interval, Instant.now());
          }
          else {
            LOG.info("Skipped DOF sync, because the config is not valid or set.");
          }

          if (doSync) {
            sync(false);
            LOG.info("DOF Synchronizer finished, took {}ms.", (System.currentTimeMillis() - start));
          }
        }
      }
      catch (Exception e) {
        LOG.error("Failed to synchronize DOF settings: {}", e.getMessage(), e);
      }
    }).start();
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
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
