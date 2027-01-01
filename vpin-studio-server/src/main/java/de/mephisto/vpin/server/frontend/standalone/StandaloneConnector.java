package de.mephisto.vpin.server.frontend.standalone;

import com.google.gson.JsonObject;
import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.frontend.*;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.restclient.tagging.TaggingUtil;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.validation.BackglassValidationCode;
import de.mephisto.vpin.restclient.validation.GameValidationCode;
import de.mephisto.vpin.server.frontend.BaseConnector;
import de.mephisto.vpin.server.frontend.GameEntry;
import de.mephisto.vpin.server.frontend.popper.pupgames.PUPGameImporter;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.mame.MameService;
import de.mephisto.vpin.server.playlists.Playlist;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.FilenameUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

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

  @Autowired
  private MameService mameService;

  @Autowired
  private StandalonePlaylistRepository playlistRepository;

  /** The values offered in the table data dialog, null if they have to be collected again */
  @Nullable
  private volatile FieldLookups fieldLookups;

  /** The information files of the tables by the path of their table file, see {@link #readInfo(File)} */
  private final Map<String, CachedInfo> infoCache = new ConcurrentHashMap<>();

  /** VPX 10.8.1+ may only ship the BGFX or GL build, e.g. "Visual Pinball X 10.8.1" contains just VPinballX_BGFX64.exe */
  static final String[] WINDOWS_EXES = SystemInfo.VPX_EXES;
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
    // media is read from and written to the medias folder of each table, see StandaloneMediaAccessStrategy. Playfield,
    // backglass and wheel are validated, but only for VPX 10.9 tables, see GameValidationService
    frontend.setSupportedScreens(StandaloneMediaAccessStrategy.getSupportedScreens());

    frontend.setIgnoredValidations(Arrays.asList(
        GameValidationCode.CODE_NO_AUDIO,
        GameValidationCode.CODE_NO_AUDIO_LAUNCH,
        GameValidationCode.CODE_NO_APRON,
        GameValidationCode.CODE_NO_INFO,
        GameValidationCode.CODE_NO_HELP,
        GameValidationCode.CODE_NO_TOPPER,
        GameValidationCode.CODE_NO_DMD,
        GameValidationCode.CODE_NO_LOADING,
        GameValidationCode.CODE_NO_OTHER2,
        GameValidationCode.CODE_NO_LOGO,
        // the start mode belongs to the B2S server, the preference is hidden in Standalone mode
        BackglassValidationCode.CODE_NOT_RUN_AS_EXE
    ));

    frontend.setFieldLookups(getFieldLookups());
    return frontend;
  }

  /**
   * There are no configured values in Standalone mode, the ones used by the tables are offered.
   */
  @NonNull
  private FieldLookups getFieldLookups() {
    FieldLookups lookups = fieldLookups;
    if (lookups == null) {
      Set<String> types = new TreeSet<>(List.of("EM", "PM", "SS"));
      Set<String> themes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
      Set<String> categories = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
      Set<String> manufacturers = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
      for (GameEntry entry : getAllEntries()) {
        TableDetails details = getGameFromDb(entry);
        addIfNotBlank(types, details.getGameType());
        addIfNotBlank(themes, details.getGameTheme());
        addIfNotBlank(categories, details.getCategory());
        addIfNotBlank(manufacturers, details.getManufacturer());
      }
      lookups = new FieldLookups();
      lookups.getGameType().addAll(types);
      lookups.getGameTheme().addAll(themes);
      lookups.getCategory().addAll(categories);
      lookups.getManufacturer().addAll(manufacturers);
      fieldLookups = lookups;
    }
    return lookups;
  }

  private static void addIfNotBlank(@NonNull Set<String> values, @Nullable String value) {
    if (StringUtils.isNotBlank(value)) {
      values.add(value.trim());
    }
  }

  @NonNull
  private List<GameEntry> getAllEntries() {
    List<GameEntry> entries = new ArrayList<>();
    for (GameEmulator emulator : getEmulators()) {
      entries.addAll(getGameEntries(emulator.getId()));
    }
    return entries;
  }

  @Override
  public void reloadCache() {
    super.reloadCache();
    fieldLookups = null;
  }

  /**
   * The entries have the table data, the statistics and the playlist assignments: they are kept if no table of the
   * emulator has been found at all, e.g. because the drive of the tables folder is not available.
   */
  @Override
  protected boolean isOrphaned(@NonNull GameEntry entry) {
    return getEmulator(entry.getEmuId()) == null || !getGameEntries(entry.getEmuId()).isEmpty();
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
    EmulatorType type = config.getType();
    GameEmulator e = new GameEmulator();
    e.setType(type);
    e.setId(config.getId());
    e.setGameExt(StandaloneEmulatorLayout.getGameExtension(type));
    e.setEnabled(config.isEnabled());
    e.setDescription(config.getDescription() == null && config.getId() == StandaloneEmulatorStore.DEFAULT_EMULATOR_ID ? "default" : config.getDescription());

    String name = config.getName();
    if (config.getInstallationDir() != null) {
      File installDir = new File(config.getInstallationDir());
      if (name == null) {
        name = installDir.getName();
      }
      File tablesDir = config.getTablesDir() != null ? new File(config.getTablesDir()) : StandaloneEmulatorLayout.getDefaultTablesFolder(type, installDir);
      e.setInstallationDirectory(installDir.getAbsolutePath());
      e.setGamesDirectory(tablesDir.getAbsolutePath());

      File exe = StandaloneEmulatorLayout.resolveExe(type, installDir, config.getExecutable(), OSUtil.isWindows());
      if (exe == null) {
        LOG.info("Emulator \"{}\" ({}) uses tables folder {}", name, type, tablesDir.getAbsolutePath());
      }
      else {
        // a configured launcher, e.g. a wrapper script, may live outside the installation folder,
        // which must still point at the emulator itself
        e.setExeName(getExeName(installDir, exe));
        if (!exe.exists()) {
          LOG.error("No {} executable found in \"{}\", the tables of emulator \"{}\" can't be launched.", type, installDir, name);
        }
        else {
          LOG.info("Emulator \"{}\" ({}) uses executable {} and tables folder {}", name, type, exe.getAbsolutePath(), tablesDir.getAbsolutePath());
        }
      }
    }
    else {
      LOG.error("Emulator {} has no installation folder.", config.getId());
      e.setGamesDirectory(config.getTablesDir());
    }
    if (StringUtils.isEmpty(name)) {
      name = type == EmulatorType.VisualPinball ? VPX_EMUNAME : type.folderName();
    }
    e.setSafeName(name);
    e.setName(name);
    return e;
  }

  /**
   * @return the path relative to the installation folder, e.g. "BAM\\FPLoader.exe", or the absolute one outside of it
   */
  @NonNull
  private static String getExeName(@NonNull File installDir, @NonNull File exe) {
    return exe.toPath().startsWith(installDir.toPath()) ? installDir.toPath().relativize(exe.toPath()).toString() : exe.getAbsolutePath();
  }

  /**
   * Initial loading of Games from filesystem discovery. Pinball FX, Pinball M and Zaccaria have no table files that can be
   * discovered: their tables are the ones of the bundled lists, which are imported with the other frontends, too.
   */
  @Override
  protected List<String> loadGames(GameEmulator emu) {
    if (emu.isPupGameImportSupported()) {
      return !emu.isValid() ? new ArrayList<>()
          : new ArrayList<>(PUPGameImporter.read(emu.getType(), emu.getId()).stream().map(TableDetails::getGameFileName).distinct().toList());
    }
    if (StringUtils.isEmpty(emu.getGamesDirectory())) {
      return new ArrayList<>();
    }
    return new ArrayList<>(StandaloneEmulatorLayout.findTableFiles(emu.getType(), new File(emu.getGamesDirectory())));
  }

  //------------------------------------------------------------

  @Override
  protected TableDetails getGameFromDb(@NonNull GameEntry entry) {
    TableDetails details = super.getGameFromDb(entry);
    StandaloneTableData data = StandaloneTableData.read(entry);
    if (data != null) {
      data.applyTo(details);
    }
    return details;
  }

  @Override
  protected void updateGameInDb(@NonNull GameEntry entry, TableDetails details) {
    super.updateGameInDb(entry, details);
    if (details != null) {
      saveTableData(entry, details);
    }
  }

  /**
   * @return null for the default name, so that corrections of the bundled lists and MAME names are still applied, and for
   * the Zen tables, whose display name is used as their ROM name
   */
  @Nullable
  private String getCustomDisplayName(@NonNull GameEntry entry, @Nullable String name) {
    GameEmulator emulator = getEmulator(entry.getEmuId());
    String customName = StringUtils.trimToNull(name);
    if (customName == null || (emulator != null && emulator.isZenEmulator())
        || customName.equals(super.getGameFromDb(entry).getGameDisplayName())) {
      return null;
    }
    return customName;
  }

  private synchronized void saveTableData(@NonNull GameEntry entry, @NonNull TableDetails details) {
    StandaloneTableData data = StandaloneTableData.of(details, getTableFile(entry.getEmuId(), entry.getFilename()) != null);
    data.setGameDisplayName(getCustomDisplayName(entry, data.getGameDisplayName()));
    String json = data.toJson();
    if (!Objects.equals(json, entry.getTableData())) {
      entry.setTableData(json);
      gameEntryRepository.save(entry);
    }
    fieldLookups = null;
  }

  /**
   * The table data that has a field in the information file comes from the information file next to the table (see
   * {@link VpxTableInfoFile}), which is also the one the frontend of VPX 10.9 reads and edits.
   */
  @Override
  protected TableDetails getGameFromDb(int emuId, String filename) {
    GameEmulator emulator = getEmulator(emuId);
    if (emulator != null && emulator.isPupGameImportSupported()) {
      TableDetails listed = getListedTable(emulator, filename);
      if (listed != null) {
        return listed;
      }
    }

    TableDetails details = new TableDetails();
    details.setEmulatorId(emuId);
    details.setStatus(1);
    details.setGameFileName(filename);
    String basename = FilenameUtils.getBaseName(filename);
    details.setGameDisplayName(basename);
    details.setGameName(basename);
    if (emulator != null && emulator.isMameEmulator()) {
      details.setRomName(basename);
      details.setGameDisplayName(StringUtils.defaultIfEmpty(mameService.resolveMAMENameFor(basename), basename));
    }

    File tableFile = getTableFile(emuId, filename);
    VpxTableInfoFile info = tableFile != null ? readInfo(tableFile) : null;
    if (info != null) {
      info.applyTo(details);
      details.setWebGameId(info.getVpsId());
      details.setTags(info.getTags().isEmpty() ? null : TaggingUtil.join(info.getTags()));
      details.setGameRating(toStars(info.getRating()));
    }
    return details;
  }

  /**
   * @return a copy of the entry of the bundled table list, the list is shared by all emulators of the type
   */
  @Nullable
  private static TableDetails getListedTable(@NonNull GameEmulator emulator, String filename) {
    for (TableDetails entry : PUPGameImporter.read(emulator.getType(), emulator.getId())) {
      if (entry.getGameFileName().equalsIgnoreCase(filename)) {
        TableDetails details = new TableDetails();
        BeanUtils.copyProperties(entry, details);
        details.setEmulatorId(emulator.getId());
        details.setStatus(1);
        // the lists have the id of the VPS table in this field
        details.setWebGameId(StringUtils.trimToNull(entry.getCustom3()));
        return details;
      }
    }
    return null;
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
      VpxTableInfoFile info = VpxTableInfoFile.read(tableFile);
      Integer rating = toInfoRating(details.getGameRating(), info != null ? info.getRating() : 0);
      writeInfo(emuId, tableFile, details, null, new VpxTableInfoFile.UserData(TaggingUtil.getTags(details.getTags()), rating, null));
    }
    catch (Exception e) {
      LOG.error("Failed to write the table information file of \"{}\": {}", tableFile.getAbsolutePath(), e.getMessage(), e);
    }
  }

  /**
   * @param vpsVersionId see {@link VpxTableInfoFile#write(File, File, TableDetails, String, String, VpxTableInfoFile.UserData)}
   */
  private void writeInfo(int emuId, @NonNull File tableFile, @NonNull TableDetails details, @Nullable String vpsVersionId,
                         VpxTableInfoFile.@Nullable UserData userData) throws Exception {
    try {
      GameEmulator emulator = getEmulator(emuId);
      VpxTableInfoFile.write(tableFile, emulator != null ? emulator.getGamesFolder() : null, details, details.getWebGameId(), vpsVersionId, userData);
    }
    finally {
      infoCache.remove(tableFile.getAbsolutePath());
    }
  }

  /**
   * @param infoRating the rating of the information file, 0 to 10
   * @return the 0 to 5 stars of the Studio
   */
  static int toStars(int infoRating) {
    return (infoRating + 1) / 2;
  }

  /**
   * @return the rating to write into the information file, null to keep the existing one: an odd rating given in VPX must
   * not be changed when the stars are the same
   */
  @Nullable
  public static Integer toInfoRating(@Nullable Integer stars, int infoRating) {
    if (stars == null || stars == toStars(infoRating)) {
      return null;
    }
    return Math.clamp(stars, 0, 5) * 2;
  }

  /**
   * The table details of a new table have no tags yet: the ones of its information file must not be removed.
   */
  @Override
  public int importGame(@NonNull TableDetails tableDetails) {
    File tableFile = getTableFile(tableDetails.getEmulatorId(), tableDetails.getGameFileName());
    VpxTableInfoFile info = tableFile != null ? VpxTableInfoFile.read(tableFile) : null;
    if (info != null && !info.getTags().isEmpty()) {
      List<String> tags = TaggingUtil.getTags(tableDetails.getTags());
      tags.addAll(info.getTags());
      tableDetails.setTags(TaggingUtil.join(tags));
    }
    int id = super.importGame(tableDetails);
    GameEntry entry = getGameEntry(id);
    if (entry != null) {
      saveTableData(entry, tableDetails);
    }
    return id;
  }

  @Nullable
  private File getTableFile(int id) {
    GameEntry entry = getGameEntry(id);
    return entry != null ? getTableFile(entry.getEmuId(), entry.getFilename()) : null;
  }

  @Nullable
  @Override
  public String getTableInfoVpsId(int id) {
    GameEntry entry = getGameEntry(id);
    GameEmulator emulator = entry != null ? getEmulator(entry.getEmuId()) : null;
    if (emulator != null && emulator.isPupGameImportSupported()) {
      TableDetails listed = getListedTable(emulator, entry.getFilename());
      return listed != null ? listed.getWebGameId() : null;
    }
    File tableFile = getTableFile(id);
    VpxTableInfoFile info = tableFile != null ? readInfo(tableFile) : null;
    return info != null ? info.getVpsId() : null;
  }

  @Nullable
  @Override
  public String getTableInfoVpsVersionId(int id) {
    File tableFile = getTableFile(id);
    VpxTableInfoFile info = tableFile != null ? readInfo(tableFile) : null;
    return info != null && info.getVpsVersionId() != null && !VpxTableInfoFile.isShared(tableFile) ? info.getVpsVersionId() : null;
  }

  /**
   * The table details only have the id of the VPS table, so the version is written separately.
   */
  @Override
  public void vpsLink(int gameId, String extTableId, String extTableVersionId) {
    super.vpsLink(gameId, extTableId, extTableVersionId);

    GameEntry entry = getGameEntry(gameId);
    File tableFile = getTableFile(gameId);
    if (entry == null || tableFile == null || StringUtils.isEmpty(extTableId)) {
      return;
    }
    try {
      TableDetails details = getGameFromDb(entry.getEmuId(), entry.getFilename());
      writeInfo(entry.getEmuId(), tableFile, details, StringUtils.defaultString(extTableVersionId), null);
    }
    catch (Exception e) {
      LOG.error("Failed to write the VPS version into the table information file of \"{}\": {}", tableFile.getAbsolutePath(), e.getMessage(), e);
    }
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
        || StringUtils.isNotBlank(details.getTags())
        || (details.getGameRating() != null && details.getGameRating() > 0)
        || (details.getGameYear() != null && details.getGameYear() > 0);
  }

  /**
   * @return the table file an information file can be stored for, null for the types without table files and for MAME,
   * whose ROMs folder is left alone
   */
  @Nullable
  private File getTableFile(int emuId, String filename) {
    GameEmulator emulator = getEmulator(emuId);
    if (emulator == null || StringUtils.isEmpty(filename) || StringUtils.isEmpty(emulator.getGamesDirectory())
        || !(emulator.isVpxEmulator() || emulator.isFpEmulator())) {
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

  //------------------------------------------------ favorites

  /**
   * The favorites are stored in the information files, where the frontend of VPX 10.9 changes them too.
   */
  @Override
  public Set<Integer> loadFavorites() {
    Set<Integer> favorites = new HashSet<>();
    for (GameEmulator emulator : getEmulators()) {
      for (GameEntry entry : List.copyOf(getGameEntries(emulator.getId()))) {
        File tableFile = getTableFile(entry.getEmuId(), entry.getFilename());
        VpxTableInfoFile info = tableFile != null ? readInfo(tableFile) : null;
        if (info != null && info.isFavorite()) {
          favorites.add(entry.getId());
        }
      }
    }
    return favorites;
  }

  @Override
  protected void saveFavorite(int gameId, boolean favorite) {
    GameEntry entry = getGameEntry(gameId);
    File tableFile = getTableFile(gameId);
    if (entry == null || tableFile == null || (!favorite && VpxTableInfoFile.find(tableFile) == null)) {
      return;
    }
    try {
      TableDetails details = getGameFromDb(entry.getEmuId(), entry.getFilename());
      writeInfo(entry.getEmuId(), tableFile, details, null, new VpxTableInfoFile.UserData(null, null, favorite));
    }
    catch (Exception e) {
      LOG.error("Failed to save the favorite flag of \"{}\": {}", tableFile.getAbsolutePath(), e.getMessage(), e);
    }
  }

  @Override
  public void addToPlaylist(int playlistId, int gameId, int favMode) {
    if (playlistId < 0 && getTableFile(gameId) == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only VPX and Future Pinball tables can be favorites in Standalone mode.");
    }
    super.addToPlaylist(playlistId, gameId, favMode);
  }

  /**
   * Without the "Just Added" playlist: the date a table has been added is not known here.
   */
  @Override
  public List<Playlist> getPlaylists() {
    reloadFavorites();
    return super.getPlaylists().stream().filter(p -> p.getId() != PlaylistRepresentation.PLAYLIST_JUSTADDED_ID).toList();
  }

  @NonNull
  @Override
  public Playlist getPlaylist(int id) {
    reloadFavorites();
    return super.getPlaylist(id);
  }

  //------------------------------------------------ playlists

  @Override
  protected List<Playlist> loadPlayLists() {
    List<Playlist> result = new ArrayList<>();
    for (StandalonePlaylist stored : playlistRepository.findAll()) {
      Playlist playlist = new Playlist();
      playlist.setId(stored.getId());
      playlist.setName(stored.getName());
      playlist.setMediaName(stored.getMediaName());
      playlist.setEmulatorId(stored.getEmulatorId());
      if (stored.getMenuColor() != null) {
        playlist.setMenuColor(stored.getMenuColor());
      }
      getGameIds(stored).stream().filter(id -> getGameEntry(id) != null).forEach(id -> playlist.getGames().add(toPlaylistGame(id)));
      result.add(playlist);
    }
    return result;
  }

  @NonNull
  private static List<Integer> getGameIds(@NonNull StandalonePlaylist playlist) {
    return Arrays.stream(StringUtils.split(StringUtils.defaultString(playlist.getGameIds()), ',')).map(Integer::valueOf).toList();
  }

  /**
   * The id of a table is derived from its file name: without this, a table that is imported again would have the
   * playlists and the table data of the deleted one.
   */
  @Override
  public boolean deleteGame(int gameId) {
    deleteFromPlaylists(gameId);
    boolean deleted = super.deleteGame(gameId);
    if (deleted) {
      gameEntryRepository.deleteById(gameId);
      fieldLookups = null;
    }
    return deleted;
  }

  @Override
  protected void savePlaylistGame(int gameId, Playlist playlist) {
    savePlaylistConf(playlist);
  }

  @Override
  protected void savePlaylistConf(Playlist playlist) {
    StandalonePlaylist stored = new StandalonePlaylist();
    stored.setId(playlist.getId());
    stored.setName(playlist.getName());
    stored.setMediaName(playlist.getMediaName());
    stored.setEmulatorId(playlist.getEmulatorId());
    stored.setMenuColor(playlist.getMenuColor());
    Set<Integer> gameIds = playlist.getGames().stream().map(PlaylistGame::getId).collect(Collectors.toCollection(LinkedHashSet::new));
    // the tables that are currently not available, e.g. because of a missing drive, are not part of the loaded playlist
    playlistRepository.findById(playlist.getId()).map(StandaloneConnector::getGameIds).orElse(List.of()).stream()
        .filter(id -> getGameEntry(id) == null && gameEntryRepository.existsById(id)).forEach(gameIds::add);
    stored.setGameIds(gameIds.stream().map(String::valueOf).collect(Collectors.joining(",")));
    playlistRepository.save(stored);
  }

  @Override
  protected void deletePlaylistConf(Playlist playlist) {
    playlistRepository.deleteById(playlist.getId());
  }

  /**
   * The other frontends without own colors store them in a file, here they are already loaded.
   */
  @Override
  protected JsonObject getPlaylistConf(Playlist playlist) {
    return new JsonObject();
  }

  //------------------------------------------------ statistics

  /**
   * The counters of VPX 10.9 in the information file.
   */
  record InfoCounters(int plays, int seconds) {
  }

  /**
   * @return the counters of VPX, 0 if there is no information file, or null if the file can't be read
   */
  @Nullable
  InfoCounters getInfoCounters(int gameId) {
    File tableFile = getTableFile(gameId);
    VpxTableInfoFile info = tableFile != null ? readInfo(tableFile) : null;
    if (info != null) {
      return new InfoCounters(info.getRunCount(), info.getRunTime());
    }
    return tableFile != null && VpxTableInfoFile.find(tableFile) != null ? null : new InfoCounters(0, 0);
  }

  /**
   * The statistics are the plays counted by the Studio (see {@link StandaloneStatisticsService}) plus the ones counted by
   * VPX 10.9 since then. VPX only counts for tables that have an information file.
   */
  @Override
  protected List<TableAlxEntry> loadStats() {
    List<TableAlxEntry> stats = new ArrayList<>();
    for (GameEmulator emulator : getEmulators()) {
      for (GameEntry entry : List.copyOf(getGameEntries(emulator.getId()))) {
        TableAlxEntry stat = getGameStat(entry.getId());
        if (stat != null) {
          stats.add(stat);
        }
      }
    }
    return stats;
  }

  @Nullable
  @Override
  protected TableAlxEntry getGameStat(int gameId) {
    GameEntry entry = getGameEntry(gameId);
    if (entry == null) {
      return null;
    }
    File tableFile = getTableFile(gameId);
    VpxTableInfoFile info = tableFile != null ? readInfo(tableFile) : null;
    int plays = valueOf(entry.getPlays());
    int seconds = valueOf(entry.getPlayedSeconds());
    long lastPlayed = entry.getLastPlayed() != null ? entry.getLastPlayed() : 0;
    if (info != null) {
      plays += Math.max(0, info.getRunCount() - valueOf(entry.getInfoPlays()));
      seconds += Math.max(0, info.getRunTime() - valueOf(entry.getInfoSeconds()));
      lastPlayed = Math.max(lastPlayed, info.getLastRun() != null ? info.getLastRun().toEpochMilli() : 0);
    }
    if (plays == 0 && seconds == 0 && lastPlayed == 0) {
      return null;
    }

    TableAlxEntry stat = new TableAlxEntry();
    stat.setGameId(gameId);
    stat.setUniqueId(gameId);
    stat.setDisplayName(getGameFromDb(entry).getGameDisplayName());
    stat.setNumberOfPlays(plays);
    stat.setTimePlayedSecs(seconds);
    if (lastPlayed > 0) {
      stat.setLastPlayed(OffsetDateTime.ofInstant(Instant.ofEpochMilli(lastPlayed), ZoneId.systemDefault()));
    }
    return stat;
  }

  private static int valueOf(@Nullable Integer value) {
    return value != null ? value : 0;
  }

  @Override
  public TableDetails getTableDetails(int id) {
    TableDetails details = super.getTableDetails(id);
    TableAlxEntry stat = details != null ? getGameStat(id) : null;
    if (stat != null) {
      details.setNumberPlays(stat.getNumberOfPlays());
      details.setLastPlayed(stat.getLastPlayed());
    }
    return details;
  }

  /**
   * An information file that has been deleted and created again starts with 0: without this, VPX would have to reach the
   * old values first until its plays are added again. To be called before a table is launched.
   */
  synchronized void resetOutdatedInfoCounters(int gameId) {
    GameEntry entry = getGameEntry(gameId);
    InfoCounters counters = getInfoCounters(gameId);
    if (entry != null && counters != null
        && (counters.plays() < valueOf(entry.getInfoPlays()) || counters.seconds() < valueOf(entry.getInfoSeconds()))) {
      entry.setInfoPlays(Math.min(counters.plays(), valueOf(entry.getInfoPlays())));
      entry.setInfoSeconds(Math.min(counters.seconds(), valueOf(entry.getInfoSeconds())));
      gameEntryRepository.save(entry);
    }
  }

  /**
   * Adds a game that has not (or not completely) been counted by VPX.
   */
  synchronized void addPlay(int gameId, int plays, int seconds, @NonNull Instant started) {
    GameEntry entry = getGameEntry(gameId);
    if (entry != null) {
      entry.setPlays(valueOf(entry.getPlays()) + plays);
      entry.setPlayedSeconds(valueOf(entry.getPlayedSeconds()) + seconds);
      entry.setLastPlayed(Math.max(started.toEpochMilli(), entry.getLastPlayed() != null ? entry.getLastPlayed() : 0));
      gameEntryRepository.save(entry);
    }
  }

  @Override
  public synchronized boolean updateNumberOfPlaysForGame(int gameId, long value) {
    GameEntry entry = getGameEntry(gameId);
    if (entry == null) {
      return false;
    }
    InfoCounters counters = getInfoCounters(gameId);
    entry.setPlays((int) value);
    entry.setInfoPlays(counters != null ? Integer.valueOf(counters.plays()) : entry.getInfoPlays());
    gameEntryRepository.save(entry);
    return super.updateNumberOfPlaysForGame(gameId, value);
  }

  @Override
  public synchronized boolean updateSecondsPlayedForGame(int gameId, long seconds) {
    GameEntry entry = getGameEntry(gameId);
    if (entry == null) {
      return false;
    }
    InfoCounters counters = getInfoCounters(gameId);
    entry.setPlayedSeconds((int) seconds);
    entry.setInfoSeconds(counters != null ? Integer.valueOf(counters.seconds()) : entry.getInfoSeconds());
    gameEntryRepository.save(entry);
    return super.updateSecondsPlayedForGame(gameId, seconds);
  }

  @Override
  public void copyStats(int sourceGameId, int targetGameId) {
    TableAlxEntry stat = getGameStat(sourceGameId);
    if (stat != null) {
      restoreStats(targetGameId, stat.getNumberOfPlays(), stat.getLastPlayed());
      updateSecondsPlayedForGame(targetGameId, stat.getTimePlayedSecs());
    }
  }

  /**
   * The copied .info file of the target already has the values of the source.
   */
  @Override
  protected int mergeStat(int source, int target) {
    return Math.max(source, target);
  }

  @Override
  protected synchronized boolean writeStats(@NonNull TableAlxEntry stat) {
    if (getGameEntry(stat.getGameId()) == null) {
      return false;
    }
    restoreStats(stat.getGameId(), stat.getNumberOfPlays(), stat.getLastPlayed());
    return updateSecondsPlayedForGame(stat.getGameId(), stat.getTimePlayedSecs());
  }

  @Override
  public synchronized void restoreStats(int gameId, @Nullable Integer numberPlays, @Nullable OffsetDateTime lastPlayed) {
    GameEntry entry = getGameEntry(gameId);
    if (entry == null || (numberPlays == null && lastPlayed == null)) {
      return;
    }
    if (lastPlayed != null) {
      entry.setLastPlayed(lastPlayed.toInstant().toEpochMilli());
    }
    updateNumberOfPlaysForGame(gameId, valueOf(numberPlays));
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
    reloadPlaylists();
    LOG.info("Deleted emulator {}", emulatorId);
    return true;
  }

  /**
   * Writes the emulator into the database. Only values that differ from the defaults of the installation folder
   * are stored for the tables folder and the executable, so that e.g. an updated VPX build is still detected.
   */
  @Override
  public synchronized GameEmulator saveEmulator(GameEmulator emulator) {
    boolean isNew = emulator.getId() <= 0;
    int id = isNew ? emulatorStore.nextId() : emulator.getId();
    GameEmulator existing = getEmulator(id);
    if (!isNew && existing == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No emulator found for id " + id);
    }
    // the type of an emulator can't be changed, its tables would be other ones
    EmulatorType type = existing != null ? existing.getType() : emulator.getType();
    if (type == null || (id == StandaloneEmulatorStore.DEFAULT_EMULATOR_ID && type != EmulatorType.VisualPinball)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid emulator type: " + type);
    }
    if (type != EmulatorType.VisualPinball && !OSUtil.isWindows()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The emulator type " + type + " is only supported on Windows.");
    }

    String installationDir = StringUtils.trimToNull(emulator.getInstallationDirectory());
    String tablesDir = StringUtils.trimToNull(emulator.getGamesDirectory());
    if (installationDir == null && id == StandaloneEmulatorStore.DEFAULT_EMULATOR_ID) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The default emulator needs a VPX installation folder.");
    }
    // unchanged folders are not checked: they may be on a drive that is currently not available
    checkFolder(installationDir, existing != null ? existing.getInstallationDirectory() : null);

    String executable = null;
    if (installationDir != null) {
      File installFolder = new File(installationDir);
      if (tablesDir != null && new File(tablesDir).equals(StandaloneEmulatorLayout.getDefaultTablesFolder(type, installFolder))) {
        tablesDir = null;
      }
      executable = getCustomExecutable(type, installFolder, StringUtils.trimToNull(emulator.getExeName()));
    }
    checkFolder(tablesDir, existing != null ? existing.getGamesDirectory() : null);

    StandaloneEmulator config = new StandaloneEmulator(id);
    config.setType(type);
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
    reloadPlaylists();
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
  static String getCustomExecutable(@NonNull EmulatorType type, @NonNull File installFolder, @Nullable String executable) {
    if (executable == null || !StandaloneEmulatorLayout.isExecutableSupported(type)) {
      return null;
    }
    File file = new File(executable);
    if (!file.isAbsolute()) {
      file = new File(installFolder, executable);
    }
    if (!file.isFile()) {
      LOG.warn("Executable {} does not exist, the default one is used.", file.getAbsolutePath());
      return null;
    }
    return file.equals(StandaloneEmulatorLayout.resolveExe(type, installFolder, null, OSUtil.isWindows())) ? null : executable;
  }

  //----------------------------------

  @Override
  protected String getFrontendExe() {
    GameEmulator emulator = getEmulator(StandaloneEmulatorStore.DEFAULT_EMULATOR_ID);
    String name = emulator != null ? getExeFileName(emulator) : null;
    return name != null ? name : "VPinballX";
  }

  /**
   * There is no frontend that could be started again, only the emulators are terminated.
   */
  @Override
  public boolean restartFrontend() {
    return killFrontend();
  }

  /**
   * There is no frontend, any of the emulators may be running.
   */
  @Override
  protected boolean isFrontendCommand(String command) {
    return getEmulators().stream().anyMatch(emulator -> {
      String name = getExeFileName(emulator);
      return (name != null && command.contains(name))
          // started by the BAM loader
          || (emulator.isFpEmulator() && command.contains(StandaloneEmulatorLayout.FP_EXE));
    });
  }

  @Nullable
  private static String getExeFileName(@NonNull GameEmulator emulator) {
    if (emulator.isMameEmulator()) {
      return StandaloneEmulatorLayout.MAME_EXE;
    }
    return StringUtils.isBlank(emulator.getExeName()) ? null : new File(emulator.getExeName()).getName();
  }
}
