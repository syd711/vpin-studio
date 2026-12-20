package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.backups.BackupSourceRepresentation;
import de.mephisto.vpin.restclient.backups.BackupSourceType;
import de.mephisto.vpin.restclient.backups.VpaArchiveUtil;
import de.mephisto.vpin.restclient.games.descriptors.BackupExportDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.BackupRestoreCheckDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.BackupRestoreDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyHint;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.vpauthenticators.AuthenticationSettings;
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
import de.mephisto.vpin.server.vpauthenticators.VPAuthenticationService;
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

@Service
public class BackupService implements InitializingBean, PreferenceChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(BackupService.class);

  private static final Comparator<BackupDescriptor> BY_FILENAME = Comparator.comparing(BackupDescriptor::getFilename, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));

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
  private VPAuthenticationService vpAuthenticationService;

  @Autowired
  private PreferencesService preferencesService;

  @org.springframework.context.annotation.Lazy
  @Autowired
  private de.mephisto.vpin.server.vpx.VPXService vpxService;

  @org.springframework.context.annotation.Lazy
  @Autowired
  private de.mephisto.vpin.server.pinemhi.PINemHiService piNemHiService;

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
   * @return the backups of all enabled sources. Backups are encrypted with the account of the authentication
   * provider, so there are none to read without it.
   */
  @NonNull
  public List<BackupDescriptor> getBackupDescriptors() {
    if (!vpAuthenticationService.isAuthenticated()) {
      return Collections.emptyList();
    }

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
    if (!vpAuthenticationService.isAuthenticated()) {
      return Collections.emptyList();
    }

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
    jobDescriptor.setJob(new BackupInstallerJob(backupDescriptor, universalUploadService, gameService, emulator, cardService, locale, installDescriptor.isReplaceExisting()));
    jobService.offer(jobDescriptor);
    LOG.info("Offered restore job for \"{}\"", backupDescriptor.getTableDetails().getGameDisplayName());
    return true;
  }

  /**
   * Checks backups before they are restored onto a VPX 10.9 emulator, like the move/copy check
   * ({@code GameMoveCopyService#check}): which plugins the tables need and what has to be set up by hand. The backups
   * are only opened for their registry data (PinSound) and DMDDevice.ini data, the rest comes from their package info.
   */
  @NonNull
  public MoveCopyCheck checkRestore(@NonNull BackupRestoreCheckDescriptor checkDescriptor) {
    MoveCopyCheck check = new MoveCopyCheck();
    GameEmulator emulator = emulatorService.getGameEmulator(checkDescriptor.getEmulatorId());
    if (emulator == null || !emulator.isVpxEmulator() || !de.mephisto.vpin.server.emulators.EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      return check;
    }
    Map<String, List<String>> neededPlugins = new LinkedHashMap<>();
    List<String> pupTables = new ArrayList<>();
    List<String> b2sProTables = new ArrayList<>();
    List<String> resTables = new ArrayList<>();
    List<String> pinSoundTables = new ArrayList<>();
    List<String> dmdDeviceTables = new ArrayList<>();
    for (BackupRestoreDescriptor restoreDescriptor : checkDescriptor.getBackups()) {
      BackupDescriptor backup = getBackupDescriptors(restoreDescriptor.getArchiveSourceId(), restoreDescriptor.getFilename());
      if (backup == null || backup.getPackageInfo() == null) {
        continue;
      }
      de.mephisto.vpin.restclient.backups.BackupPackageInfo info = backup.getPackageInfo();
      String name = backup.getTableDetails() != null && StringUtils.isNotEmpty(backup.getTableDetails().getGameDisplayName())
          ? backup.getTableDetails().getGameDisplayName() : backup.getFilename();
      if (info.getRom() != null || info.getMameData() != null) {
        neededPlugins.computeIfAbsent("PinMAME", k -> new ArrayList<>()).add(name);
      }
      if (info.getDirectb2s() != null) {
        neededPlugins.computeIfAbsent("B2S", k -> new ArrayList<>()).add(name);
        if (de.mephisto.vpin.restclient.directb2s.BackglassFileType.isB2SPro(info.getDirectb2s().getFileName())) {
          b2sProTables.add(name);
        }
      }
      if (info.getPupPack() != null) {
        neededPlugins.computeIfAbsent("PUP", k -> new ArrayList<>()).add(name);
        pupTables.add(name);
      }
      if (info.getAltSound() != null) {
        neededPlugins.computeIfAbsent("AltSound", k -> new ArrayList<>()).add(name);
      }
      if (info.getRes() != null) {
        resTables.add(name);
      }
      if (info.getDmd() != null) {
        neededPlugins.computeIfAbsent("FlexDMD", k -> new ArrayList<>()).add(name);
      }
      // the DmdDevice.ini data is backed up on its own, also without the VPinMAME registry data
      if (StringUtils.isNotEmpty(backup.getAbsoluteFileName()) && new java.io.File(backup.getAbsoluteFileName()).isFile()) {
        try (net.lingala.zip4j.ZipFile zipFile = VpaArchiveUtil.createZipFile(new java.io.File(backup.getAbsoluteFileName()))) {
          if (info.getMameData() != null) {
            de.mephisto.vpin.restclient.backups.BackupMameData mameData = VpaArchiveUtil.readMameData(zipFile);
            if (mameData != null && de.mephisto.vpin.server.vpinmame.VPinMameService.getSoundMode(mameData.getRegistryData()) >= 2) {
              pinSoundTables.add(name);
            }
          }
          if (zipFile.getFileHeader(de.mephisto.vpin.restclient.dmd.DMDBackupData.BACKUP_FILENAME) != null) {
            dmdDeviceTables.add(name);
          }
        }
        catch (Exception e) {
          LOG.warn("Failed to check backup \"{}\": {}", backup.getFilename(), e.getMessage());
        }
      }
    }

    Map<String, List<String>> disabledPlugins = de.mephisto.vpin.server.vpx.VpxPluginFolders.findDisabledPlugins(
        vpxService.getVPXFile(emulator), emulator.getEmulatorVersion(), neededPlugins);
    if (disabledPlugins == null) {
      check.getHints().add(new MoveCopyHint(MoveCopyHint.NO_VPX_INI));
    }
    else {
      for (Map.Entry<String, List<String>> entry : disabledPlugins.entrySet()) {
        addHint(check, MoveCopyHint.PLUGIN_DISABLED, entry.getKey(), entry.getValue());
      }
    }
    addHint(check, MoveCopyHint.PUP_PACK_SETUP, null, pupTables);
    addHint(check, MoveCopyHint.B2SPRO_PLUGIN, null, b2sProTables);
    addHint(check, MoveCopyHint.DMDDEVICE_INI, null, dmdDeviceTables);
    addHint(check, MoveCopyHint.PINSOUND, null, pinSoundTables);
    addHint(check, MoveCopyHint.RES_FILE, null, resTables);
    if (piNemHiService.getAutoStart()) {
      check.getHints().add(new MoveCopyHint(MoveCopyHint.PINEMHI_UNSUPPORTED));
    }
    return check;
  }

  private static void addHint(@NonNull MoveCopyCheck check, @NonNull String code,
                              @Nullable String firstArg, @NonNull List<String> tables) {
    if (tables.isEmpty()) {
      return;
    }
    int max = 5;
    String names = tables.size() <= max ? String.join(", ", tables)
        : String.join(", ", tables.subList(0, max)) + ", … (+" + (tables.size() - max) + ")";
    check.getHints().add(firstArg != null
        ? new MoveCopyHint(code, firstArg, names)
        : new MoveCopyHint(code, names));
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
    if (PreferenceNames.AUTHENTICATION_SETTINGS.equalsIgnoreCase(propertyName)) {
      AuthenticationSettings authenticationSettings = preferencesService.getJsonPreference(PreferenceNames.AUTHENTICATION_SETTINGS, AuthenticationSettings.class);
      if (authenticationSettings.isAuthenticated() && !StringUtils.isEmpty(authenticationSettings.getToken())) {
        VpaArchiveUtil.setPassword(authenticationSettings.getToken());
      }
      else {
        VpaArchiveUtil.setPassword(null);
      }
      // archives that could (not) be read with the previous password
      invalidateCache();
    }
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
