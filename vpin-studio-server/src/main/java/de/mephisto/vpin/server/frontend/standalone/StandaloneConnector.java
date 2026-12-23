package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.frontend.*;
import de.mephisto.vpin.restclient.util.OSUtil;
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
import org.springframework.stereotype.Service;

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

  /**
   * The default emulator id for VPX
   */
  private static final int VPX_EMUID = 1;

  private static final String VPX_EMUNAME = "Visual Pinball";

  @Autowired
  private SystemService systemService;

  /** The information files of the tables by the path of their table file, see {@link #readInfo(File)} */
  private final Map<String, CachedInfo> infoCache = new ConcurrentHashMap<>();

  /** The resolved execution file, cannot be null but can be dummy ! */
  private File vpxExe;

  /** VPX 10.8.1+ may only ship the BGFX or GL build, e.g. "Visual Pinball X 10.8.1" contains just VPinballX_BGFX64.exe */
  static final String[] WINDOWS_EXES = {"VPinballX64.exe", "VPinballX_BGFX64.exe", "VPinballX_GL64.exe",
      "VPinballX.exe", "VPinballX_BGFX.exe", "VPinballX_GL.exe", "VPinball995.exe"};
  /** Names of the standalone builds, BGFX first as it is the default renderer since 10.8.1 */
  private static final String[] STANDALONE_EXES = {"VPinballX_BGFX", "VPinballX_GL", "VPinballX"};

  @Override
  public void initializeConnector() {
    super.setMediaAccessStrategy(new StandaloneMediaAccessStrategy());
    File installFolder = getInstallationFolder();
    vpxExe = resolveExe(installFolder, systemService.getStandaloneExecutable(), OSUtil.isWindows());
    if (!vpxExe.exists()) {
      LOG.error("Cannot find a valid standard executable in {}, tables cannot be properly launched !", installFolder);
    }
    else {
      LOG.info("Using VPX executable {}", vpxExe.getAbsolutePath());
    }
  }

  /**
   * @param configured the value of visualPinball.executable, absolute or relative to the installation folder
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

  @NonNull
  public File getTablesFolder() {
    File tablesFolder = systemService.getStandaloneTablesFolder();
    if (tablesFolder == null) {
      tablesFolder = new File(getInstallationFolder(), "Tables");
      File lowerCase = new File(getInstallationFolder(), "tables");
      if (!tablesFolder.exists() && lowerCase.exists()) {
        tablesFolder = lowerCase;
      }
    }
    return tablesFolder;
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
        GameValidationCode.CODE_NO_WHEEL_IMAGE
    ));

    return frontend;
  }

  //------------------------------------------------------
  @Override
  protected List<GameEmulator> loadEmulators() {
    List<GameEmulator> emulators = new ArrayList<>();
    // so far only VPX is supported in standalone mode
    File vpxInstallDir = getInstallationFolder();
    File vpxTableDir = getTablesFolder();
    if (vpxInstallDir != null && vpxInstallDir.exists() && vpxTableDir != null && vpxTableDir.exists()) {
      LOG.info("VPX tables folder detected in {}", vpxTableDir.getAbsolutePath());
      String emuName = vpxInstallDir.getName();
      GameEmulator vpxemu = createEmulator(vpxInstallDir, vpxTableDir, VPX_EMUID, emuName);
      vpxemu.setDescription("default");
      emulators.add(vpxemu);
    }
    else {
      LOG.error("No VPX installation found in folder \"{}\"", vpxInstallDir);
    }
    return emulators;
  }

  private GameEmulator createEmulator(File installDir, File tablesDir, int emuId, String emuname) {
    EmulatorType type = EmulatorType.VisualPinball;
    GameEmulator e = new GameEmulator();
    e.setType(type);
    e.setId(emuId);
    e.setSafeName(emuname);
    e.setName(emuname);
    e.setGamesDirectory(tablesDir.getAbsolutePath());
    // a configured launcher, e.g. a wrapper script, may live outside the installation folder,
    // which must still point at VPX itself
    if (vpxExe.getParentFile().equals(installDir)) {
      e.setInstallationDirectory(vpxExe.getParentFile().getAbsolutePath());
      e.setExeName(vpxExe.getName());
    }
    else {
      e.setInstallationDirectory(installDir.getAbsolutePath());
      e.setExeName(vpxExe.getAbsolutePath());
    }
    e.setGameExt(type.getExtension());
    e.setEnabled(true);
    return e;
  }

  /**
   * Initial loading of Games from filesystem discovery
   */
  @Override
  protected List<String> loadGames(GameEmulator emu) {
    List<String> filenames = new ArrayList<>();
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
  public boolean deleteEmulator(int emulatorId) {
    return false;
  }

  @Override
  public GameEmulator saveEmulator(GameEmulator emulator) {
    return null;
  }

  //----------------------------------

  @Override
  protected String getFrontendExe() {
    return vpxExe.getName();
  }
}
