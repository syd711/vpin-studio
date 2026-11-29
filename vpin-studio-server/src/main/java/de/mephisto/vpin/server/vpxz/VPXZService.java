package de.mephisto.vpin.server.vpxz;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.connectors.github.GithubFileDownloader;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.VPXZExportDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.preferences.VPXZSettings;
import de.mephisto.vpin.restclient.vpxz.VPXMobileClient;
import de.mephisto.vpin.restclient.vpxz.VPXZInstallStatus;
import de.mephisto.vpin.restclient.vpxz.VPXZSourceRepresentation;
import de.mephisto.vpin.restclient.vpxz.VPXZSourceType;
import de.mephisto.vpin.restclient.vpxz.VPXZType;
import de.mephisto.vpin.restclient.vpxz.models.Table;
import de.mephisto.vpin.restclient.vpxz.models.Tables;
import de.mephisto.vpin.restclient.vpxz.models.Version;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class VPXZService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final String REPO_URL = "https://github.com/jsm174/vpx-standalone-scripts";
  public final static String VPX_SCRIPTS_FOLDER = SystemInfo.RESOURCES + "/vpxscripts";

  public final static File DEFAULT_FOLDER = new File(SystemService.RESOURCES, VPXZType.VPXZ.name().toLowerCase() + "/");

  private static final Comparator<VPXZDescriptor> DESCRIPTOR_COMPARATOR = Comparator.comparing(
      (VPXZDescriptor d) -> d.getFilename() != null ? d.getFilename() : "", String.CASE_INSENSITIVE_ORDER);

  @Autowired
  private GameService gameService;

  @Autowired
  private VPXZSourceRepository vpxzSourceRepository;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private JobService jobService;

  @Autowired
  private VPXZFileService vpxzFileService;

  @Autowired
  private PreferencesService preferencesService;

  private final Map<Long, VPXZSourceAdapter> vpxMobileSourcesCache = new ConcurrentHashMap<>();

  //------------------------------- device installation, one at a time --------------------------------------------------

  private final Object installLock = new Object();
  private volatile VPXZInstallStatus installStatus = new VPXZInstallStatus();
  private volatile VPXMobileClient installClient;
  private volatile boolean installCancelled = false;

  @Nullable
  private VPXMobileClient createMobileClient() {
    VPXZSettings vpxzSettings = getSettings();
    if (!vpxzSettings.isEnabled() || StringUtils.isBlank(vpxzSettings.getWebserverHost())) {
      return null;
    }
    return new VPXMobileClient(vpxzSettings.getWebserverHost(), vpxzSettings.getWebserverPort());
  }

  private VPXZSettings getSettings() {
    return preferencesService.getJsonPreference(PreferenceNames.VPXZ_SETTINGS, VPXZSettings.class);
  }

  @Nullable
  public Version ping() {
    VPXMobileClient client = createMobileClient();
    return client != null ? client.getInfo() : null;
  }

  @Nullable
  public Tables getMobileDeviceTables() {
    VPXMobileClient client = createMobileClient();
    return client != null ? client.getTables() : null;
  }

  /**
   * Deletes the folder of the table from the device.
   *
   * @return false if the table was not found or could not be deleted
   */
  public boolean deleteFromDevice(@NonNull String uuid) {
    VPXMobileClient client = createMobileClient();
    if (client == null) {
      return false;
    }
    Tables tables = client.getTables();
    Optional<Table> table = tables != null ? tables.findByUuid(uuid) : Optional.empty();
    if (table.isEmpty() || StringUtils.isEmpty(table.get().getDeletePath())) {
      LOG.warn("No table with uuid {} found on the mobile device.", uuid);
      return false;
    }

    try {
      String path = table.get().getDeletePath();
      LOG.info("Deleting \"{}\" from the mobile device", path);
      client.delete(path);
    }
    catch (IOException e) {
      LOG.error("Failed to delete table {} from the mobile device: {}", table.get().getName(), e.getMessage(), e);
      return false;
    }
    refreshDeviceTables(client);
    return true;
  }

  private void refreshDeviceTables(VPXMobileClient client) {
    try {
      client.refreshTables();
    }
    catch (IOException e) {
      LOG.warn("Failed to refresh the tables of the mobile device: {}", e.getMessage());
    }
  }

  /**
   * Starts the upload and extraction of a .vpxz file on the mobile device.
   *
   * @return the initial status, {@link VPXZInstallStatus.State#FAILED} if the installation could not be started
   */
  @NonNull
  public VPXZInstallStatus install(long sourceId, @NonNull String filename, @NonNull Locale locale) {
    synchronized (installLock) {
      if (installStatus.isRunning()) {
        return failedStatus(filename, ServerMessages.get("vpxz.error.install_running", locale, installStatus.getFilename()));
      }

      VPXZDescriptor descriptor = getVPXZDescriptor(sourceId, filename);
      VPXZSourceAdapter adapter = getVPXMobileSourceAdapter(sourceId);
      File vpxzFile = adapter != null ? adapter.getFile(filename) : null;
      if (descriptor == null || vpxzFile == null || !vpxzFile.isFile()) {
        return failedStatus(filename, ServerMessages.get("vpxz.error.not_found", locale, filename));
      }

      VPXMobileClient client = createMobileClient();
      if (client == null) {
        return failedStatus(filename, ServerMessages.get("vpxz.error.device_not_configured", locale));
      }

      installClient = client;
      installCancelled = false;
      installStatus = new VPXZInstallStatus(VPXZInstallStatus.State.UPLOADING, filename, 0, null);

      Thread thread = new Thread(() -> runInstallation(client, vpxzFile, locale));
      thread.setName("VPXZ Uploader for " + filename);
      thread.setDaemon(true);
      thread.start();
      return installStatus;
    }
  }

  private void runInstallation(VPXMobileClient client, File vpxzFile, Locale locale) {
    String filename = vpxzFile.getName();
    // the folder on the device is named like the .vpxz file, the "installed" check relies on that
    String targetFolder = FilenameUtils.getBaseName(filename);
    long start = System.currentTimeMillis();
    try {
      try {
        client.createFolder(targetFolder);
      }
      catch (IOException e) {
        // e.g. the folder exists already, the upload fails if it really is missing
        LOG.warn("Creating the folder \"{}\" on the mobile device failed: {}", targetFolder, e.getMessage());
      }

      boolean uploaded = client.uploadFile(vpxzFile, targetFolder, (bytesUploaded, totalBytes) -> {
        if (totalBytes > 0) {
          installStatus = new VPXZInstallStatus(VPXZInstallStatus.State.UPLOADING, filename, (double) bytesUploaded / totalBytes, null);
        }
      });

      if (!uploaded || installCancelled) {
        LOG.info("Installation of {} on the mobile device was cancelled.", filename);
        installStatus = new VPXZInstallStatus(VPXZInstallStatus.State.CANCELLED, filename, 0, null);
        return;
      }

      // can't be cancelled anymore
      installStatus = new VPXZInstallStatus(VPXZInstallStatus.State.EXTRACTING, filename, 1, null);
      client.extract(targetFolder, filename);
      refreshDeviceTables(client);

      installStatus = new VPXZInstallStatus(VPXZInstallStatus.State.FINISHED, filename, 1, null);
      LOG.info("Installed {} on the mobile device, took {}ms", filename, System.currentTimeMillis() - start);
    }
    catch (Exception e) {
      LOG.error("VPXZ installation of {} failed: {}", filename, e.getMessage(), e);
      installStatus = failedStatus(filename, ServerMessages.get("vpxz.error.install_failed", locale, e.getMessage()));
    }
    finally {
      installClient = null;
    }
  }

  private static VPXZInstallStatus failedStatus(String filename, String message) {
    return new VPXZInstallStatus(VPXZInstallStatus.State.FAILED, filename, 0, message);
  }

  /**
   * Stops a running upload, the extraction on the device can't be stopped anymore.
   *
   * @return true if the running upload was cancelled
   */
  public boolean cancelInstall() {
    synchronized (installLock) {
      VPXMobileClient client = installClient;
      if (client == null || installStatus.getState() != VPXZInstallStatus.State.UPLOADING) {
        return false;
      }
      installCancelled = true;
      client.cancelUpload();
      return true;
    }
  }

  @NonNull
  public VPXZInstallStatus getInstallStatus() {
    return installStatus;
  }

  //------------------------------- VPX standalone scripts --------------------------------------------------------------

  /**
   * @return the paths of the scripts relative to the scripts folder, e.g. "Table (Manufacturer 1990)/table.vbs"
   */
  public List<String> getVpxStandaloneFiles(boolean forceReload) {
    File folder = new File(VPX_SCRIPTS_FOLDER);
    try {
      if (forceReload) {
        GithubFileDownloader downloader = new GithubFileDownloader(REPO_URL);
        downloader.downloadVbsFiles(folder);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to download VPX sources: {}", e.getMessage(), e);
    }

    if (!folder.isDirectory()) {
      return Collections.emptyList();
    }

    Path root = folder.toPath();
    try (Stream<Path> files = Files.walk(root)) {
      return files.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase().endsWith(".vbs"))
          .map(p -> root.relativize(p).toString().replace('\\', '/'))
          .sorted(String.CASE_INSENSITIVE_ORDER)
          .collect(Collectors.toList());
    }
    catch (IOException e) {
      LOG.error("Failed to read VPX standalone scripts: {}", e.getMessage(), e);
      return Collections.emptyList();
    }
  }

  //------------------------------- .vpxz files -------------------------------------------------------------------------

  public List<VPXZDescriptor> getVPXZDescriptorForGame(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      return Collections.emptyList();
    }

    return getVPXZDescriptors().stream().filter(descriptor -> {
      TableDetails manifest = descriptor.getTableDetails();
      if (manifest == null) {
        return false;
      }
      return (manifest.getGameFileName() != null && manifest.getGameFileName().equals(game.getGameFileName())) ||
          (manifest.getGameName() != null && manifest.getGameName().equals(game.getGameName())) ||
          (manifest.getGameDisplayName() != null && manifest.getGameDisplayName().equals(game.getGameDisplayName()));
    }).collect(Collectors.toList());
  }

  /**
   * @return the .vpxz files of all enabled sources
   */
  @NonNull
  public List<VPXZDescriptor> getVPXZDescriptors() {
    List<VPXZDescriptor> result = new ArrayList<>();
    for (VPXZSourceAdapter adapter : vpxMobileSourcesCache.values()) {
      if (adapter.getVPXZSource().isEnabled()) {
        result.addAll(adapter.getVPXZDescriptors());
      }
    }
    result.sort(DESCRIPTOR_COMPARATOR);
    return result;
  }

  /**
   * @return the .vpxz files of the source, empty for an unknown or disabled source
   */
  @NonNull
  public List<VPXZDescriptor> getVPXZDescriptors(long sourceId) {
    VPXZSourceAdapter adapter = getVPXMobileSourceAdapter(sourceId);
    if (adapter == null || !adapter.getVPXZSource().isEnabled()) {
      return Collections.emptyList();
    }
    List<VPXZDescriptor> descriptors = new ArrayList<>(adapter.getVPXZDescriptors());
    descriptors.sort(DESCRIPTOR_COMPARATOR);
    return descriptors;
  }

  @Nullable
  public VPXZDescriptor getVPXZDescriptor(long sourceId, @Nullable String filename) {
    VPXZSourceAdapter sourceAdapter = getVPXMobileSourceAdapter(sourceId);
    if (sourceAdapter == null || filename == null) {
      return null;
    }
    return sourceAdapter.getVPXZDescriptors().stream().filter(d -> filename.equals(d.getFilename())).findFirst().orElse(null);
  }

  public boolean deleteVPXZ(long sourceId, @NonNull String filename) {
    VPXZSourceAdapter adapter = getVPXMobileSourceAdapter(sourceId);
    VPXZDescriptor descriptor = getVPXZDescriptor(sourceId, filename);
    if (adapter == null || descriptor == null) {
      return false;
    }
    return adapter.delete(descriptor);
  }

  //------------------------------- sources -----------------------------------------------------------------------------

  public boolean deleteVPXMobileSource(long id) {
    if (vpxMobileSourcesCache.remove(id) != null) {
      this.vpxzSourceRepository.deleteById(id);
      return true;
    }
    return false;
  }

  public List<VPXZSource> getVPXMobileSources() {
    return vpxMobileSourcesCache.values().stream().map(VPXZSourceAdapter::getVPXZSource)
        .sorted(Comparator.comparing(VPXZSource::getId, Comparator.nullsLast(Comparator.naturalOrder())))
        .collect(Collectors.toList());
  }

  @Nullable
  public VPXZSourceAdapter getVPXMobileSourceAdapter(long sourceId) {
    return vpxMobileSourcesCache.get(sourceId);
  }

  public void invalidateCache() {
    for (VPXZSourceAdapter adapter : vpxMobileSourcesCache.values()) {
      adapter.invalidate();
    }
  }

  public VPXZSource save(VPXZSourceRepresentation representation) {
    if (!VPXZSourceType.Folder.name().equals(representation.getType())) {
      throw new UnsupportedOperationException("Unsupported VPXZ source type: " + representation.getType());
    }

    Optional<VPXZSource> byId = vpxzSourceRepository.findById(representation.getId());
    VPXZSource vpxzSource;
    if (byId.isPresent()) {
      vpxzSource = byId.get();
    }
    else {
      vpxzSource = new VPXZSource();
      vpxzSource.setCreatedAt(Instant.now());
      vpxzSource.setType(representation.getType());
    }

    vpxzSource.setLocation(representation.getLocation());
    vpxzSource.setName(representation.getName());
    vpxzSource.setAuthenticationType(representation.getAuthenticationType());
    vpxzSource.setLogin(representation.getLogin());
    vpxzSource.setPassword(representation.getPassword());
    vpxzSource.setEnabled(representation.isEnabled());
    vpxzSource.setSettings(representation.getSettings());

    VPXZSource updatedSource = vpxzSourceRepository.saveAndFlush(vpxzSource);
    vpxMobileSourcesCache.put(updatedSource.getId(), VPXZSourceAdapterFactory.create(updatedSource));
    LOG.info("(Re)created vpxz source adapter \"{}\"", updatedSource);
    return updatedSource;
  }

  //------------------------------- export ------------------------------------------------------------------------------

  /**
   * Offers the export job.
   *
   * @return the error message when the job could not be started, null otherwise
   */
  @Nullable
  public String createVpxz(@NonNull VPXZExportDescriptor exportDescriptor, @NonNull Locale locale) {
    Game game = gameService.getGame(exportDescriptor.getGameId());
    if (game == null || !game.getGameFile().exists()) {
      LOG.error("Cancelled .vpxz export for game id {}, invalid game data.", exportDescriptor.getGameId());
      return ServerMessages.get("vpxz.error.invalid_game", locale);
    }

    VPXZSourceAdapter adapter = getVPXMobileSourceAdapter(exportDescriptor.getSourceId());
    if (adapter == null || !adapter.getVPXZSource().isEnabled()) {
      LOG.error("No enabled vpxz source found for {}", exportDescriptor.getSourceId());
      return ServerMessages.get("vpxz.error.invalid_source", locale);
    }

    File folder = new File(adapter.getVPXZSource().getLocation());
    if (!folder.isDirectory()) {
      return ServerMessages.get("vpxz.error.folder_missing", locale, folder.getAbsolutePath());
    }

    JobDescriptor descriptor = new JobDescriptor(JobType.VPXZ_EXPORT);
    descriptor.setCancelable(true);
    descriptor.setTitle(ServerMessages.get("vpxz.create.title", locale, game.getGameDisplayName()));
    descriptor.setGameId(game.getId());

    TableDetails tableDetails = frontendService.getTableDetails(game.getId());
    if (tableDetails == null) {
      tableDetails = new TableDetails();
    }
    descriptor.setJob(new VPXZCreationJob(vpxzFileService, adapter, game, tableDetails, getSettings(), exportDescriptor.getVpxStandaloneFile(), locale));
    jobService.offer(descriptor);
    LOG.info("Offered vpxz export job for '{}'", game.getGameDisplayName());
    return null;
  }

  @Override
  public void afterPropertiesSet() {
    if (!DEFAULT_FOLDER.exists() && !DEFAULT_FOLDER.mkdirs()) {
      LOG.error("Failed to create default VPXZ folder {}", DEFAULT_FOLDER.getAbsolutePath());
    }

    // HTTP sources are not supported anymore
    for (VPXZSource source : vpxzSourceRepository.findAll()) {
      if (!VPXZSourceAdapterFactory.isSupported(source)) {
        LOG.warn("Removing unsupported VPXZ source \"{}\" of type {}", source.getName(), source.getType());
        vpxzSourceRepository.deleteById(source.getId());
      }
    }

    List<VPXZSource> all = vpxzSourceRepository.findAll();
    if (all.isEmpty()) {
      VPXZSource source = new VPXZSource();
      source.setCreatedAt(Instant.now());
      source.setName("Default VPXZ Folder");
      source.setType(VPXZSourceType.Folder.name());
      source.setLocation(DEFAULT_FOLDER.getAbsolutePath());
      source.setEnabled(true);
      vpxzSourceRepository.saveAndFlush(source);
      all = vpxzSourceRepository.findAll();
    }

    for (VPXZSource source : all) {
      try {
        this.vpxMobileSourcesCache.put(source.getId(), VPXZSourceAdapterFactory.create(source));
      }
      catch (Exception e) {
        LOG.error("Failed to create VPXZ source: {}", e.getMessage(), e);
      }
    }

    new Thread(() -> {
      Thread.currentThread().setName("VPXZ Service Initializer");
      int count = 0;
      for (VPXZSourceAdapter value : vpxMobileSourcesCache.values()) {
        count += value.getVPXZDescriptors().size();
      }
      LOG.info("VPXZ Service initialized with {} files.", count);
    }).start();

    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
