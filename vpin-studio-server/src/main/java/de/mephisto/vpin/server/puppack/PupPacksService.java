package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.commons.OrbitalPins;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.system.VidUtil;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

import de.mephisto.vpin.server.util.ServerMessages;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Locale;

@Service
public class PupPacksService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(PupPacksService.class);

  private final static String PUP_PACK_TWEAKER_EXE = "PupPackScreenTweaker.exe";

  @Autowired
  private SystemService systemService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private JobService jobService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Lazy
  @Autowired
  private EmulatorService emulatorService;

  @Lazy
  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Lazy
  @Autowired
  private FolderLookupService folderLookupService;

  private final Map<String, PupPack> pupPackCache = new ConcurrentHashMap<>();

  /**
   * Standalone mode only: the packs in the pupvideos folders next to the tables by folder, empty for folders without media.
   */
  private final Map<File, Optional<PupPack>> tablePupPackCache = new ConcurrentHashMap<>();

  private final AtomicBoolean pupPackScanActive = new AtomicBoolean(false);

  private final List<Runnable> refreshListeners = new CopyOnWriteArrayList<>();

  /**
   * The listener is called every time the PUP pack folder has been scanned again.
   */
  public void addRefreshListener(@NonNull Runnable listener) {
    refreshListeners.add(listener);
  }

  /**
   * The shared folder of the PUP packs: the PUPVideos folder of the PinUP Player installation. There may be none in
   * Standalone mode, where VPX reads the packs from the "pupvideos" folder in {@code [Plugin.PUP] PUPFolder} instead.
   *
   * @param emulator the emulator whose VPinballX.ini is used in Standalone mode, null for the first one with a folder
   * @return the folder, may not exist, null if there is no shared folder (Standalone mode only)
   */
  @Nullable
  public File getPupVideosFolder(@Nullable GameEmulator emulator) {
    if (!Features.IS_STANDALONE) {
      return new File(systemService.getPinupInstallationFolder(), "PUPVideos");
    }

    List<GameEmulator> emulators = emulator != null ? List.of(emulator) : emulatorService.getVpxGameEmulators();
    for (GameEmulator e : emulators) {
      File pupFolder = vpxSettingsService.getPluginFolders(e).pupFolder();
      if (pupFolder != null) {
        return findPupVideosFolder(pupFolder);
      }
    }

    File pinupFolder = systemService.getPinupInstallationFolder();
    File pupVideosFolder = pinupFolder != null ? new File(pinupFolder, "PUPVideos") : null;
    return pupVideosFolder != null && pupVideosFolder.isDirectory() ? pupVideosFolder : null;
  }

  @NonNull
  private static File findPupVideosFolder(@NonNull File pupFolder) {
    File[] folders = pupFolder.listFiles((dir, name) -> name.equalsIgnoreCase("pupvideos") && new File(dir, name).isDirectory());
    return folders != null && folders.length > 0 ? folders[0] : new File(pupFolder, "pupvideos");
  }

  @NonNull
  private Set<File> getAllPupVideosFolders() {
    Set<File> folders = new LinkedHashSet<>();
    if (Features.IS_STANDALONE) {
      for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
        folders.add(getPupVideosFolder(emulator));
      }
    }
    folders.add(getPupVideosFolder(null));
    folders.remove(null);
    return folders;
  }

  public PupPack getMenuPupPack() {
    File pupPackFolder = getPupVideosFolder(null);
    if (pupPackFolder == null) {
      return null;
    }
    File menuPupPackFolder = new File(pupPackFolder, "PinUpMenu");
    return menuPupPackFolder.exists() ? loadPupPack(menuPupPackFolder) : null;
  }

  public boolean delete(@NonNull Game game) {
    PupPack pupPack = getPupPack(game);
    if (pupPack == null) {
      return true;
    }
    if (!pupPack.delete()) {
      return false;
    }
    LOG.info("Deleted {}", pupPack.getPupPackFolder().getAbsolutePath());
    clearCache();
    gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.PUP_PACK, pupPack.getName());
    return true;
  }

  @Nullable
  public PupPack getPupPackCached(@NonNull Game game) {
    return getCachedPupPack(game);
  }

  @Nullable
  public PupPack getPupPack(@NonNull Game game) {
    PupPack cachedPupPack = getCachedPupPack(game);
    if (cachedPupPack != null) {
      invalidate(cachedPupPack);
    }
    return getCachedPupPack(game);
  }

  @Nullable
  private PupPack getCachedPupPack(@NonNull Game game) {
    if (Features.IS_STANDALONE) {
      //VPX prefers the pack next to the table over the shared one
      File tablePupPackFolder = folderLookupService.getTablePupPackFolder(game);
      if (tablePupPackFolder != null) {
        Optional<PupPack> tablePupPack = tablePupPackCache.computeIfAbsent(tablePupPackFolder,
            folder -> Optional.ofNullable(createPupPack(folder)).filter(PupPacksService::isValidPupPack));
        if (tablePupPack.isPresent()) {
          return tablePupPack.get();
        }
      }
    }

    if (!StringUtils.isEmpty(game.getScannedPupPackName()) && pupPackCache.containsKey(game.getScannedPupPackName().toLowerCase())) {
      return pupPackCache.get(game.getScannedPupPackName().toLowerCase());
    }
    if (!StringUtils.isEmpty(game.getRomAlias()) && pupPackCache.containsKey(game.getRomAlias().toLowerCase())) {
      return pupPackCache.get(game.getRomAlias().toLowerCase());
    }
    if (!StringUtils.isEmpty(game.getRom()) && pupPackCache.containsKey(game.getRom().toLowerCase())) {
      return pupPackCache.get(game.getRom().toLowerCase());
    }
    if (!StringUtils.isEmpty(game.getTableName()) && pupPackCache.containsKey(game.getTableName().toLowerCase())) {
      return pupPackCache.get(game.getTableName().toLowerCase());
    }

    String fileName = FilenameUtils.getBaseName(game.getGameFileName());
    if (pupPackCache.containsKey(fileName.toLowerCase())) {
      return pupPackCache.get(fileName.toLowerCase());
    }
    return null;
  }

  private void invalidate(PupPack cachedPupPack) {
    File pupPackFolder = cachedPupPack.getPupPackFolder();
    if (tablePupPackCache.remove(pupPackFolder) == null) {
      loadPupPack(pupPackFolder);
    }
    LOG.info("Invalidated PUP Pack \"{}\"", pupPackFolder.getAbsolutePath());
  }

  private void refresh() {
    if (!Features.PUPPACKS_ENABLED) {
      return;
    }

    pupPackScanActive.set(true);
    this.pupPackCache.clear();
    this.tablePupPackCache.clear();
    long start = System.currentTimeMillis();
    for (File pupPackFolder : getAllPupVideosFolders()) {
      LOG.info("Refreshing PUP pack info from \"{}\"", pupPackFolder.getAbsolutePath());
      if (pupPackFolder.exists()) {
        File[] pupPacks = pupPackFolder.listFiles((dir, name) -> new File(dir, name).isDirectory());
        if (pupPacks != null) {
          for (File packFolder : pupPacks) {
            loadPupPack(packFolder);
          }
        }
      }
      else {
        LOG.error("PUP pack folder {} does not exist.", pupPackFolder.getAbsolutePath());
      }
    }
    long end = System.currentTimeMillis();
    LOG.info("Finished PUP pack scan, found {} packs ({}ms)", pupPackCache.size(), (end - start));
    pupPackScanActive.set(false);

    for (Runnable listener : refreshListeners) {
      try {
        listener.run();
      }
      catch (Exception e) {
        LOG.error("PUP pack refresh listener failed: {}", e.getMessage(), e);
      }
    }
  }

  public PupPack loadPupPack(File packFolder) {
    PupPack pupPack = createPupPack(packFolder);
    if (pupPack != null && isValidPupPack(pupPack)) {
      pupPackCache.put(packFolder.getName().toLowerCase(), pupPack);
    }
    return pupPack;
  }

  private static boolean isValidPupPack(@NonNull PupPack pupPack) {
    return OrbitalPins.isOrbitalPin(pupPack.getName()) || pupPack.containsFileWithSuffixes("mp4", "mkv", "png");
  }

  @Nullable
  private static PupPack createPupPack(@NonNull File packFolder) {
    try {
      PupPack pupPack = new PupPack(packFolder);
      if (new File(packFolder, "scriptonly.txt").exists()) {
        pupPack.setScriptOnly(true);
      }
      return pupPack;
    }
    catch (Exception e) {
      LOG.error("Failed to load PUP pack {}: {}", packFolder.getAbsolutePath(), e.getMessage());
    }
    return null;
  }

  public JobDescriptor option(Game game, String option) {
    PupPack pupPack = getPupPack(game);
    JobDescriptor jobDescriptor = pupPack.executeOption(option);
    gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.PUP_PACK, pupPack.getName());
    return jobDescriptor;
  }

  public boolean setPupPackEnabled(Game game, boolean enable) {
    boolean b = frontendService.setPupPackEnabled(game, enable);
    gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.PUP_PACK, game.getRom());
    return b;
  }

  public boolean isScanActive() {
    return this.pupPackScanActive.get();
  }

  public boolean hasPupPack(Game game) {
    return getCachedPupPack(game) != null;
  }

  public boolean isPupPackDisabled(@Nullable Game game) {
    return game.isPupPackDisabled();
  }


  public List<String> getMissingResources(Game game) {
    PupPack puppack = getCachedPupPack(game);
    if (puppack != null) {
      return puppack.getMissingResources();
    }
    return null;
  }

  public void writePUPHideNext(Game game) {
    try {
      PupPack pupPack = getPupPack(game);
      if (pupPack != null) {
        File pupPackFolder = pupPack.getPupPackFolder();
        if (pupPackFolder.exists()) {
          File hideNextFile = new File(pupPackFolder, "PUPHideNext.txt");
          if (!hideNextFile.exists()) {
            FileUtils.touch(hideNextFile);
            LOG.info("Written PUPHideNext.txt for {}", game.getRom());
            gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.PUP_PACK, pupPack.getName());
          }
          else {
            LOG.info("PUPHideNext.txt already exists for {}", game.getRom());
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to create PUPHideNext.txt for {}: {}", game.getGameDisplayName(), e.getMessage(), e);
    }
  }

  public void installPupPack(@NonNull UploadDescriptor uploadDescriptor, @NonNull UploaderAnalysis analysis, boolean async) throws IOException {
    installPupPack(uploadDescriptor, analysis, async, null, null);
  }

  /**
   * Installs the PUP pack into the PUPVideos folder of the PinUP system, PinUP Popper and the PinUP Player of older VPX
   * versions use it there. In Standalone mode, the folder set in the VPinballX.ini is used, without a shared folder the
   * pack is only installed next to the table.
   *
   * @param game                 the table the pack is installed for, null if unknown
   * @param tablePupVideosFolder the pupvideos folder next to the table the pack is also copied into (VPX 10.9, see
   *                             UniversalUploadService#getTablePupVideosFolder), null for none
   */
  public void installPupPack(@NonNull UploadDescriptor uploadDescriptor, @NonNull UploaderAnalysis analysis, boolean async,
                             @Nullable Game game, @Nullable File tablePupVideosFolder) throws IOException {
    if (!Features.PUPPACKS_ENABLED) {
      return;
    }

    File tempFile = new File(uploadDescriptor.getTempFilename());
    String rom = analysis.getRomFromPupPack();
    if (StringUtils.isEmpty(rom)) {
      LOG.info("PUP pack extraction has been cancelled, no ROM could be resolved");
      uploadDescriptor.setError(ServerMessages.msg("puppack.error.no_pup_pack"));
      return;
    }

    File pupVideosFolder = getPupVideosFolder(game != null ? game.getEmulator() : null);
    if (pupVideosFolder == null) {
      if (tablePupVideosFolder == null) {
        LOG.error("PUP pack \"{}\" not installed, there is no shared PUP pack folder and no table folder.", rom);
        uploadDescriptor.setError(ServerMessages.msg("puppack.error.no_folder"));
        return;
      }
      pupVideosFolder = tablePupVideosFolder;
      tablePupVideosFolder = null;
    }
    else if (!pupVideosFolder.exists() && !(Features.IS_STANDALONE && pupVideosFolder.getParentFile().isDirectory())) {
      uploadDescriptor.setError(ServerMessages.msg("puppack.error.invalid_folder", pupVideosFolder.getAbsolutePath()));
      return;
    }

    LOG.info("Extracting PUP pack to {}", pupVideosFolder.getAbsolutePath());
    if (!pupVideosFolder.exists() && !pupVideosFolder.mkdirs()) {
      uploadDescriptor.setError(ServerMessages.msg("puppack.error.create_folder", pupVideosFolder.getAbsolutePath()));
      return;
    }

    File pupPackFolder = new File(pupVideosFolder, rom);
    if (pupPackFolder.exists() && pupPackFolder.isDirectory()) {
      LOG.info("Existing PUP pack folder \"{}\" found, deleting it first.", rom);
      SystemUtil.deleteFileOrFolder(pupPackFolder);
      pupPackFolder.mkdirs();
    }

    LOG.info("Starting PUP pack extraction for ROM '{}'", rom);
    PupPackInstallerJob job = new PupPackInstallerJob(this, tempFile, pupVideosFolder, analysis.getPupPackRootDirectory(), rom, async, tablePupVideosFolder, game != null ? game.getId() : -1);
    if (!async) {
      JobDescriptor jobDescriptor = new JobDescriptor(JobType.PUP_INSTALL);
      job.execute(jobDescriptor);
    }
    else {
      JobDescriptor jobDescriptor = new JobDescriptor(JobType.PUP_INSTALL);
      jobDescriptor.setTitle(ServerMessages.get("puppack.install.title", resolveLocale(), uploadDescriptor.getOriginalUploadFileName()));
      jobDescriptor.setJob(job);

      jobService.offer(jobDescriptor);
    }
  }

  public void exportDefaultPicture(@NonNull Game game, @NonNull File target) {
    PupPack pupPack = getPupPack(game);
    if (pupPack == null) {
      return;
    }

    File defaultPicture = new File(target.getParentFile(), SystemService.DEFAULT_BACKGROUND);
    if (defaultPicture.exists() && defaultPicture.length() > 0) {
      return;
    }

    if (defaultPicture.exists() && defaultPicture.length() == 0) {
      return;
    }

    if (!target.getParentFile().exists()) {
      target.getParentFile().mkdirs();
    }

    PupDefaultVideoResolver resolver = new PupDefaultVideoResolver(pupPack);
    File defaultVideo = resolver.findDefaultVideo();
    if (defaultVideo != null && defaultVideo.exists()) {
      if (defaultVideo.getName().endsWith(".png") || defaultVideo.getName().endsWith(".jpg") || defaultVideo.getName().endsWith(".jpeg")) {
        try {
          FileUtils.copyFile(defaultVideo, defaultPicture);
        }
        catch (IOException e) {
          LOG.error("failed to copy: {}", e.getMessage());
        }
      }
      else {
        if (VidUtil.export(defaultVideo, defaultPicture)) {
          LOG.info("Successfully extracted default background image {}", defaultPicture.getAbsolutePath());
        }
      }
    }
  }

  /**
   * @param pupVideosFolder the folder the pack has been installed into, the shared one or the one next to the table
   * @param gameId          the table the pack has been installed for, -1 if unknown
   */
  void pupPackInstalled(@NonNull File pupVideosFolder, @NonNull String rom, int gameId) {
    tablePupPackCache.clear();
    File pupPackFolder = new File(pupVideosFolder, rom);
    // a pack next to a table belongs to this table only
    if (pupPackFolder.exists() && getAllPupVideosFolders().contains(pupVideosFolder)) {
      loadPupPack(pupPackFolder);
    }
    // the pack name may differ from the ROM of the table
    if (gameId > 0) {
      gameLifecycleService.notifyGameAssetsChanged(gameId, AssetType.PUP_PACK, rom);
    }
    else {
      gameLifecycleService.notifyGameAssetsChanged(AssetType.PUP_PACK, rom);
    }
  }

  public boolean clearCache() {
    refresh();
    return true;
  }

  @Override
  public void afterPropertiesSet() {
    if (!Features.PUPPACKS_ENABLED) {
      return;
    }

    // the PinUP Player is optional in Standalone mode
    if (!Features.IS_STANDALONE) {
      File sourceExe = new File(SystemService.RESOURCES, "puppacktweaker/" + PUP_PACK_TWEAKER_EXE);
      File targetExe = new File(systemService.getPinupInstallationFolder(), PUP_PACK_TWEAKER_EXE);
      de.mephisto.vpin.restclient.util.FileUtils.checkedCopy(sourceExe, targetExe);
    }

    new Thread(() -> {
      try {
        Thread.currentThread().setName("PUP Pack Scanner");
        refresh();
      }
      catch (Exception e) {
        LOG.error("Error in PUP Pack Scanner thread: {}", e.getMessage(), e);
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
    catch (Exception ignored) {
    }
    return Locale.ENGLISH;
  }

}
