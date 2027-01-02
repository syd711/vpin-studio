package de.mephisto.vpin.server.dof;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.components.ComponentSummary;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.dof.DOFSettings;
import de.mephisto.vpin.restclient.dof.DOFVpxConfigFolder;
import de.mephisto.vpin.restclient.dof.DOFVpxConfigFolder.Status;
import de.mephisto.vpin.restclient.dof.DOFVpxStatus;
import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.util.DateUtil;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vpx.VpxPluginFolders;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.io.FileUtils;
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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
  private static final String DOF_DLL = "DirectOutput.dll";

  /**
   * The folder libdof (the DOF plugin of VPX 10.9) reads the config from, inside [Plugin.DOF] DOFPath or the folder
   * of the VPinballX.ini.
   */
  public static final String VPX_CONFIG_FOLDER = "directoutputconfig";

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private JobService jobService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private BackglassService backglassService;

  public DOFSettings saveSettings(DOFSettings settings) {
    try {
      settings.setInstallationPath(normalizeInstallationPath(settings.getInstallationPath()));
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
      settings.setInstallationPath(normalizeInstallationPath(settings.getInstallationPath()));
      updateStatus(settings);
      return settings;
    }
    catch (Exception e) {
      LOG.error("Getting dof settings failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Get of settings failed: " + e.getMessage());
    }
  }

  public JobDescriptor asyncSync() {
    DOFSynchronizationJob job = new DOFSynchronizationJob(getSettings(), getVpxSyncTargets());
    JobDescriptor jobDescriptor = new JobDescriptor(JobType.DOF_SYNC);
    jobDescriptor.setTitle(ServerMessages.get("dof.sync.title", resolveLocale()));
    jobDescriptor.setJob(job);

    jobService.offer(jobDescriptor);
    LOG.info("Offered DOF Sync job.");
    return jobDescriptor;
  }

  public JobDescriptor sync(boolean wait) {
    if (wait) {
      DOFSynchronizationJob job = new DOFSynchronizationJob(getSettings(), getVpxSyncTargets());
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
    return isSyncable(new File(settings.getInstallationPath()));
  }

  /**
   * The DLLs and the config folder are checked separately: a missing config folder is created by the synchronization.
   */
  static void updateStatus(@NonNull DOFSettings settings) {
    if (StringUtils.isEmpty(settings.getInstallationPath())) {
      settings.setValidDOFFolder(true);
      settings.setBinariesMissing(false);
      settings.setConfigFolderMissing(false);
      return;
    }
    File folder = new File(settings.getInstallationPath());
    boolean installed = isInstallation(folder);
    settings.setValidDOFFolder(isSyncable(folder));
    settings.setBinariesMissing(!installed);
    settings.setConfigFolderMissing(installed && !resolveConfigFolder(folder).isDirectory());
  }

  /**
   * The folder DOF reads its config from: "Config", or the installation folder itself if there is no "Config" folder
   * and the config files are in there. DOF would ignore these files as soon as a "Config" folder exists.
   *
   * @return the folder, "Config" does not have to exist
   */
  @NonNull
  public static File resolveConfigFolder(@NonNull File installationFolder) {
    File config = new File(installationFolder, "Config");
    if (!config.isDirectory()) {
      File[] globalConfigs = installationFolder.listFiles((dir, name) -> {
        String lower = name.toLowerCase();
        return lower.startsWith("globalconfig") && lower.endsWith(".xml");
      });
      if ((globalConfigs != null && globalConfigs.length > 0) || !findConfigFiles(installationFolder).isEmpty()) {
        return installationFolder;
      }
    }
    return config;
  }

  /**
   * The config can be written if there is a config folder or a DOF installation to create it in.
   */
  static boolean isSyncable(@NonNull File installationFolder) {
    return new File(installationFolder, "Config").isDirectory() || isInstallation(installationFolder);
  }

  private static boolean isInstallation(@NonNull File folder) {
    return Stream.of(folder, new File(folder, "x64"), new File(folder, "x86"))
        .anyMatch(f -> hasBinaries(f) || new File(f, DOF_DLL).exists());
  }

  /**
   * The DLLs in "x64" and "x86" use the "Config" folder next to these folders, so the parent is the installation folder.
   */
  @Nullable
  static String normalizeInstallationPath(@Nullable String path) {
    if (StringUtils.isEmpty(path)) {
      return path;
    }
    File folder = new File(path);
    boolean platformFolder = folder.getName().equalsIgnoreCase("x64") || folder.getName().equalsIgnoreCase("x86");
    if (platformFolder && folder.getParent() != null && isInstallation(folder) && !new File(folder, "Config").isDirectory()) {
      return folder.getParent();
    }
    return path;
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

    return new File(normalizeInstallationPath(settings.getInstallationPath()));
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
   * The installer puts the DLLs into the subfolders "x64" and "x86", the ZIP releases have them in the root folder.
   */
  public static boolean isMultiPlatformInstallation(@NonNull File installationFolder) {
    return !hasBinaries(installationFolder)
        && (hasBinaries(new File(installationFolder, "x64")) || hasBinaries(new File(installationFolder, "x86")));
  }

  private static boolean hasBinaries(@NonNull File folder) {
    return new File(folder, COM_OBJECT_DLL).exists();
  }

  //------------------------------------------- VPX 10.9 (libdof) ---------------------------------------------------

  /**
   * The VPX emulators with the DOF plugin enabled (VPX 10.8.1+ plugins, DOF needs {@code [Plugin.DOF] Enable = 1}).
   * Only reads the VPinballX.ini files, nothing is compared.
   */
  @NonNull
  public List<VpxDofTarget> getVpxDofTargets() {
    List<VpxDofTarget> result = new ArrayList<>();
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      try {
        VpxDofTarget target = getVpxDofTarget(emulator);
        if (target != null) {
          result.add(target);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to resolve the DOF config folder of \"{}\": {}", emulator.getName(), e.getMessage(), e);
      }
    }
    return result;
  }

  /**
   * @return the libdof setup of the emulator, null if VPX does not use its DOF plugin
   */
  @Nullable
  public VpxDofTarget getVpxDofTarget(@NonNull GameEmulator emulator) {
    String version = emulator.getEmulatorVersion();
    if (!emulator.isVpxEmulator() || !EmulatorVersion.isVpxPerTableFileLayoutSupported(version)) {
      return null;
    }
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    if (!VpxPluginFolders.isPluginEnabled(values, "DOF", version)) {
      return null;
    }
    File baseFolder = VpxPluginFolders.folderValue(values, "plugin.DOF", "DOFPath", emulator.getInstallationFolder());
    boolean dofPathSet = baseFolder != null;
    if (baseFolder == null) {
      // not the folder of the ini: it may be next to the executable (portable installation) or set with -Ini
      baseFolder = vpxSettingsService.getPrefFolder(emulator);
    }
    return baseFolder != null ? new VpxDofTarget(emulator, new File(baseFolder, VPX_CONFIG_FOLDER), dofPathSet) : null;
  }

  /**
   * The "directoutputconfig" folders of the VPX emulators with the DOF plugin enabled and whether the B2S server
   * drives DOF too. Emulators that share a folder are listed each.
   */
  @NonNull
  public DOFVpxStatus getVpxStatus() {
    DOFVpxStatus status = new DOFVpxStatus();
    status.setFolders(getVpxConfigFolders());
    if (!status.getFolders().isEmpty()) {
      status.setB2sDofPlugin(getActiveB2SDofPlugin());
    }
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      if (isVpxPluginNeeded(emulator, vpxSettingsService.getCachedIniValues(emulator))) {
        status.getDisabledEmulators().add(emulator.getName());
      }
    }
    return status;
  }

  @NonNull
  public List<DOFVpxConfigFolder> getVpxConfigFolders() {
    List<DOFVpxConfigFolder> result = new ArrayList<>();
    File legacyConfigFolder = getLegacyConfigFolder();
    for (VpxDofTarget target : getVpxDofTargets()) {
      DOFVpxConfigFolder folder = new DOFVpxConfigFolder();
      folder.setEmulatorId(target.emulator().getId());
      folder.setEmulatorName(target.emulator().getName());
      folder.setDofPathSet(target.dofPathSet());
      folder.setFolder(target.configFolder().getAbsolutePath());
      folder.setStatus(getVpxConfigStatus(target.configFolder(), legacyConfigFolder));
      result.add(folder);
    }
    return result;
  }

  /**
   * B2S loads its plugins, DOF among them, if "ArePluginsOn" is set. A table that starts the B2S server then drives
   * the output controllers through DOF and through the DOF plugin of VPX at the same time.
   *
   * @return the DirectOutput plugin of the B2S server if the B2S plugins are switched on, null otherwise
   */
  @Nullable
  private String getActiveB2SDofPlugin() {
    try {
      DirectB2ServerSettings b2sSettings = backglassService.getServerSettings();
      if (b2sSettings == null || !b2sSettings.isPluginsOn()) {
        return null;
      }
      File b2sFolder = backglassService.getBackglassServerFolder();
      File plugin = b2sFolder != null ? findB2SDofPlugin(b2sFolder) : null;
      return plugin != null ? plugin.getAbsolutePath() : null;
    }
    catch (Exception e) {
      LOG.error("Failed to check the B2S plugins: {}", e.getMessage(), e);
      return null;
    }
  }

  /**
   * The DOF installer links DirectOutput into the "Plugins" (32-bit) or "Plugins64" folder of the B2S server, as
   * folder or as shortcut.
   */
  @Nullable
  static File findB2SDofPlugin(@NonNull File b2sFolder) {
    for (String pluginsFolder : List.of("Plugins64", "Plugins")) {
      File[] entries = new File(b2sFolder, pluginsFolder).listFiles();
      if (entries == null) {
        continue;
      }
      Arrays.sort(entries);
      for (File entry : entries) {
        if (entry.getName().toLowerCase().contains("directoutput")
            || (entry.isDirectory() && (new File(entry, "DirectOutput.dll").isFile() || new File(entry, COM_OBJECT_DLL).isFile()))) {
          return entry;
        }
      }
    }
    return null;
  }

  /**
   * The folders the synchronization writes to: one per folder, only if the folder or the one it is in exists.
   */
  @NonNull
  List<File> getVpxSyncTargets() {
    Set<File> targets = new LinkedHashSet<>();
    for (VpxDofTarget target : getVpxDofTargets()) {
      if (getVpxConfigStatus(target.configFolder(), null) != Status.BASE_FOLDER_MISSING) {
        targets.add(target.configFolder().getAbsoluteFile());
      }
    }
    return new ArrayList<>(targets);
  }

  /**
   * @return true if the DOF plugin of a VPX 10.9 emulator is off although there is a DOF installation with a config. Without the
   * plugin, only a B2S server with the DirectOutput plugin still drives DOF.
   */
  public boolean isVpxPluginNeeded(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values) {
    String version = emulator.getEmulatorVersion();
    if (!EmulatorVersion.isVpx109CommandLine(version) || VpxPluginFolders.isPluginEnabled(values, "DOF", version)
        || !vpxSettingsService.isPluginFolderInstalled(emulator, "DOF") || getCopyableConfigFolder() == null) {
      return false;
    }
    return VpxPluginFolders.isBackglassPluginEnabled(values, version) || getActiveB2SDofPlugin() == null;
  }

  /**
   * @return the config folder of the DOF installation, null if it has no config files
   */
  @Nullable
  public File getCopyableConfigFolder() {
    File config = getLegacyConfigFolder();
    return config != null && !findConfigFiles(config).isEmpty() ? config : null;
  }

  /**
   * Copies the config of the DOF installation into the folder of the DOF plugin, including the global and the cabinet config the
   * synchronization does not have. Existing files are kept.
   *
   * @return the names of the copied files
   */
  @NonNull
  public List<String> copyConfig(@NonNull File target) throws IOException {
    File source = getCopyableConfigFolder();
    if (source == null) {
      throw new IllegalStateException("The DOF installation has no config files.");
    }
    List<String> copied = copyConfig(source, target);
    LOG.info("Copied the DOF config from {} to {}: {}", source.getAbsolutePath(), target.getAbsolutePath(), copied);
    return copied;
  }

  @NonNull
  static List<String> copyConfig(@NonNull File source, @NonNull File target) throws IOException {
    Set<File> files = new TreeSet<>(findConfigFiles(source));
    File[] others = source.listFiles((dir, name) -> {
      String lower = name.toLowerCase();
      return lower.startsWith("tablemappings.") || lower.startsWith("directoutputshapes.") || lower.endsWith(".xml");
    });
    if (others != null) {
      files.addAll(Arrays.asList(others));
    }
    FileUtils.forceMkdir(target);
    List<String> copied = new ArrayList<>();
    for (File file : files) {
      File copy = new File(target, file.getName());
      if (!file.isFile() || copy.exists()) {
        continue;
      }
      if (file.getName().toLowerCase().startsWith("globalconfig")) {
        copyGlobalConfig(file, copy);
      }
      else {
        FileUtils.copyFile(file, copy);
      }
      copied.add(file.getName());
    }
    return copied;
  }

  /**
   * The global config contains the paths of the other files. Paths into the old config folder are changed to the new one, the
   * placeholders of the installation folder have another meaning in libdof. All other paths are kept.
   */
  private static void copyGlobalConfig(@NonNull File file, @NonNull File copy) throws IOException {
    // keeps the bytes of every encoding
    String xml = Files.readString(file.toPath(), StandardCharsets.ISO_8859_1);
    String source = toXmlBytes(file.getAbsoluteFile().getParent());
    String target = toXmlBytes(copy.getAbsoluteFile().getParent());
    Pattern folder = Pattern.compile("(?:" + Pattern.quote(source) + "|\\{(?:InstallDir|(?:Dll|Assembly)Dir(?:ectory)?|BinDir)}(?:[\\\\/]\\.\\.)?[\\\\/]Config)(?=[\\\\/<\"]|\\s*<)",
        Pattern.CASE_INSENSITIVE);
    Files.writeString(copy.toPath(), folder.matcher(xml).replaceAll(Matcher.quoteReplacement(target)), StandardCharsets.ISO_8859_1);
  }

  private static String toXmlBytes(@NonNull String path) {
    return new String(path.replace("&", "&amp;").getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
  }

  private static boolean isSyncTarget(@NonNull DOFVpxConfigFolder folder) {
    return folder.getStatus() != Status.BASE_FOLDER_MISSING;
  }

  /**
   * @return the config folder of the DOF installation, null if not set or missing
   */
  @Nullable
  private File getLegacyConfigFolder() {
    File installationFolder = getInstallationFolder();
    if (installationFolder == null) {
      return null;
    }
    File config = resolveConfigFolder(installationFolder);
    return config.isDirectory() ? config : null;
  }

  /**
   * @param legacyConfigFolder the "Config" folder of the DOF installation to compare with, null if there is none
   */
  @NonNull
  static Status getVpxConfigStatus(@NonNull File configFolder, @Nullable File legacyConfigFolder) {
    if (!configFolder.isDirectory() && !configFolder.getAbsoluteFile().getParentFile().isDirectory()) {
      return Status.BASE_FOLDER_MISSING;
    }
    List<File> configFiles = findConfigFiles(configFolder);
    if (configFiles.isEmpty()) {
      return Status.MISSING;
    }
    if (legacyConfigFolder != null) {
      for (File legacyFile : findConfigFiles(legacyConfigFolder)) {
        File copy = new File(configFolder, legacyFile.getName());
        try {
          if (!copy.isFile() || !FileUtils.contentEquals(legacyFile, copy)) {
            return Status.OUTDATED;
          }
        }
        catch (IOException e) {
          LOG.warn("Failed to compare {} with {}: {}", legacyFile.getAbsolutePath(), copy.getAbsolutePath(), e.getMessage());
          return Status.OUTDATED;
        }
      }
    }
    return Status.OK;
  }

  /**
   * The table config files, matched like libdof does (GlobalConfig::GetIniFilesDictionary).
   */
  @NonNull
  static List<File> findConfigFiles(@NonNull File folder) {
    File[] files = folder.listFiles((dir, name) -> {
      String lower = name.toLowerCase();
      return (lower.startsWith("directoutputconfig") || lower.startsWith("ledcontrol")) && lower.endsWith(".ini");
    });
    return files != null ? Arrays.asList(files) : List.of();
  }

  public ComponentSummary getComponentSummary() {
    ComponentSummary summary = new ComponentSummary();
    summary.setType(ComponentType.dof);

    if (isValid()) {
      File tableMappingsfile = new File(resolveConfigFolder(getInstallationFolder()), "tablemappings.xml");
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
          List<DOFVpxConfigFolder> vpxFolders = getVpxConfigFolders();
          if (isValidInstallation(settings)) {
            doSync = isSyncDue(new File(resolveConfigFolder(new File(settings.getInstallationPath())), "tablemappings.xml"), interval, Instant.now());
          }
          else if (vpxFolders.isEmpty()) {
            LOG.info("Skipped DOF sync, because the config is not valid or set.");
          }
          for (DOFVpxConfigFolder vpxFolder : vpxFolders) {
            File mappings = new File(vpxFolder.getFolder(), "tablemappings.xml");
            if (isSyncTarget(vpxFolder) && (isSyncDue(mappings, interval, Instant.now()) || vpxFolder.getStatus() != Status.OK)) {
              LOG.info("DOF config of VPX emulator \"{}\" is due: {}", vpxFolder.getEmulatorName(), vpxFolder.getStatus());
              doSync = true;
            }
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
