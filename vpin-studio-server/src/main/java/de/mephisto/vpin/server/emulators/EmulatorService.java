package de.mephisto.vpin.server.emulators;

import de.mephisto.vpin.commons.MonitorInfoUtil;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.emulators.EmulatorTemplate;
import de.mephisto.vpin.restclient.emulators.EmulatorValidation;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.alx.AlxService;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.popper.pupgames.PUPGameImporter;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameEmulatorValidationService;
import de.mephisto.vpin.server.games.GameMediaService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class EmulatorService implements InitializingBean, PreferenceChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private GameEmulatorValidationService gameEmulatorValidationService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private EmulatorFactory emulatorFactory;

  @Lazy
  @Autowired
  private GameMediaService gameMediaService;

  @Autowired
  private DOFLinxService dofLinxService;

  @Autowired
  private PreferencesService preferencesService;

  @Lazy
  @Autowired
  private AlxService alxService;

  private final List<EmulatorChangeListener> listeners = new ArrayList<>();
  private final List<VpxVersionChangeListener> vpxVersionListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

  private final Map<Integer, GameEmulator> emulators = new LinkedHashMap<>();

  private FrontendService frontendService;

  public GameEmulator getGameEmulator(int emulatorId) {
    return this.emulators.get(emulatorId);
  }

  public Collection<GameEmulator> getGameEmulators() {
    return this.emulators.values();
  }

  public List<String> getAltExeNames(int emulatorId) {
    GameEmulator gameEmulator = getGameEmulator(emulatorId);
    // disabled emulators are not loaded
    return gameEmulator != null ? getAltExeNames(gameEmulator) : Collections.emptyList();
  }

  public List<String> getAltExeNames(GameEmulator emulator) {
    if (emulator.isVpxEmulator() && emulator.isValid() && emulator.getInstallationFolder().exists()) {
      File installationFolder = emulator.getInstallationFolder();
      String[] exeFiles = OSUtil.isWindows() ?
          installationFolder.list((dir, name) -> name.endsWith(".exe") && !name.toLowerCase().contains("install")) :
          // standalone builds: VPinballX_BGFX, VPinballX_GL, ...
          installationFolder.list((dir, name) -> name.startsWith("VPinballX") && new File(dir, name).canExecute());
      if (exeFiles == null) {
        exeFiles = new String[]{};
      }
      return Arrays.asList(exeFiles);
    }

    if (emulator.getExe() != null) {
      return List.of(emulator.getExe().getName());
    }
    return Collections.emptyList();
  }

  public List<GameEmulator> getValidatedGameEmulators() {
    List<GameEmulator> gameEmulators = new ArrayList<>(getGameEmulators());
    for (GameEmulator gameEmulator : gameEmulators) {
      List<ValidationState> validate = gameEmulatorValidationService.validate(frontendService.getFrontendType(), gameEmulator, true);
      gameEmulator.setValidationStates(validate);
    }
    gameEmulators.sort((o1, o2) -> o2.getName().compareTo(o1.getName()));
    return gameEmulators;
  }

  public List<GameEmulator> getValidGameEmulators() {
    List<GameEmulator> gameEmulators = getGameEmulators().stream().filter(GameEmulator::isValid).collect(Collectors.toList());
    Collections.sort(gameEmulators, (o1, o2) -> o2.getName().compareTo(o1.getName()));
    return gameEmulators;
  }

  public List<GameEmulator> getVpxGameEmulators() {
    return getGameEmulators().stream().filter(e -> e.isVpxEmulator() && e.isValid()).collect(Collectors.toList());
  }

  public List<GameEmulator> getFpGameEmulators() {
    return getGameEmulators().stream().filter(e -> e.isFpEmulator() && e.isValid()).collect(Collectors.toList());
  }

  public List<GameEmulator> getZenGameEmulators() {
    return getGameEmulators().stream().filter(e -> e.isZenEmulator() && e.isValid()).collect(Collectors.toList());
  }

  public List<GameEmulator> getBackglassGameEmulators() {
    return getGameEmulators().stream().filter(e -> (e.isVpxEmulator() || e.isZenEmulator()) && e.isValid()).collect(Collectors.toList());
  }

  /**
   * @return the installation folders of the VPX emulators, VPX 10.9 first
   */
  @NonNull
  private List<File> getVpxInstallationFolders() {
    return new ArrayList<>(getGameEmulators()).stream()
        .filter(e -> e.isVpxEmulator() && !StringUtils.isEmpty(e.getInstallationDirectory()))
        .sorted(Comparator.comparing((GameEmulator e) -> !EmulatorVersion.isVpx109CommandLine(e.getEmulatorVersion())))
        .map(GameEmulator::getInstallationFolder)
        .toList();
  }

  public void setFrontendService(FrontendService frontendService) {
    this.frontendService = frontendService;
  }

  public GameEmulator save(GameEmulator emulator) {
    GameEmulator saved = frontendService.saveEmulator(emulator);
    this.emulators.remove(saved.getId());
    loadEmulator(saved);
    synchronizeEmulator(saved);
    notifyEmulatorChange(saved.getId());
    return saved;
  }

  /**
   * Creates the emulator of a VPX installation that was installed next to an existing one.
   *
   * @param version      the minor version, e.g. "10.9"
   * @param exe          the executable of the new installation
   * @param sourceFolder the existing installation, the media folder and the parameters of its emulator are used
   */
  @NonNull
  public GameEmulator createVpxEmulator(@NonNull String version, @NonNull File exe, @NonNull File sourceFolder) {
    File installationFolder = exe.getParentFile();
    GameEmulator emulator = emulatorFactory.createVpxEmulator(version, exe, findVpxEmulator(sourceFolder));
    emulator.setName(getUniqueName(emulator.getName()));

    File tablesFolder = new File(emulator.getGamesDirectory());
    if (!tablesFolder.isDirectory() && !tablesFolder.mkdirs()) {
      LOG.warn("Failed to create the tables folder {}", tablesFolder.getAbsolutePath());
    }

    GameEmulator saved = save(emulator);
    if (saved.getId() <= 0) {
      // PinballX: the id is the position in the PinballX.ini, it is only known after reading it again
      this.emulators.remove(saved.getId());
      reloadEmulators();
    }
    GameEmulator created = findVpxEmulator(installationFolder);
    if (created == null) {
      throw new IllegalStateException("The frontend did not save the emulator \"" + emulator.getName() + "\".");
    }
    LOG.info("Created VPX emulator {}", created);
    return created;
  }

  @Nullable
  private GameEmulator findVpxEmulator(@NonNull File installationFolder) {
    Path folder = installationFolder.getAbsoluteFile().toPath().normalize();
    return getGameEmulators().stream()
        .filter(e -> e.isVpxEmulator() && !StringUtils.isEmpty(e.getInstallationDirectory()))
        .filter(e -> e.getInstallationFolder().getAbsoluteFile().toPath().normalize().equals(folder))
        .findFirst().orElse(null);
  }

  @NonNull
  private String getUniqueName(@NonNull String name) {
    String result = name;
    for (int i = 2; isNameUsed(result); i++) {
      result = name + " (" + i + ")";
    }
    return result;
  }

  private boolean isNameUsed(@NonNull String name) {
    return getGameEmulators().stream().anyMatch(e -> name.equalsIgnoreCase(e.getName()) || name.equalsIgnoreCase(e.getSafeName()));
  }

  public boolean delete(int emulatorId) {
    if (!frontendService.deleteEmulator(emulatorId)) {
      LOG.warn("Emulator {} was not deleted.", emulatorId);
      return false;
    }
    this.emulators.remove(emulatorId);
    notifyEmulatorChange(emulatorId);
    return true;
  }

  public void reloadEmulators() {
    FrontendConnector frontendConnector = frontendService.getFrontendConnector();
    frontendConnector.reloadCache();
    List<GameEmulator> ems = frontendConnector.getEmulators();
    this.emulators.clear();
    LOG.info("Found {} emulator(s): {}", ems.size(), ems.stream().map(e -> "\"" + e.getName() + "\" (" + e.getType() + ")").collect(Collectors.joining(", ")));
    for (GameEmulator emulator : ems) {
      long start = System.currentTimeMillis();
      loadEmulator(emulator);
      LOG.info("Loading of emulator {} took {}ms.", emulator.getName(), (System.currentTimeMillis() - start));
    }

    if (this.emulators.isEmpty()) {
      LOG.error("*****************************************************************************************");
      LOG.error("No valid game emulators folder, fill all(!) emulator directory settings in your frontend.");
      LOG.error("*****************************************************************************************");
    }
  }

  /**
   * Re-reads the executable versions of the VPX emulators, e.g. after a VPX update was installed into one of them.
   */
  public void refreshVpxVersions() {
    for (GameEmulator emulator : getGameEmulators()) {
      if (emulator.isVpxEmulator()) {
        String oldVersion = emulator.getEmulatorVersion();
        emulator.setEmulatorVersion(EmulatorVersion.resolve(emulator));
        emulator.setVpxBuild(EmulatorVersion.resolveBuild(emulator));
        emulator.setPerTableFileStructureSupported(emulator.isPerTableFileStructure() || EmulatorVersion.isVpxPerTableFileLayoutSupported(emulator.getEmulatorVersion()));
        if (!Objects.equals(oldVersion, emulator.getEmulatorVersion())) {
          LOG.info("VPX emulator \"{}\": version changed from {} to {}, detected as {}", emulator.getName(), oldVersion, emulator.getEmulatorVersion(),
              EmulatorVersion.getVpxVersionLabel(emulator.getEmulatorVersion()));
          for (VpxVersionChangeListener listener : vpxVersionListeners) {
            try {
              listener.vpxVersionChanged(emulator, oldVersion);
            }
            catch (Exception e) {
              LOG.error("VPX version change listener failed: {}", e.getMessage(), e);
            }
          }
        }
      }
    }
  }

  public void addVpxVersionChangeListener(VpxVersionChangeListener listener) {
    this.vpxVersionListeners.add(listener);
  }

  private void loadEmulator(GameEmulator emulator) {
    try {
      File mameFolder = new File(emulator.getInstallationDirectory(), "VPinMAME");
      if (mameFolder.exists()) {
        emulator.setMameDirectory(mameFolder.getAbsolutePath());
      }

      emulator.setPerTableFileStructure(emulator.isVpxEmulator() && !FolderLookupService.isPreferLegacyFileStructure(emulator, OSUtil.isWindows()));
      emulator.setEmulatorVersion(EmulatorVersion.resolve(emulator));
      emulator.setVpxBuild(EmulatorVersion.resolveBuild(emulator));
      if (emulator.isVpxEmulator()) {
        emulator.setPerTableFileStructureSupported(emulator.isPerTableFileStructure() || EmulatorVersion.isVpxPerTableFileLayoutSupported(emulator.getEmulatorVersion()));
        LOG.info("VPX emulator \"{}\": detected as {}, file version: {}, build: {}, per table file layout supported: {}", emulator.getName(),
            EmulatorVersion.getVpxVersionLabel(emulator.getEmulatorVersion()), emulator.getEmulatorVersion(), emulator.getVpxBuild(), emulator.isPerTableFileStructureSupported());
      }

      if (emulator.isVpxEmulator()) {
        // do not touch the romDirectory here: it is the value configured in the frontend and may be empty on purpose
        File romFolder = vPinMameService.getRomsFolder();
        if (romFolder != null && romFolder.exists()) {
          emulator.setDefaultRomDirectory(romFolder.getAbsolutePath());
        }
        else if (mameFolder.exists()) {
          emulator.setDefaultRomDirectory(new File(mameFolder, "roms").getAbsolutePath());
        }
        // else standalone layout: roms are next to each table, see FolderLookupService
      }

      if (emulator.isZenEmulator() && dofLinxService.isValid() && dofLinxService.getBackglassesFolder(emulator) != null) {
        File backglassesFolder = dofLinxService.getBackglassesFolder(emulator);
        if (backglassesFolder != null) {
          emulator.setBackglassDirectory(backglassesFolder.getAbsolutePath());
        }
      }

      emulators.put(emulator.getId(), emulator);

      LOG.info("Loaded Emulator: {}", emulator);
    }
    catch (Exception e) {
      LOG.error("Emulator initialization failed: {}", e.getMessage(), e);
    }
  }

  public EmulatorValidation validate(EmulatorType emulatorType) {
    return emulatorFactory.create(emulatorType);
  }

  public EmulatorValidation validate(EmulatorTemplate template) {
    return emulatorFactory.create(template);
  }

  /**
   * Standalone mode only, see {@link EmulatorFactory#createStandalone(EmulatorType, String)}
   */
  public EmulatorValidation validateInstallation(@NonNull EmulatorType emulatorType, @Nullable String installationDirectory) {
    return emulatorFactory.createStandalone(emulatorType, installationDirectory);
  }


  @EventListener(ApplicationReadyEvent.class)
  public void synchronizeEmulators() {
    for (GameEmulator emulator : this.emulators.values()) {
      synchronizeEmulator(emulator);
    }
  }

  /**
   * Used to synchronize emulators with .pupgames files to the latest lists.
   */
  private void synchronizeEmulator(GameEmulator emulator) {
    // Standalone mode has no database the games are imported into, the connector lists them
    if (!emulator.isEnabled() || frontendService.getFrontendType() == FrontendType.Standalone) {
      return;
    }

    int count = 0;
    if (emulator.isPupGameImportSupported()) {
      List<Game> gamesByEmulator = frontendService.getGamesByEmulator(emulator.getId());
      List<TableDetails> fullGameList = PUPGameImporter.read(emulator.getType(), emulator.getId());
      if (gamesByEmulator.isEmpty()) {
        for (TableDetails tableDetails : fullGameList) {
          int gameId = frontendService.importGame(tableDetails);
          if (gameId > 0) {
            gameMediaService.autoMatch(gameId, false);
            count++;
          }
        }
        LOG.info("\"{}\" emulator synchronization finished, added {} games.", emulator.getName(), count);
      }
      else if (gamesByEmulator.size() != fullGameList.size()) {
        for (TableDetails tableDetails : fullGameList) {
          if (!containsGame(gamesByEmulator, tableDetails)) {
            LOG.info("Found missing game for {}: {}", emulator.getName(), tableDetails.getGameDisplayName());
//            LOG.info("Importing missing game for {}: {}", emulator.getName(), tableDetails.getGameDisplayName());
//            int gameId = frontendService.importGame(tableDetails);
//            if (gameId > 0) {
//              gameMediaService.autoMatch(gameId, false);
//              count++;
//            }
          }
        }
      }

      cleanUpNonVPXDuplicates(emulator, gamesByEmulator);
    }
  }

  private void cleanUpNonVPXDuplicates(GameEmulator emulator, List<Game> gamesByEmulator) {
    Map<String, List<Game>> byBaseName = gamesByEmulator.stream()
        .collect(Collectors.groupingBy(g -> FilenameUtils.getBaseName(g.getGameFileName()).toLowerCase()));

    for (Map.Entry<String, List<Game>> entry : byBaseName.entrySet()) {
      List<Game> duplicates = entry.getValue();
      if (duplicates.size() > 1) {
        LOG.warn("Found {} duplicate entries for base name \"{}\" in emulator {}", duplicates.size(), entry.getKey(), emulator.getName());
        // Keep the game with the most playtime; fall back to first entry if all are zero
        Game keepGame = duplicates.stream()
            .max(Comparator.comparingInt(g -> alxService.getAlxSummary(g.getId()).getEntries().stream()
                .mapToInt(TableAlxEntry::getTimePlayedSecs).sum()))
            .orElse(duplicates.getFirst());
        for (Game duplicate : duplicates) {
          if (duplicate != keepGame) {
            LOG.info("Removing duplicate with less playtime: [{}] {}", duplicate.getId(), duplicate.getGameFileName());
            gamesByEmulator.remove(duplicate);
            frontendService.deleteGame(duplicate.getId());
            LOG.info("Removed non-VPX from frontend database: [{}] {}", duplicate.getId(), duplicate.getGameFileName());
          }
        }
      }
    }
  }

  private boolean containsGame(List<Game> gamesByEmulator, TableDetails tableDetails) {
    for (Game game : gamesByEmulator) {
      if (game.getGameFileName().equals(tableDetails.getGameFileName())) {
        return true;
      }
      if (game.getGameName().equals(tableDetails.getGameName())) {
        return true;
      }
      if (game.getGameDisplayName().equals(tableDetails.getGameDisplayName())) {
        return true;
      }
    }
    return false;
  }

  public boolean clearCache() {
    reloadEmulators();
    return true;
  }

  private void notifyEmulatorChange(int emulatorId) {
    for (EmulatorChangeListener listener : listeners) {
      listener.emulatorChanged(emulatorId);
    }
  }

  public void addEmulatorChangeListener(EmulatorChangeListener listener) {
    this.listeners.add(listener);
  }

  public void removeEmulatorChangeListener(EmulatorChangeListener listener) {
    this.listeners.remove(listener);
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (PreferenceNames.DOFLINX_SETTINGS.equals(propertyName)) {
      reloadEmulators();
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    MonitorInfoUtil.setVpxFolders(this::getVpxInstallationFolders);
    preferencesService.addChangeListener(this);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
