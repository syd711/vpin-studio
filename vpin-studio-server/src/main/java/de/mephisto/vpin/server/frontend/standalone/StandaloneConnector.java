package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.frontend.*;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.validation.BackglassValidationCode;
import de.mephisto.vpin.restclient.validation.GameValidationCode;
import de.mephisto.vpin.server.frontend.BaseConnector;
import de.mephisto.vpin.server.frontend.GameEntry;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * USes a table per structure folder :
 *
   - Table folder
    - <table>.vpx
    - <table>.vbs (if necessary)
    - <table>.ini (if desired)
    - <table>.directb2s (if desired)
    - music (if table has music)
       - *
    - pupvideos (if table has pup)
       - *
    - pinmame
       - roms
          - <rom>.zip
       - altcolor
          - <rom>
             - <rom>.cRZ (if you want)
       - altsound
          - <rom>
             - * (if you want)
       - nvram
          - <rom>.nv (if you want)
       - ini
          - <rom>.ini (if you want)

    also suport
     https://github.com/superhac/vpinfe
     https://github.com/superhac/vpinmediadb
 */
@Service("Standalone")
public class StandaloneConnector extends BaseConnector {
  public final static String STANDALONE = FrontendType.Standalone.name();

  private static final Logger LOG = LoggerFactory.getLogger(StandaloneConnector.class);

  private static final String VPX_EMUNAME = "Visual Pinball";

  @Autowired
  private SystemService systemService;

  @Autowired
  private StandaloneEmulatorStore emulatorStore;

  /** The information files of the tables by the path of their table file, see {@link #readInfo(File)} */
  private final Map<String, CachedInfo> infoCache = new ConcurrentHashMap<>();

  /** VPX 10.8.1+ may only ship the BGFX or GL build, e.g. "Visual Pinball X 10.8.1" contains just VPinballX_BGFX64.exe */
  static final String[] WINDOWS_EXES = {"VPinballX64.exe", "VPinballX_BGFX64.exe", "VPinballX_GL64.exe",
      "VPinballX.exe", "VPinballX_BGFX.exe", "VPinballX_GL.exe", "VPinball995.exe"};
  /** Names of the standalone builds, BGFX first as it is the default renderer since 10.8.1 */
  private static final String[] STANDALONE_EXES = {"VPinballX_BGFX", "VPinballX_GL", "VPinballX"};

  @Override
  public void initializeConnector() {
    super.setMediaAccessStrategy(new StandaloneMediaAccessStrategy());
  }

  /**
   * @param configured the configured executable, see {@link StandaloneEmulator}, absolute or relative to the installation folder
   * @return the executable, or a non-existing placeholder file inside the installation folder, never null
   */
  @NonNull
  static File resolveExe(@NonNull File installFolder, @Nullable String configured, boolean windows) {
    if (StringUtils.isNotEmpty(configured)) {
      File fexe = new File(configured);
      if (!fexe.isAbsolute()) {
        fexe = new File(installFolder, configured);
      }
      if (fexe.exists()) {
        return fexe;
      }
      LOG.error("The configured VPX executable {} does not exist, searching the installation folder.", fexe.getAbsolutePath());
    }

    for (String exe : windows ? WINDOWS_EXES : STANDALONE_EXES) {
      File fexe = new File(installFolder, exe);
      if (fexe.isFile() && (windows || fexe.canExecute())) {
        return fexe;
      }
    }
    // cannot be null
    return new File(installFolder, windows ? "vpx_not_found.exe" : "vpx_not_found");
  }

  @Override
  public List<FrontendPlayerDisplay> getFrontendPlayerDisplays() {
    return List.of();
  }

  @NonNull
  @Override
  public File getInstallationFolder() {
    return systemService.getStandaloneInstallationFolder();
  }

  /**
   * @return the tables folder of an installation if none is configured
   */
  @NonNull
  static File getDefaultTablesFolder(@NonNull File installFolder) {
    File tablesFolder = new File(installFolder, "Tables");
    File lowerCase = new File(installFolder, "tables");
    return !tablesFolder.exists() && lowerCase.exists() ? lowerCase : tablesFolder;
  }

  public Frontend getFrontend() {
    Frontend frontend = new Frontend();
    //frontend.setInstallationDirectory(getInstallationFolder().getAbsolutePath());
    frontend.setFrontendType(FrontendType.Standalone);
    frontend.setName(VPX_EMUNAME);
    // media is read from and written to the medias folder of each table, see StandaloneMediaAccessStrategy
    frontend.setSupportedScreens(StandaloneMediaAccessStrategy.getSupportedScreens());

    frontend.setIgnoredValidations(Arrays.asList(
        GameValidationCode.CODE_NO_AUDIO,
        GameValidationCode.CODE_NO_AUDIO_LAUNCH,
        GameValidationCode.CODE_NO_APRON,
        GameValidationCode.CODE_NO_INFO,
        GameValidationCode.CODE_NO_HELP,
        GameValidationCode.CODE_NO_TOPPER,
        GameValidationCode.CODE_NO_BACKGLASS,
        GameValidationCode.CODE_NO_DMD,
        GameValidationCode.CODE_NO_PLAYFIELD,
        GameValidationCode.CODE_NO_LOADING,
        GameValidationCode.CODE_NO_OTHER2,
        GameValidationCode.CODE_NO_LOGO,
        GameValidationCode.CODE_NO_WHEEL_IMAGE,
        // the start mode belongs to the B2S server, the preference is hidden in Standalone mode
        BackglassValidationCode.CODE_NOT_RUN_AS_EXE
    ));

    return frontend;
  }

  //------------------------------------------------------
  @Override
  protected List<GameEmulator> loadEmulators() {
    List<StandaloneEmulator> configs = emulatorStore.getEmulators();
    configs.forEach(this::applyInstallationFolder);
    return configs.stream().map(this::createEmulator).toList();
  }

  /**
   * The system properties keep the folder of the installation, the default emulator may have been changed since then.
   */
  private void applyInstallationFolder(@NonNull StandaloneEmulator config) {
    if (config.getId() == StandaloneEmulatorStore.DEFAULT_EMULATOR_ID && config.getInstallationDir() != null) {
      systemService.setStandaloneInstallationFolder(new File(config.getInstallationDir()));
    }
  }

  /**
   * Emulators whose folders are missing are created too, so that they can be fixed in the emulator management.
   */
  private GameEmulator createEmulator(@NonNull StandaloneEmulator config) {
    EmulatorType type = EmulatorType.VisualPinball;
    GameEmulator e = new GameEmulator();
    e.setType(type);
    e.setId(config.getId());
    e.setGameExt(type.getExtension());
    e.setEnabled(config.isEnabled());
    e.setDescription(config.getDescription() == null && config.getId() == StandaloneEmulatorStore.DEFAULT_EMULATOR_ID ? "default" : config.getDescription());

    String name = config.getName();
    if (config.getInstallationDir() != null) {
      File installDir = new File(config.getInstallationDir());
      if (name == null) {
        name = installDir.getName();
      }
      File tablesDir = config.getTablesDir() != null ? new File(config.getTablesDir()) : getDefaultTablesFolder(installDir);
      e.setInstallationDirectory(installDir.getAbsolutePath());
      e.setGamesDirectory(tablesDir.getAbsolutePath());

      File vpxExe = resolveExe(installDir, config.getExecutable(), OSUtil.isWindows());
      // a configured launcher, e.g. a wrapper script, may live outside the installation folder,
      // which must still point at VPX itself
      e.setExeName(installDir.equals(vpxExe.getParentFile()) ? vpxExe.getName() : vpxExe.getAbsolutePath());
      if (!vpxExe.exists()) {
        LOG.error("No VPX executable found in \"{}\", the tables of emulator \"{}\" can't be launched.", installDir, name);
      }
      else {
        LOG.info("Emulator \"{}\" uses VPX executable {} and tables folder {}", name, vpxExe.getAbsolutePath(), tablesDir.getAbsolutePath());
      }
    }
    else {
      LOG.error("Emulator {} has no VPX installation folder.", config.getId());
      e.setGamesDirectory(config.getTablesDir());
    }
    if (StringUtils.isEmpty(name)) {
      name = VPX_EMUNAME;
    }
    e.setSafeName(name);
    e.setName(name);
    return e;
  }

  /**
   * Initial loading of Games from filesystem discovery
   */
  @Override
  protected List<String> loadGames(GameEmulator emu) {
    List<String> filenames = new ArrayList<>();
    if (StringUtils.isEmpty(emu.getGamesDirectory())) {
      return filenames;
    }
    File vpxTableDir = new File(emu.getGamesDirectory());
    Path pTables = Path.of(emu.getGamesDirectory());
    if (vpxTableDir.exists()) {
      Iterator<File> tablesIterator = FileUtils.iterateFiles(vpxTableDir, new String[]{"vpx"}, true);
      while (tablesIterator.hasNext()) {
        File tableFile = tablesIterator.next();

        Path pfile = tableFile.toPath();
        Path pRelative = pTables.relativize(pfile);
        String gameFileName = pRelative.toString();
        filenames.add(gameFileName);
      }
    }
    return filenames;
  }

  //------------------------------------------------------------

  /**
   * Standalone mode has no database: the table data comes from the information file next to the table (see
   * {@link VpxTableInfoFile}), which is also the one the frontend of VPX 10.9 reads and edits.
   */
  @Override
  protected TableDetails getGameFromDb(int emuId, String filename) {
    TableDetails details = new TableDetails();
    details.setEmulatorId(emuId);
    details.setStatus(1);
    details.setGameFileName(filename);
    String basename = FilenameUtils.getBaseName(filename);
    details.setGameDisplayName(basename);
    details.setGameName(basename);

    File tableFile = getTableFile(emuId, filename);
    VpxTableInfoFile info = tableFile != null ? readInfo(tableFile) : null;
    if (info != null) {
      info.applyTo(details);
      details.setWebGameId(info.getVpsId());
    }
    return details;
  }

  /**
   * Writes the table data into the information file of the table. No file is created for a table that has none and
   * whose data is only the default one derived from the file name, e.g. when a table is imported.
   */
  @Override
  protected void updateGameInDb(int emuId, String filename, TableDetails details) {
    File tableFile = getTableFile(emuId, filename);
    if (tableFile == null || details == null) {
      return;
    }
    if (VpxTableInfoFile.find(tableFile) == null && !hasOwnTableData(details, FilenameUtils.getBaseName(filename))) {
      return;
    }
    try {
      GameEmulator emulator = getEmulator(emuId);
      VpxTableInfoFile.write(tableFile, emulator != null ? emulator.getGamesFolder() : null, details, details.getWebGameId());
    }
    catch (Exception e) {
      LOG.error("Failed to write the table information file of \"{}\": {}", tableFile.getAbsolutePath(), e.getMessage(), e);
    }
    finally {
      infoCache.remove(tableFile.getAbsolutePath());
    }
  }

  @Nullable
  private File getTableFile(int id) {
    GameEntry entry = getGameEntry(id);
    return entry != null ? getTableFile(entry.getEmuId(), entry.getFilename()) : null;
  }

  @Nullable
  @Override
  public String getTableInfoVpsId(int id) {
    File tableFile = getTableFile(id);
    VpxTableInfoFile info = tableFile != null ? readInfo(tableFile) : null;
    return info != null ? info.getVpsId() : null;
  }

  @Override
  public void removeTableInfoVpsId(int id) {
    File tableFile = getTableFile(id);
    if (tableFile == null) {
      return;
    }
    try {
      VpxTableInfoFile.removeVpsId(tableFile);
    }
    catch (Exception e) {
      LOG.error("Failed to remove the VPS id from the table information file of \"{}\": {}", tableFile.getAbsolutePath(), e.getMessage(), e);
    }
    finally {
      infoCache.remove(tableFile.getAbsolutePath());
    }
  }

  /**
   * @return true if the table data holds more than the defaults of {@link #getGameFromDb(int, String)}
   */
  static boolean hasOwnTableData(@NonNull TableDetails details, @NonNull String basename) {
    return (StringUtils.isNotBlank(details.getGameDisplayName()) && !details.getGameDisplayName().trim().equals(basename))
        || StringUtils.isNotBlank(details.getManufacturer())
        || StringUtils.isNotBlank(details.getAuthor())
        || StringUtils.isNotBlank(details.getIPDBNum())
        || StringUtils.isNotBlank(details.getWebGameId())
        || (details.getGameYear() != null && details.getGameYear() > 0);
  }

  @Nullable
  private File getTableFile(int emuId, String filename) {
    GameEmulator emulator = getEmulator(emuId);
    if (emulator == null || StringUtils.isEmpty(filename)) {
      return null;
    }
    return new File(emulator.getGamesDirectory(), filename);
  }

  /**
   * The information files are read for every table on each game listing, so they are cached as long as neither the
   * table folder (a new or deleted information file) nor the information file changes.
   */
  @Nullable
  private VpxTableInfoFile readInfo(@NonNull File tableFile) {
    String key = tableFile.getAbsolutePath();
    File folder = tableFile.getAbsoluteFile().getParentFile();
    long folderStamp = folder != null ? folder.lastModified() : 0;
    CachedInfo cached = infoCache.get(key);
    if (cached != null && cached.folderStamp() == folderStamp
        && (cached.infoFile() == null || cached.infoFile().lastModified() == cached.infoStamp())) {
      return cached.info();
    }

    File infoFile = VpxTableInfoFile.find(tableFile);
    VpxTableInfoFile info = infoFile != null ? VpxTableInfoFile.readInfoFile(infoFile) : null;
    infoCache.put(key, new CachedInfo(folderStamp, infoFile, infoFile != null ? infoFile.lastModified() : 0, info));
    return info;
  }

  private record CachedInfo(long folderStamp, @Nullable File infoFile, long infoStamp, @Nullable VpxTableInfoFile info) {
  }

  @Override
  protected void dropGameFromDb(int emuId, String filename) {
    // do nothing
  }

  @Override
  protected void commitDb(GameEmulator emu) {
    // do nothing
  }

  @Override
  public synchronized boolean deleteEmulator(int emulatorId) {
    if (!emulatorStore.delete(emulatorId)) {
      LOG.warn("Emulator {} can't be deleted: it is the default emulator or does not exist.", emulatorId);
      return false;
    }
    removeCachedEmulator(emulatorId);
    LOG.info("Deleted emulator {}", emulatorId);
    return true;
  }

  /**
   * Writes the emulator into the database. Only values that differ from the defaults of the installation folder
   * are stored for the tables folder and the executable, so that e.g. an updated VPX build is still detected.
   */
  @Override
  public synchronized GameEmulator saveEmulator(GameEmulator emulator) {
    if (emulator.getType() != EmulatorType.VisualPinball) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only VPX emulators are supported in Standalone mode.");
    }
    boolean isNew = emulator.getId() <= 0;
    int id = isNew ? emulatorStore.nextId() : emulator.getId();
    GameEmulator existing = getEmulator(id);
    if (!isNew && existing == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No emulator found for id " + id);
    }

    String installationDir = StringUtils.trimToNull(emulator.getInstallationDirectory());
    String tablesDir = StringUtils.trimToNull(emulator.getGamesDirectory());
    if (installationDir == null && id == StandaloneEmulatorStore.DEFAULT_EMULATOR_ID) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The default emulator needs a VPX installation folder.");
    }
    // unchanged folders are not checked: they may be on a drive that is currently not available
    checkFolder(installationDir, existing != null ? existing.getInstallationDirectory() : null);
    checkFolder(tablesDir, existing != null ? existing.getGamesDirectory() : null);

    String executable = null;
    if (installationDir != null) {
      File installFolder = new File(installationDir);
      if (tablesDir != null && new File(tablesDir).equals(getDefaultTablesFolder(installFolder))) {
        tablesDir = null;
      }
      executable = getCustomExecutable(installFolder, StringUtils.trimToNull(emulator.getExeName()));
    }

    StandaloneEmulator config = new StandaloneEmulator(id);
    config.setName(StringUtils.trimToNull(emulator.getName()));
    config.setDescription(StringUtils.trimToNull(emulator.getDescription()));
    config.setInstallationDir(installationDir);
    config.setTablesDir(tablesDir);
    config.setExecutable(executable);
    config.setEnabled(emulator.isEnabled());
    config = emulatorStore.save(config);
    applyInstallationFolder(config);

    GameEmulator saved = createEmulator(config);
    updateCachedEmulator(saved);
    LOG.info("Saved emulator {}", saved);
    return saved;
  }

  private static void checkFolder(@Nullable String folder, @Nullable String oldFolder) {
    if (folder != null && !folder.equals(oldFolder) && !new File(folder).isDirectory()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The folder \"" + folder + "\" does not exist.");
    }
  }

  /**
   * @return the executable to store, or null if it is the detected one or does not exist, e.g. because it is still the
   * one of the previous installation folder
   */
  @Nullable
  static String getCustomExecutable(@NonNull File installFolder, @Nullable String executable) {
    if (executable == null) {
      return null;
    }
    File file = new File(executable);
    if (!file.isAbsolute()) {
      file = new File(installFolder, executable);
    }
    if (!file.isFile()) {
      LOG.warn("VPX executable {} does not exist, the default one is used.", file.getAbsolutePath());
      return null;
    }
    return file.equals(resolveExe(installFolder, null, OSUtil.isWindows())) ? null : executable;
  }

  //----------------------------------

  @Override
  protected String getFrontendExe() {
    GameEmulator emulator = getEmulator(StandaloneEmulatorStore.DEFAULT_EMULATOR_ID);
    String name = emulator != null ? getExeFileName(emulator) : null;
    return name != null ? name : "VPinballX";
  }

  /**
   * There is no frontend, any of the VPX installations may be running.
   */
  @Override
  protected boolean isFrontendCommand(String command) {
    return getEmulators().stream().map(StandaloneConnector::getExeFileName).anyMatch(name -> name != null && command.contains(name));
  }

  @Nullable
  private static String getExeFileName(@NonNull GameEmulator emulator) {
    return StringUtils.isBlank(emulator.getExeName()) ? null : new File(emulator.getExeName()).getName();
  }
}
