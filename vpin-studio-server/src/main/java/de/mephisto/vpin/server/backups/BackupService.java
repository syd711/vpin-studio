package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.backups.BackupSourceRepresentation;
import de.mephisto.vpin.restclient.backups.BackupSourceType;
import de.mephisto.vpin.restclient.backups.VpaArchiveUtil;
import de.mephisto.vpin.restclient.games.descriptors.BackupExportDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.BackupRestoreCheckDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.BackupRestoreDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.vpauthenticators.AuthenticationSettings;
import de.mephisto.vpin.restclient.vpauthenticators.CredentialSettings;
import de.mephisto.vpin.restclient.vpf.VPFSettings;
import de.mephisto.vpin.restclient.vpu.VPUSettings;
import de.mephisto.vpin.server.backups.adapters.TableBackupAdapter;
import de.mephisto.vpin.server.backups.adapters.TableBackupAdapterFactory;
import de.mephisto.vpin.server.backups.adapters.vpa.VpaBackupSource;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.UniversalUploadService;
import de.mephisto.vpin.server.highscores.cards.CardService;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.apache.commons.lang3.StringUtils;
import de.mephisto.vpin.server.util.ServerMessages;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class BackupService implements InitializingBean, PreferenceChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(BackupService.class);

  private static final Comparator<BackupDescriptor> BY_FILENAME = Comparator.comparing(BackupDescriptor::getFilename, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));

  /**
   * The settings with login names that protect backups of older versions.
   */
  private static final Set<String> LEGACY_PASSWORD_SETTINGS = Set.of(PreferenceNames.AUTHENTICATION_SETTINGS, PreferenceNames.VPU_SETTINGS, PreferenceNames.VPF_SETTINGS);

  @Autowired
  private GameService gameService;

  @Autowired
  private BackupSourceRepository backupSourceRepository;

  @Autowired
  private JobService jobService;

  @Autowired
  private TableBackupAdapterFactory tableBackupAdapterFactory;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private CardService cardService;

  @Autowired
  private UniversalUploadService universalUploadService;

  @Autowired
  private PreferencesService preferencesService;

  @org.springframework.context.annotation.Lazy
  @Autowired
  private de.mephisto.vpin.server.vpx.VPXService vpxService;

  @org.springframework.context.annotation.Lazy
  @Autowired
  private de.mephisto.vpin.server.vpx.VpxSettingsService vpxSettingsService;

  /**
   * Accessed by request threads and job threads, always iterate over {@link #getAdapters()}.
   */
  private final Map<Long, BackupSourceAdapter> backupSourcesCache = Collections.synchronizedMap(new LinkedHashMap<>());

  private List<BackupSourceAdapter> getAdapters() {
    synchronized (backupSourcesCache) {
      return new ArrayList<>(backupSourcesCache.values());
    }
  }

  /**
   * @return the backups of the given table, matched by the game file name of the backup manifest
   */
  public List<BackupDescriptor> getBackupDescriptorForGame(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      return Collections.emptyList();
    }
    return getBackupDescriptors().stream()
        .filter(backupDescriptor -> BackupMatcher.isBackupOf(backupDescriptor.getTableDetails(), game, tableBackupAdapterFactory::isSourceTableInstalled))
        .collect(Collectors.toList());
  }

  /**
   * @return the backups of all enabled sources
   */
  @NonNull
  public List<BackupDescriptor> getBackupDescriptors() {
    List<BackupDescriptor> result = new ArrayList<>();
    for (BackupSourceAdapter adapter : getAdapters()) {
      if (adapter.getBackupSource().isEnabled()) {
        result.addAll(adapter.getBackupDescriptors());
      }
    }
    result.sort(BY_FILENAME);
    return result;
  }

  @NonNull
  public List<BackupDescriptor> getBackupDescriptors(long sourceId) {
    BackupSourceAdapter adapter = getBackupSourceAdapter(sourceId);
    if (adapter == null) {
      return Collections.emptyList();
    }
    List<BackupDescriptor> backupDescriptors = new ArrayList<>(adapter.getBackupDescriptors());
    backupDescriptors.sort(BY_FILENAME);
    return backupDescriptors;
  }

  @Nullable
  public BackupDescriptor getBackupDescriptors(long sourceId, @NonNull String filename) {
    BackupSourceAdapter sourceAdapter = getBackupSourceAdapter(sourceId);
    if (sourceAdapter == null) {
      return null;
    }
    for (BackupDescriptor descriptor : sourceAdapter.getBackupDescriptors()) {
      if (filename.equals(descriptor.getFilename())) {
        return descriptor;
      }
    }
    return null;
  }

  public boolean deleteBackup(long sourceId, @NonNull String filename) {
    BackupSourceAdapter sourceAdapter = getBackupSourceAdapter(sourceId);
    BackupDescriptor descriptor = getBackupDescriptors(sourceId, filename);
    if (sourceAdapter == null || descriptor == null) {
      LOG.warn("Backup \"{}\" of source {} not found for deletion.", filename, sourceId);
      return false;
    }
    return sourceAdapter.delete(descriptor);
  }

  public boolean deleteBackupSource(long id) {
    if (backupSourcesCache.remove(id) != null) {
      this.backupSourceRepository.deleteById(id);
      return true;
    }
    return false;
  }

  public List<BackupSource> getBackupSources() {
    return getAdapters().stream().map(BackupSourceAdapter::getBackupSource).collect(Collectors.toList());
  }

  @Nullable
  public BackupSourceAdapter getBackupSourceAdapter(long sourceId) {
    return backupSourcesCache.get(sourceId);
  }

  public void invalidateCache() {
    for (BackupSourceAdapter adapter : getAdapters()) {
      adapter.invalidate();
    }
  }

  public BackupSource save(BackupSourceRepresentation representation) {
    if (!BackupSourceType.Folder.name().equals(representation.getType())) {
      throw new UnsupportedOperationException("Unsupported backup source type: " + representation.getType());
    }

    Optional<BackupSource> byId = backupSourceRepository.findById(representation.getId());
    BackupSource backupSource = null;
    if (byId.isPresent()) {
      backupSource = byId.get();
    }
    else {
      backupSource = new BackupSource();
      backupSource.setCreatedAt(Instant.now());
      backupSource.setType(representation.getType());
    }

    backupSource.setLocation(representation.getLocation());
    backupSource.setName(representation.getName());
    backupSource.setAuthenticationType(representation.getAuthenticationType());
    backupSource.setLogin(representation.getLogin());
    backupSource.setPassword(representation.getPassword());
    backupSource.setEnabled(representation.isEnabled());
    backupSource.setSettings(representation.getSettings());

    BackupSource updatedSource = backupSourceRepository.saveAndFlush(backupSource);
    BackupSourceAdapter backupSourceAdapter = BackupSourceAdapterFactory.create(updatedSource);
    backupSourcesCache.put(updatedSource.getId(), backupSourceAdapter);
    LOG.info("(Re)created archive source adapter \"{}\"", updatedSource);
    return updatedSource;
  }

  public boolean restoreBackup(@NonNull BackupRestoreDescriptor installDescriptor, @NonNull Locale locale) {
    BackupDescriptor backupDescriptor = getBackupDescriptors(installDescriptor.getArchiveSourceId(), installDescriptor.getFilename());
    if (backupDescriptor == null) {
      LOG.error("Restore failed, backup \"{}\" of source {} not found.", installDescriptor.getFilename(), installDescriptor.getArchiveSourceId());
      return false;
    }
    GameEmulator emulator = emulatorService.getGameEmulator(installDescriptor.getEmulatorId());
    if (emulator == null) {
      LOG.error("Restore failed, emulator {} not found.", installDescriptor.getEmulatorId());
      return false;
    }

    JobDescriptor jobDescriptor = new JobDescriptor(JobType.BACKUP_INSTALL);
    jobDescriptor.setTitle(ServerMessages.get("backup.restore.title", locale) + ": \"" + backupDescriptor.getFilename() + "\"");
    jobDescriptor.setJob(new BackupInstallerJob(backupDescriptor, universalUploadService, gameService, emulator, cardService, locale, installDescriptor.isReplaceExisting(),
        vpxSettingsService, installDescriptor.getEnablePlugins()));
    jobService.offer(jobDescriptor);
    LOG.info("Offered restore job for \"{}\"", backupDescriptor.getTableDetails().getGameDisplayName());
    return true;
  }

  /**
   * Checks backups before they are restored onto a VPX 10.9 emulator, like the move/copy check
   * ({@code GameMoveCopyService#check}): which plugins the tables need, taken from the package info of the backups.
   */
  @NonNull
  public MoveCopyCheck checkRestore(@NonNull BackupRestoreCheckDescriptor checkDescriptor) {
    MoveCopyCheck check = new MoveCopyCheck();
    GameEmulator emulator = emulatorService.getGameEmulator(checkDescriptor.getEmulatorId());
    if (emulator == null || !emulator.isVpxEmulator() || !de.mephisto.vpin.server.emulators.EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      return check;
    }
    Map<String, List<String>> neededPlugins = new LinkedHashMap<>();
    for (BackupRestoreDescriptor restoreDescriptor : checkDescriptor.getBackups()) {
      BackupDescriptor backup = getBackupDescriptors(restoreDescriptor.getArchiveSourceId(), restoreDescriptor.getFilename());
      if (backup == null || backup.getPackageInfo() == null) {
        continue;
      }
      de.mephisto.vpin.restclient.backups.BackupPackageInfo info = backup.getPackageInfo();
      String name = backup.getTableDetails() != null && StringUtils.isNotEmpty(backup.getTableDetails().getGameDisplayName())
          ? backup.getTableDetails().getGameDisplayName() : backup.getFilename();
      // the registry data is part of every backup, without a file name if the table has no ROM
      if (info.getRom() != null || (info.getMameData() != null && StringUtils.isNotEmpty(info.getMameData().getFileName()))) {
        neededPlugins.computeIfAbsent("PinMAME", k -> new ArrayList<>()).add(name);
      }
      if (info.getDirectb2s() != null) {
        neededPlugins.computeIfAbsent("B2S", k -> new ArrayList<>()).add(name);
      }
      if (info.getPupPack() != null) {
        neededPlugins.computeIfAbsent("PUP", k -> new ArrayList<>()).add(name);
      }
      if (info.getAltSound() != null) {
        neededPlugins.computeIfAbsent("AltSound", k -> new ArrayList<>()).add(name);
      }
      if (info.getDmd() != null) {
        neededPlugins.computeIfAbsent("FlexDMD", k -> new ArrayList<>()).add(name);
      }
    }

    Map<String, List<String>> disabledPlugins = de.mephisto.vpin.server.vpx.VpxPluginFolders.findDisabledPlugins(
        vpxService.getVPXFile(emulator), emulator.getEmulatorVersion(), neededPlugins);
    check.setVpxIniMissing(disabledPlugins == null);
    check.setDisabledPlugins(new ArrayList<>((disabledPlugins != null ? disabledPlugins : neededPlugins).keySet()));
    return check;
  }

  public boolean backupTable(@NonNull BackupExportDescriptor exportDescriptor, @NonNull Locale locale) {
    BackupSourceAdapter backupSourceAdapter = getBackupSourceAdapter(exportDescriptor.getBackupSourceId());
    if (backupSourceAdapter == null) {
      LOG.error("Cancelled backup, backup source {} not found.", exportDescriptor.getBackupSourceId());
      return false;
    }

    boolean result = true;
    for (Integer gameId : exportDescriptor.getGameIds()) {
      Game game = gameService.getGame(gameId);
      if (game == null || !game.getGameFile().exists()) {
        LOG.error("Cancelled backup for id {}, invalid game data.", gameId);
        result = false;
        continue;
      }
      if (!backupTable(game, backupSourceAdapter, exportDescriptor, locale)) {
        result = false;
      }
    }
    return result;
  }

  private boolean backupTable(@NonNull Game game, @NonNull BackupSourceAdapter backupSourceAdapter,
                              @NonNull BackupExportDescriptor exportDescriptor, @NonNull Locale locale) {
    TableBackupAdapter adapter = tableBackupAdapterFactory.createAdapter(game, backupSourceAdapter, locale);
    if (adapter == null) {
      LOG.error("Cancelled backup of \"{}\", no backup adapter could be created.", game.getGameDisplayName());
      return false;
    }

    JobDescriptor descriptor = new JobDescriptor(JobType.TABLE_BACKUP);
    descriptor.setCancelable(true);
    descriptor.setTitle(ServerMessages.get("backup.job.title", locale) + ": \"" + game.getGameDisplayName() + "\"");
    descriptor.setGameId(game.getId());
    // the cached adapter instance is used, so that TableBackupJob#invalidate() actually
    // invalidates the cache that all read endpoints (and GameSerializer) query from
    descriptor.setJob(new TableBackupJob(frontendService, backupSourceAdapter, adapter, exportDescriptor, game.getId()));
    jobService.offer(descriptor);
    LOG.info("Offered export job for '{}'", game.getGameDisplayName());
    return true;
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) {
    if (LEGACY_PASSWORD_SETTINGS.contains(propertyName)) {
      VpaArchiveUtil.setLegacyPasswords(getLegacyPasswords());
      // archives that could (not) be read with the previous passwords
      invalidateCache();
    }
  }

  /**
   * Backups of older versions are protected with the login name of the VPU or VPF account. It does not matter if the login
   * has ever been verified, a wrong one just does not open the backup.
   */
  @NonNull
  private List<String> getLegacyPasswords() {
    AuthenticationSettings authenticationSettings = preferencesService.getJsonPreference(PreferenceNames.AUTHENTICATION_SETTINGS, AuthenticationSettings.class);
    CredentialSettings vpuSettings = preferencesService.getJsonPreference(PreferenceNames.VPU_SETTINGS, VPUSettings.class);
    CredentialSettings vpfSettings = preferencesService.getJsonPreference(PreferenceNames.VPF_SETTINGS, VPFSettings.class);
    return Stream.of(authenticationSettings.getToken(), vpuSettings.getLogin(), vpfSettings.getLogin())
        .filter(StringUtils::isNotBlank)
        .distinct()
        .toList();
  }

  @Override
  public void afterPropertiesSet() {
    preferenceChanged(PreferenceNames.AUTHENTICATION_SETTINGS, null, null);
    preferencesService.addChangeListener(this);

    // HTTP backup sources are not supported anymore
    for (BackupSource source : backupSourceRepository.findAll()) {
      if (!BackupSourceAdapterFactory.isSupported(source)) {
        LOG.warn("Removing unsupported backup source \"{}\" of type {}", source.getName(), source.getType());
        backupSourceRepository.deleteById(source.getId());
      }
    }

    List<BackupSource> all = backupSourceRepository.findAll();
    if (all.isEmpty()) {
      BackupSource backupSource = new BackupSource();
      backupSource.setCreatedAt(Instant.now());
      backupSource.setName("Default Backups Folder");
      backupSource.setType(BackupSourceType.Folder.name());
      backupSource.setLocation(VpaBackupSource.FOLDER.getAbsolutePath());
      backupSource.setEnabled(true);
      backupSourceRepository.saveAndFlush(backupSource);
      all = backupSourceRepository.findAll();
    }

    for (BackupSource as : all) {
      try {
        this.backupSourcesCache.put(as.getId(), BackupSourceAdapterFactory.create(as));
      }
      catch (Exception e) {
        LOG.error("Failed to create archive source: {}", e.getMessage(), e);
      }
    }

    new Thread(() -> {
      Thread.currentThread().setName("Backup Service Initializer");
      int count = 0;
      for (BackupSourceAdapter value : getAdapters()) {
        count += value.getBackupDescriptors().size();
      }
      LOG.info("Backup Service initialized with {} backups.", count);
    }).start();

    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
