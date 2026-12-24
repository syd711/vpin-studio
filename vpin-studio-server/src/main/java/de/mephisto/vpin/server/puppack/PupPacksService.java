package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.commons.OrbitalPins;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.puppacks.PupPackLocation;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.system.VidUtil;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxPluginFolders;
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
import java.util.ArrayList;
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
   * Standalone mode only: the packs of the PinUP Player installation, which plays the ones of the other emulators, e.g.
   * Future Pinball. The {@link #pupPackCache} has the packs of VPX, which may be other ones with the same name.
   */
  private final Map<String, PupPack> playerPupPackCache = new ConcurrentHashMap<>();

  /**
   * Only used by the PUP plugin of VPX: the packs in the pupvideos folders next to the tables by folder, empty for folders without media.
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
   * The {@code PUPFolder} is only known to VPX: the packs of the other emulators, e.g. Future Pinball, are always played
   * by the PinUP Player.
   *
   * @param emulator the emulator whose VPinballX.ini is used in Standalone mode, null for the first one with a folder
   * @return the folder, may not exist, null if there is no shared folder (Standalone mode only)
   */
  @Nullable
  public File getPupVideosFolder(@Nullable GameEmulator emulator) {
    if (!Features.IS_STANDALONE) {
      return new File(systemService.getPinupInstallationFolder(), "PUPVideos");
    }

    if (isPlayerPupPackUsed(emulator)) {
      return getPlayerPupVideosFolder();
    }

    List<GameEmulator> emulators = emulator != null ? List.of(emulator) : emulatorService.getVpxGameEmulators();
    for (GameEmulator e : emulators) {
      File pupFolder = vpxSettingsService.getPluginFolders(e).pupFolder();
      if (pupFolder != null) {
        return findPupVideosFolder(pupFolder);
      }
    }

    return getPlayerPupVideosFolder();
  }

  /**
   * @return true for the emulators without a PUP plugin of their own in Standalone mode
   */
  private static boolean isPlayerPupPackUsed(@Nullable GameEmulator emulator) {
    return Features.IS_STANDALONE && emulator != null && emulator.getType() != null && emulator.getType() != EmulatorType.VisualPinball;
  }

  /**
   * @return the existing PUPVideos folder of the PinUP Player installation, null if it is not installed
   */
  @Nullable
  private File getPlayerPupVideosFolder() {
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
    Set<File> folders = getVpxPupVideosFolders();
    if (Features.IS_STANDALONE && emulatorService.getGameEmulators().stream().anyMatch(PupPacksService::isPlayerPupPackUsed)) {
      folders.add(getPlayerPupVideosFolder());
      folders.remove(null);
    }
    return folders;
  }

  @NonNull
  private Set<File> getVpxPupVideosFolders() {
    Set<File> folders = new LinkedHashSet<>();
    if (Features.IS_STANDALONE) {
      for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
        if (!isPlayerPupPackUsed(emulator)) {
          folders.add(getPupVideosFolder(emulator));
        }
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
    //VPX prefers the pack next to the table over the shared one, the PinUP Player does not know it
    File tablePupPackFolder = folderLookupService.getTablePupPackFolder(game);
    if (tablePupPackFolder != null && (Features.IS_STANDALONE || isVpxPupPluginUsed(game))) {
      Optional<PupPack> tablePupPack = tablePupPackCache.computeIfAbsent(tablePupPackFolder,
          folder -> Optional.ofNullable(createPupPack(folder)).filter(PupPacksService::isValidPupPack));
      if (tablePupPack.isPresent()) {
        return tablePupPack.get();
      }
    }

    Map<String, PupPack> packs = isPlayerPupPackUsed(game.getEmulator()) ? playerPupPackCache : pupPackCache;
    if (!StringUtils.isEmpty(game.getScannedPupPackName()) && packs.containsKey(game.getScannedPupPackName().toLowerCase())) {
      return packs.get(game.getScannedPupPackName().toLowerCase());
    }
    if (!StringUtils.isEmpty(game.getRomAlias()) && packs.containsKey(game.getRomAlias().toLowerCase())) {
      return packs.get(game.getRomAlias().toLowerCase());
    }
    if (!StringUtils.isEmpty(game.getRom()) && packs.containsKey(game.getRom().toLowerCase())) {
      return packs.get(game.getRom().toLowerCase());
    }
    if (!StringUtils.isEmpty(game.getTableName()) && packs.containsKey(game.getTableName().toLowerCase())) {
      return packs.get(game.getTableName().toLowerCase());
    }

    String fileName = FilenameUtils.getBaseName(game.getGameFileName());
    if (packs.containsKey(fileName.toLowerCase())) {
      return packs.get(fileName.toLowerCase());
    }
    return null;
  }

  /**
   * VPX 10.8.1 and newer replace PinUP Player with their own PUP plugin if it is enabled. The plugins are loaded for
   * every table, so the .ini file of the table can override the VPinballX.ini.
   */
  public boolean isVpxPupPluginUsed(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !game.isVpxGame() || !EmulatorVersion.isVpxPerTableFileLayoutSupported(emulator.getEmulatorVersion())) {
      return false;
    }
    boolean enabled = vpxSettingsService.isPluginEnabled(emulator, "PUP");
    File tableIni = game.getEffectiveIniFile();
    if (tableIni != null && tableIni.isFile()) {
      try {
        return VpxPluginFolders.isPluginEnabled(VpxIni.readValues(tableIni), "PUP", enabled);
      }
      catch (Exception e) {
        LOG.warn("Failed to read {}: {}", tableIni.getAbsolutePath(), e.getMessage());
      }
    }
    return enabled;
  }

  /**
   * Packs are disabled with a PUPHideNext.txt, which only PinUP Player reads (see {@link #writePUPHideNext(Game)}), the
   * PUP plugin of VPX ignores it. The flag is stored by the frontend, there is none in Standalone mode.
   */
  public boolean isDisableSupported(@NonNull Game game) {
    return !Features.IS_STANDALONE && !isVpxPupPluginUsed(game);
  }

  /**
   * @return true if the PUP plugin of VPX is used, but finds no pack for the table: the one shown for it is in the
   * folder of the PinUP Player, and this is not the PUPFolder of the VPinballX.ini
   */
  public boolean isPupPackUnused(@NonNull Game game) {
    PupPack pupPack = getCachedPupPack(game);
    if (pupPack == null || pupPack.getPupPackFolder() == null || game.getGameFile() == null || !isVpxPupPluginUsed(game)) {
      return false;
    }
    Set<String> names = getPackNames(game, pupPack);
    if (findPackFolder(findPupVideosFolder(game.getGameFile().getParentFile()), names) != null) {
      return false;
    }
    File pupFolder = vpxSettingsService.getPluginFolders(game.getEmulator()).pupFolder();
    if (pupFolder == null) {
      return true;
    }
    File pupVideosFolder = findPupVideosFolder(pupFolder);
    return !isSameFolder(pupVideosFolder, pupPack.getPupPackFolder().getAbsoluteFile().getParentFile())
        && findPackFolder(pupVideosFolder, names) == null;
  }

  @NonNull
  private static Set<String> getPackNames(@NonNull Game game, @NonNull PupPack shownPupPack) {
    Set<String> names = new LinkedHashSet<>();
    for (String name : new String[]{game.getScannedPupPackName(), game.getRomAlias(), game.getRom(), game.getTableName(), shownPupPack.getName()}) {
      if (!StringUtils.isBlank(name)) {
        names.add(name);
      }
    }
    return names;
  }

  /**
   * The existing PUP pack folders of a table and the one that is played (vpinball sources, PUPManager::FindGameDir): the
   * PUP plugin of VPX searches the pupvideos folder next to the table first and then the one in PUPFolder of the
   * VPinballX.ini, PinUP Player only knows its own PUPVideos folder.
   *
   * @param shownPupPack the pack the Studio shows for the table, see {@link #getPupPack(Game)}
   */
  @NonNull
  public List<PupPackLocation> getPupPackLocations(@NonNull Game game, @NonNull PupPack shownPupPack) {
    File shown = shownPupPack.getPupPackFolder();
    Set<String> names = getPackNames(game, shownPupPack);

    boolean plugin = isVpxPupPluginUsed(game);
    File tablePack = game.isVpxGame() && game.getGameFile() != null
        ? findPackFolder(findPupVideosFolder(game.getGameFile().getParentFile()), names) : null;
    File pupFolder = plugin ? vpxSettingsService.getPluginFolders(game.getEmulator()).pupFolder() : null;
    File pluginPack = pupFolder != null ? findPackFolder(findPupVideosFolder(pupFolder), names) : null;
    File pinupFolder = systemService.getPinupInstallationFolder();
    File pinupPack = pinupFolder != null ? findPackFolder(findPupVideosFolder(pinupFolder), names) : null;

    File used = pinupPack;
    if (plugin) {
      used = tablePack != null ? tablePack : pluginPack;
    }

    List<PupPackLocation> locations = new ArrayList<>();
    addLocation(locations, tablePack, PupPackLocation.Type.TABLE, shown, used);
    addLocation(locations, pluginPack, getSharedType(pluginPack), shown, used);
    addLocation(locations, pinupPack, PupPackLocation.Type.PINUP, shown, used);
    addLocation(locations, shown, getSharedType(shown), shown, used);
    return locations;
  }

  private static void addLocation(@NonNull List<PupPackLocation> locations, @Nullable File folder, PupPackLocation.@NonNull Type type,
                                  @NonNull File shown, @Nullable File used) {
    if (folder != null && locations.stream().noneMatch(l -> isSameFolder(new File(l.getPath()), folder))) {
      locations.add(new PupPackLocation(type, folder.getAbsolutePath(), isSameFolder(folder, shown), used != null && isSameFolder(folder, used)));
    }
  }

  /**
   * The PUPFolder of VPX usually is the PinUP installation, which is unknown to the server in Standalone mode.
   */
  private PupPackLocation.@NonNull Type getSharedType(@Nullable File packFolder) {
    File installation = packFolder != null && packFolder.getAbsoluteFile().getParentFile() != null
        ? packFolder.getAbsoluteFile().getParentFile().getParentFile() : null;
    if (installation == null) {
      return PupPackLocation.Type.PUP_FOLDER;
    }
    File pinupFolder = systemService.getPinupInstallationFolder();
    boolean pinup = (pinupFolder != null && isSameFolder(pinupFolder, installation)) || new File(installation, "PinUpPlayer.exe").isFile();
    return pinup ? PupPackLocation.Type.PINUP : PupPackLocation.Type.PUP_FOLDER;
  }

  /**
   * The folder only has to exist for VPX, also without media. Packs of PinMAME games may be in a "pinmame" subfolder.
   */
  @Nullable
  private static File findPackFolder(@NonNull File pupVideosFolder, @NonNull Set<String> names) {
    File[] folders = pupVideosFolder.listFiles(File::isDirectory);
    if (folders == null) {
      return null;
    }
    File[] pinMameFolders = new File(pupVideosFolder, "pinmame").listFiles(File::isDirectory);
    for (String name : names) {
      for (File[] candidates : new File[][]{pinMameFolders, folders}) {
        if (candidates != null) {
          for (File folder : candidates) {
            if (folder.getName().equalsIgnoreCase(name)) {
              return folder;
            }
          }
        }
      }
    }
    return null;
  }

  private static boolean isSameFolder(@NonNull File a, @NonNull File b) {
    try {
      return a.getCanonicalFile().equals(b.getCanonicalFile());
    }
    catch (IOException e) {
      return a.getAbsoluteFile().equals(b.getAbsoluteFile());
    }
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
    this.playerPupPackCache.clear();
    this.tablePupPackCache.clear();
    long start = System.currentTimeMillis();
    Set<File> vpxFolders = getVpxPupVideosFolders();
    for (File pupPackFolder : getAllPupVideosFolders()) {
      boolean vpx = vpxFolders.contains(pupPackFolder);
      boolean player = isPlayerFolder(pupPackFolder);
      LOG.info("Refreshing PUP pack info from \"{}\"", pupPackFolder.getAbsolutePath());
      if (pupPackFolder.exists()) {
        File[] pupPacks = pupPackFolder.listFiles((dir, name) -> new File(dir, name).isDirectory());
        if (pupPacks != null) {
          for (File packFolder : pupPacks) {
            loadPupPack(packFolder, vpx, player);
          }
        }
      }
      else {
        LOG.error("PUP pack folder {} does not exist.", pupPackFolder.getAbsolutePath());
      }
    }
    long end = System.currentTimeMillis();
    LOG.info("Finished PUP pack scan, found {} packs ({}ms)", Math.max(pupPackCache.size(), playerPupPackCache.size()), (end - start));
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
    File pupVideosFolder = packFolder.getParentFile();
    boolean player = isPlayerFolder(pupVideosFolder);
    return loadPupPack(packFolder, !player || getVpxPupVideosFolders().contains(pupVideosFolder), player);
  }

  /**
   * @param vpx    the pack is in a folder VPX tables use, always true with a frontend
   * @param player the pack is in the folder of the PinUP Player, Standalone mode only
   */
  private PupPack loadPupPack(@NonNull File packFolder, boolean vpx, boolean player) {
    PupPack pupPack = createPupPack(packFolder);
    if (pupPack != null && isValidPupPack(pupPack)) {
      String name = packFolder.getName().toLowerCase();
      if (vpx) {
        pupPackCache.put(name, pupPack);
      }
      if (player) {
        playerPupPackCache.put(name, pupPack);
      }
    }
    return pupPack;
  }

  private boolean isPlayerFolder(@Nullable File pupVideosFolder) {
    File playerFolder = Features.IS_STANDALONE ? getPlayerPupVideosFolder() : null;
    return playerFolder != null && pupVideosFolder != null && isSameFolder(playerFolder, pupVideosFolder);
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
        uploadDescriptor.setError(ServerMessages.msg(game != null && isPlayerPupPackUsed(game.getEmulator()) ? "puppack.error.no_player" : "puppack.error.no_folder"));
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
