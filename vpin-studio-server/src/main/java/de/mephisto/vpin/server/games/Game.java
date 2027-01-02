package de.mephisto.vpin.server.games;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.connectors.vps.model.VPSChanges;
import de.mephisto.vpin.restclient.altcolor.AltColorTypes;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.dmd.DMDPackageTypes;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.vpx.VideoDisplays;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import de.mephisto.vpin.server.vr.VRTableIniSwapper;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class Game {

  private String rom;
  private String romAlias;
  private String scannedRom;
  private String scannedAltRom;

  private String gameDisplayName;
  private String gameFileName;
  private String gameName;
  private String tableName;
  private String version;
  private String mediaSearch;
  private boolean disabled;
  private boolean updateAvailable;
  private OffsetDateTime dateAdded;
  private OffsetDateTime dateUpdated;
  private int id;
  private int nvOffset;
  private String hsFileName;
  private String scannedHsFileName;
  private boolean cardDisabled;
  private boolean backglassRandomized;

  /**
   * Future Pinball only: start as PinEvent table, null if the PUP pack decides, see FPLaunchService
   */
  private Boolean fpPinEvent;

  /**
   * Future Pinball only: show the DMD with dmdext, null for the default of the settings
   */
  private Boolean fpDmdExt;

  private boolean lcdTable;
  private String patchVersion;

  private int gameStatus;

  private GameEmulator emulator;
  private int emulatorId;

  private File gameFile;

  private ValidationState validationState;
  private boolean hasMissingAssets;
  private List<Integer> issueTypes = new ArrayList<>();
  private boolean validScoreConfiguration;

  private List<Integer> ignoredValidations = new ArrayList<>();
  private HighscoreType highscoreType;
  private boolean altSoundAvailable;
  private AltColorTypes altColorType;

  private List<CompetitionType> competitionTypes = new ArrayList<>();

  private List<String> directB2SVersions =  new ArrayList<>();

  private boolean eventLogAvailable;

  /**
   * The name of the PUP pack that is actually installed, null if none was found.
   */
  private String pupPackName;

  /**
   * The PUP pack name the table script references (pGameName), whether it is installed or not.
   */
  private String scannedPupPackName;

  private Long highscoreCardTemplateId;
  private Long instructionCardTemplateId;
  private Long wheelTemplateId;

  private String extTableId;
  private String extTableVersionId;
  private String extVersion;
  private String comment;
  private String launcher;
  private long numberPlayed = -1;

  //internal value not exposed
  private String altLauncherExe;
  private boolean pupPackDisabled;

  private VPSChanges vpsChanges = new VPSChanges();

  private boolean foundControllerStop = false;
  private boolean foundTableExit = false;
  private boolean vpinSpa = false;
  private boolean vrRoomSupport = false;
  private boolean vrRoomEnabled = false;

  private DMDPackageTypes dmdType;
  private String dmdGameName;
  private String dmdProjectFolder;

  private String assets;
  private boolean musicScripted;

  private String[] scripts;

  private boolean ignoreUpdates = false;

  private int rating = 0;
  private List<String> tags = new ArrayList<>();

  private boolean backedUp;

  /**
   * The installed assets the plugins of VPX 10.9 don't use, see GameValidationService#getUnusedAssets.
   */
  private List<AssetType> unusedAssets = new ArrayList<>();

  public Game() {
  }

  public List<AssetType> getUnusedAssets() {
    return unusedAssets;
  }

  public void setUnusedAssets(List<AssetType> unusedAssets) {
    this.unusedAssets = unusedAssets;
  }

  public boolean isBackedUp() {
    return backedUp;
  }

  public void setBackedUp(boolean backedUp) {
    this.backedUp = backedUp;
  }

  public List<String> getTags() {
    return tags;
  }

  public void setTags(List<String> tags) {
    this.tags = tags;
  }

  public String getMediaSearch() {
    return mediaSearch;
  }

  public void setMediaSearch(String mediaSearch) {
    this.mediaSearch = mediaSearch;
  }

  public boolean isIgnoreUpdates() {
    return ignoreUpdates;
  }

  public void setIgnoreUpdates(boolean ignoreUpdates) {
    this.ignoreUpdates = ignoreUpdates;
  }

  public List<CompetitionType> getCompetitionTypes() {
    return competitionTypes;
  }

  public void setCompetitionTypes(List<CompetitionType> competitionTypes) {
    this.competitionTypes = competitionTypes;
  }

  public String getPatchVersion() {
    return patchVersion;
  }

  public void setPatchVersion(String patchVersion) {
    this.patchVersion = patchVersion;
  }

  public int getRating() {
    return rating;
  }

  public void setRating(int rating) {
    this.rating = rating;
  }

  public boolean isVrRoomSupport() {
    return vrRoomSupport;
  }

  public void setVrRoomSupport(boolean vrRoomSupport) {
    this.vrRoomSupport = vrRoomSupport;
  }

  public boolean isVrRoomEnabled() {
    return vrRoomEnabled;
  }

  public void setVrRoomEnabled(boolean vrRoomEnabled) {
    this.vrRoomEnabled = vrRoomEnabled;
  }

  @JsonIgnore
  public String getAssets() {
    return assets;
  }

  public void setAssets(String assets) {
    this.assets = assets;
  }

  public boolean isMusicScripted() {
    return musicScripted;
  }

  public void setMusicScripted(boolean musicScripted) {
    this.musicScripted = musicScripted;
  }

  @JsonIgnore
  public boolean isPlayed() {
    return numberPlayed > 0;
  }

  public long getNumberPlayed() {
    return numberPlayed;
  }

  public void setNumberPlayed(long numberPlayed) {
    this.numberPlayed = numberPlayed;
  }

  @JsonIgnore
  public String getAltLauncherExe() {
    return altLauncherExe;
  }

  public void setAltLauncherExe(String altLauncherExe) {
    this.altLauncherExe = altLauncherExe;
  }

  public String getLauncher() {
    return launcher;
  }

  public void setLauncher(String launcher) {
    this.launcher = launcher;
  }

  public boolean isEventLogAvailable() {
    return eventLogAvailable;
  }

  public void setEventLogAvailable(boolean eventLogAvailable) {
    this.eventLogAvailable = eventLogAvailable;
  }

  public boolean isLcdTable() {
    return lcdTable;
  }

  public void setLcdTable(boolean lcdTable) {
    this.lcdTable = lcdTable;
  }

  public Boolean getFpPinEvent() {
    return fpPinEvent;
  }

  public void setFpPinEvent(Boolean fpPinEvent) {
    this.fpPinEvent = fpPinEvent;
  }

  public Boolean getFpDmdExt() {
    return fpDmdExt;
  }

  public void setFpDmdExt(Boolean fpDmdExt) {
    this.fpDmdExt = fpDmdExt;
  }

  public boolean isBackglassRandomized() {
    return backglassRandomized;
  }

  public void setBackglassRandomized(boolean backglassRandomized) {
    this.backglassRandomized = backglassRandomized;
  }

  public boolean isCardDisabled() {
    return cardDisabled;
  }

  public void setCardDisabled(boolean cardDisabled) {
    this.cardDisabled = cardDisabled;
  }

  public String getPupPackName() {
    return pupPackName;
  }

  public void setPupPackName(String pupPackName) {
    this.pupPackName = pupPackName;
  }

  public String getScannedPupPackName() {
    return scannedPupPackName;
  }

  public void setScannedPupPackName(String scannedPupPackName) {
    this.scannedPupPackName = scannedPupPackName;
  }

  @JsonIgnore
  public boolean isPupPackDisabled() {
    return pupPackDisabled;
  }

  public void setPupPackDisabled(boolean pupPackDisabled) {
    this.pupPackDisabled = pupPackDisabled;
  }

  public OffsetDateTime getDateUpdated() {
    return dateUpdated;
  }

  public void setDateUpdated(OffsetDateTime dateUpdated) {
    this.dateUpdated = dateUpdated;
  }

  public String getComment() {
    return comment;
  }

  public void setComment(String comment) {
    this.comment = comment;
  }

  @JsonIgnore
  public boolean isZaccariaGame() {
    return this.emulator != null && this.emulator.isZaccariaEmulator();
  }

  @JsonIgnore
  public boolean isVpxGame() {
    return this.emulator != null && this.emulator.isVpxEmulator();
  }

  @JsonIgnore
  public boolean isZenGame() {
    return this.emulator != null && this.emulator.isZenEmulator();
  }

  @JsonIgnore
  public boolean isMameGame() {
    return this.emulator != null && this.emulator.isMameEmulator();
  }

  @JsonIgnore
  public boolean isFpGame() {
    return this.emulator.isFpEmulator();
  }

  @JsonIgnore
  public boolean isFxGame() {
    return this.emulator.isZenEmulator();
  }

  public Long getTemplateId(CardTemplateType templateType) {
      return switch (templateType) {
          case HIGSCORE_CARD -> getHighscoreCardTemplateId();
          case INSTRUCTIONS_CARD -> getInstructionCardTemplateId();
          case WHEEL -> getWheelTemplateId();
      };
  }

  public void setTemplateId(CardTemplateType templateType, Long id) {
    switch (templateType) {
      case HIGSCORE_CARD:
        this.highscoreCardTemplateId = id;
        break;
      case INSTRUCTIONS_CARD:
        this.instructionCardTemplateId = id;
        break;
      case WHEEL:
        this.wheelTemplateId = id;
        break;
    }
  }

  public Long getHighscoreCardTemplateId() {
    return highscoreCardTemplateId;
  }

  public void setHighscoreCardTemplateId(Long highscoreCardTemplateId) {
    this.highscoreCardTemplateId = highscoreCardTemplateId;
  }

  public Long getInstructionCardTemplateId() {
    return instructionCardTemplateId;
  }

  public void setInstructionCardTemplateId(Long instructionCardTemplateId) {
    this.instructionCardTemplateId = instructionCardTemplateId;
  }

  public Long getWheelTemplateId() {
    return wheelTemplateId;
  }

  public void setWheelTemplateId(Long wheelTemplateId) {
    this.wheelTemplateId = wheelTemplateId;
  }

  public OffsetDateTime getDateAdded() {
    return dateAdded;
  }

  public void setDateAdded(OffsetDateTime dateAdded) {
    this.dateAdded = dateAdded;
  }

  public String getExtVersion() {
    return extVersion;
  }

  public void setExtVersion(String extVersion) {
    this.extVersion = extVersion;
  }

  public boolean isUpdateAvailable() {
    return updateAvailable;
  }

  public void setUpdateAvailable(boolean updateAvailable) {
    this.updateAvailable = updateAvailable;
  }

  public String getGameName() {
    return gameName;
  }

  public void setGameName(String gameName) {
    this.gameName = gameName;
  }

  public String getExtTableId() {
    return extTableId;
  }

  public void setExtTableId(String extTableId) {
    this.extTableId = extTableId;
  }

  public String getExtTableVersionId() {
    return extTableVersionId;
  }

  public void setExtTableVersionId(String extTableVersionId) {
    this.extTableVersionId = extTableVersionId;
  }

  public boolean isDisabled() {
    return disabled;
  }

  public void setDisabled(boolean disabled) {
    this.disabled = disabled;
  }

  public VPSChanges getVpsUpdates() {
    return vpsChanges;
  }

  public void setVpsUpdates(VPSChanges vpsChanges) {
    if (vpsChanges != null) {
      this.vpsChanges = vpsChanges;
    }
  }

  public boolean isFoundControllerStop() {
    return foundControllerStop;
  }

  public void setFoundControllerStop(boolean foundControllerStop) {
    this.foundControllerStop = foundControllerStop;
  }

  /**
   * @return true if the script uses VPinSPA.Controller, the PinMAME for Spinball tables
   */
  @JsonIgnore
  public boolean isVpinSpa() {
    return vpinSpa;
  }

  public void setVpinSpa(boolean vpinSpa) {
    this.vpinSpa = vpinSpa;
  }

  public boolean isFoundTableExit() {
    return foundTableExit;
  }

  public void setFoundTableExit(boolean foundTableExit) {
    this.foundTableExit = foundTableExit;
  }

  // getWheelImage() -> moved in frontendService

  // getPupPack() -> moved in puppacksService

  public String getVersion() {
    return version;
  }

  public void setVersion(String version) {
    this.version = version;
  }

  public String getTableName() {
    return tableName;
  }

  public void setTableName(String tableName) {
    this.tableName = tableName;
  }

  public int getGameStatus() {
    return gameStatus;
  }

  public void setGameStatus(int gameStatus) {
    this.gameStatus = gameStatus;
  }

  @NonNull
  @JsonIgnore
  public GameEmulator getEmulator() {
    return emulator;
  }

  public void setEmulator(@NonNull GameEmulator emulator) {
    this.emulator = emulator;
    this.emulatorId = emulator.getId();
  }

  public int getEmulatorId() {
    return this.emulatorId;
  }

  public void setEmulatorId(int emuId) {
    this.emulatorId = emuId;
  }

  public List<Integer> getIgnoredValidations() {
    return ignoredValidations;
  }

  public void setIgnoredValidations(List<Integer> ignoredValidations) {
    this.ignoredValidations = ignoredValidations;
  }

  // File getHighscoreFile -> moved in HighscoreResolution

  @NonNull
  @JsonIgnore
  public File getGameFolder() {
    return getGameFile().getParentFile();
  }


  @NonNull
  @JsonIgnore
  public File getPOVFile() {
    return new File(getGameFolder(), FilenameUtils.getBaseName(gameFileName) + ".pov");
  }

  @NonNull
  @JsonIgnore
  public File getIniFile() {
    return new File(getGameFolder(), FilenameUtils.getBaseName(gameFileName) + ".ini");
  }

  /**
   * The script override VPX loads for this table, see {@link #findEffectiveVBSFile(File)}.
   */
  @NonNull
  @JsonIgnore
  public File getEffectiveVBSFile() {
    if (!isIniFallbackSupported()) {
      return getVBSFile();
    }
    return findEffectiveVBSFile(getGameFile());
  }

  /**
   * The script override VPX 10.8.1+ loads instead of the table script ({@code PinTable} load, {@code FileLocator::SearchScript}):
   * {@code <table>.vbs} next to the table, in its user and in its scripts folder, otherwise {@code <folder>.vbs} next to it.
   * VPX also searches the user and scripts folders of the installation and the preference folder, which are shared by all
   * tables and not considered here.
   *
   * @return the existing override, or {@code <table>.vbs} next to the table if there is none
   */
  @NonNull
  public static File findEffectiveVBSFile(@NonNull File gameFile) {
    File folder = gameFile.getAbsoluteFile().getParentFile();
    String name = FilenameUtils.getBaseName(gameFile.getName()) + ".vbs";
    File tableVbs = new File(folder, name);
    if (tableVbs.exists() || folder == null) {
      return tableVbs;
    }
    File user = findFileIgnoreCase(new File(folder, "user"), List.of(name));
    if (user != null) {
      return user;
    }
    File scripts = findFileIgnoreCase(new File(folder, "scripts"), List.of(name));
    if (scripts != null) {
      return scripts;
    }
    if (!folder.getName().isEmpty()) {
      File folderVbs = findFileIgnoreCase(folder, List.of(folder.getName() + ".vbs"));
      if (folderVbs != null) {
        return folderVbs;
      }
    }
    return tableVbs;
  }

  /**
   * The first of the given names that exists as file in the folder, ignoring the case of the name like VPX on Windows.
   * Checked with {@link File#isFile()} first, as this runs for every game of a game list; on case-sensitive file systems
   * the cached entries of the folder are searched when none of the names exists as given.
   */
  @Nullable
  static File findFileIgnoreCase(@NonNull File folder, @NonNull List<String> names) {
    for (String name : names) {
      File file = new File(folder, name);
      if (file.isFile()) {
        return file;
      }
    }
    if (de.mephisto.vpin.restclient.util.OSUtil.isWindows()) {
      return null;
    }
    java.util.Map<String, File> entries = listEntriesIgnoreCase(folder);
    for (String name : names) {
      File file = entries.get(name.toLowerCase(java.util.Locale.ROOT));
      if (file != null && file.isFile()) {
        return file;
      }
    }
    return null;
  }

  /**
   * The entries of folders by their lower case name, for {@link #findFileIgnoreCase(File, List)} on case-sensitive file
   * systems: the lookups run for every game of a game list and tables often share a folder, so each folder is only
   * listed again when its modification time changes (adding, removing or renaming an entry changes it).
   */
  private static final java.util.concurrent.ConcurrentHashMap<File, FolderEntries> FOLDER_ENTRIES = new java.util.concurrent.ConcurrentHashMap<>();
  private static final int MAX_CACHED_FOLDERS = 10000;

  private record FolderEntries(long modified, java.util.Map<String, File> entries) {
  }

  private static java.util.@NonNull Map<String, File> listEntriesIgnoreCase(@NonNull File folder) {
    File key = folder.getAbsoluteFile();
    long modified = key.lastModified();
    if (modified == 0L) {
      // missing folder
      FOLDER_ENTRIES.remove(key);
      return java.util.Map.of();
    }
    FolderEntries cached = FOLDER_ENTRIES.get(key);
    if (cached != null && cached.modified() == modified) {
      return cached.entries();
    }
    java.util.Map<String, File> entries = new java.util.HashMap<>();
    File[] files = key.listFiles();
    if (files != null) {
      for (File file : files) {
        entries.putIfAbsent(file.getName().toLowerCase(java.util.Locale.ROOT), file);
      }
    }
    if (FOLDER_ENTRIES.size() >= MAX_CACHED_FOLDERS) {
      FOLDER_ENTRIES.clear();
    }
    FOLDER_ENTRIES.put(key, new FolderEntries(modified, entries));
    return entries;
  }

  /**
   * Resolves the profile name of the VPinballX.ini of an emulator ({@code [Global] ProfileName}), registered by the
   * VPX settings service. Null in tests and before it is registered.
   */
  @Nullable
  private static volatile Function<GameEmulator, String> profileNameResolver;

  public static void setProfileNameResolver(@Nullable Function<GameEmulator, String> resolver) {
    profileNameResolver = resolver;
  }

  /**
   * The table ini VPX applies to this table, see {@link #findEffectiveIniFile(File, String)}, with the profile of the
   * VPinballX.ini of its emulator. May be a {@code <folder>.ini} shared by other tables: settings written for this table
   * only go into {@link #prepareTableIniFile()}.
   */
  @NonNull
  @JsonIgnore
  public File getEffectiveIniFile() {
    if (!isIniFallbackSupported()) {
      return getIniFile();
    }
    return findEffectiveIniFile(getGameFile(), getIniProfile());
  }

  /**
   * The ini of this table only, see {@link #findTableIniFile(File, String)}: never a {@code <folder>.ini}, but the
   * profile ini if VPX uses one. It may not exist.
   */
  @NonNull
  @JsonIgnore
  public File getTableIniFile() {
    if (!isIniFallbackSupported()) {
      return getIniFile();
    }
    return findTableIniFile(getGameFile(), getIniProfile());
  }

  /**
   * @return true if {@link #getIniPath()} is a folder ini, which other tables of the folder read too
   */
  public boolean isIniShared() {
    if (!isIniFallbackSupported() || getIniFile().isFile()) {
      return false;
    }
    File iniFile = getEffectiveIniFile();
    return iniFile.isFile() && isFolderIni(iniFile, getGameFile(), getIniProfile());
  }

  /**
   * The ini named after this table that settings written for this table only go into, created from the folder ini if
   * the table uses one, see
   * {@link #prepareTableIniFile(File, String)}. Never a {@code <folder>.ini}, which other tables of the folder read too.
   */
  @NonNull
  public File prepareTableIniFile() {
    if (!isIniFallbackSupported()) {
      return getIniFile();
    }
    return prepareTableIniFile(getGameFile(), getIniProfile());
  }

  /**
   * Applies an update to the ini of this table only, see {@link #updateTableIni(File, String, IniUpdate)}.
   */
  public boolean updateTableIni(@NonNull IniUpdate update) throws java.io.IOException {
    if (!isIniFallbackSupported()) {
      return update.apply(getIniFile());
    }
    return updateTableIni(getGameFile(), getIniProfile(), update);
  }

  /**
   * A change of a table ini, see {@link #updateTableIni(File, String, IniUpdate)}.
   */
  @FunctionalInterface
  public interface IniUpdate {
    /**
     * @return true if the ini has been changed
     */
    boolean apply(@NonNull File ini) throws java.io.IOException;
  }

  /**
   * Applies an update for one table to its ini named after the table ({@link #findTableIniFile(File, String)}), never
   * to a {@code <folder>.ini} other tables of the folder read too. If the table has no ini of its own but uses a folder
   * ini, the update gets a copy of the folder ini as table ini (VPX only reads the first ini it finds, so the table keeps
   * the settings it had); the copy is removed again if the update changes nothing.
   *
   * @return the result of the update
   */
  public static boolean updateTableIni(@NonNull File gameFile, @Nullable String profile, @NonNull IniUpdate update) throws java.io.IOException {
    File tableIni = findTableIniFile(gameFile, profile);
    boolean copied = false;
    if (!tableIni.exists()) {
      File effective = findEffectiveIniFile(gameFile, profile);
      if (effective.isFile() && isFolderIni(effective, gameFile, profile)) {
        org.apache.commons.io.FileUtils.copyFile(effective, tableIni);
        copied = true;
      }
    }
    boolean updated = false;
    try {
      updated = update.apply(tableIni);
    }
    finally {
      if (copied && !updated) {
        org.apache.commons.io.FileUtils.deleteQuietly(tableIni);
      }
    }
    return updated;
  }

  @Nullable
  @JsonIgnore
  public String getIniProfile() {
    Function<GameEmulator, String> resolver = profileNameResolver;
    return resolver != null && emulator != null ? resolver.apply(emulator) : null;
  }

  /**
   * The profile and folder inis and the script overrides outside of {@code <table>.vbs} are a VPX 10.8.1 feature, older
   * versions only read {@code <table>.ini}. Without a known version (other platforms, tests) the VPX 10.8.1+ lookup is used.
   */
  @JsonIgnore
  public boolean isIniFallbackSupported() {
    if (emulator == null || !emulator.isVpxEmulator() || StringUtils.isEmpty(emulator.getEmulatorVersion())) {
      return true;
    }
    return de.mephisto.vpin.server.emulators.EmulatorVersion.isVpxPerTableFileLayoutSupported(emulator.getEmulatorVersion());
  }

  /**
   * See {@link #findEffectiveIniFile(File, String)}, without a profile.
   */
  @NonNull
  public static File findEffectiveIniFile(@NonNull File gameFile) {
    return findEffectiveIniFile(gameFile, null);
  }

  /**
   * The table ini VPX 10.8.1+ uses for the given table file ({@code PinTable::GetCompanionFileName}):
   * {@code <table><profile>.ini}, {@code <table>.ini}, {@code <folder><profile>.ini}, {@code <folder>.ini} (several table
   * versions in a folder may share the folder ini), the first one that exists. The profile is {@code [Global] ProfileName}
   * of the VPinballX.ini, e.g. a VR or desktop profile.
   *
   * @param profile the profile name, null or empty for none
   * @return the existing ini, or the one VPX creates if there is none: {@code <table><profile>.ini} with a profile,
   * {@code <table>.ini} otherwise
   */
  @NonNull
  public static File findEffectiveIniFile(@NonNull File gameFile, @Nullable String profile) {
    File folder = gameFile.getAbsoluteFile().getParentFile();
    String tableName = FilenameUtils.getBaseName(gameFile.getName());
    boolean hasProfile = profile != null && !profile.isEmpty();
    File tableIni = new File(folder, tableName + ".ini");
    File defaultIni = hasProfile ? new File(folder, tableName + profile + ".ini") : tableIni;
    if (folder == null) {
      return defaultIni;
    }
    List<String> names = new ArrayList<>();
    if (hasProfile) {
      names.add(tableName + profile + ".ini");
    }
    names.add(tableName + ".ini");
    if (!folder.getName().isEmpty()) {
      if (hasProfile) {
        names.add(folder.getName() + profile + ".ini");
      }
      names.add(folder.getName() + ".ini");
    }
    File match = findFileIgnoreCase(folder, names);
    return match != null ? match : defaultIni;
  }

  /**
   * The ini named after the table ({@code <table><profile>.ini} or {@code <table>.ini}, the first that exists, otherwise
   * the one {@link #findEffectiveIniFile(File, String)} would create). Unlike that one never a {@code <folder>.ini}.
   */
  @NonNull
  public static File findTableIniFile(@NonNull File gameFile, @Nullable String profile) {
    File folder = gameFile.getAbsoluteFile().getParentFile();
    String tableName = FilenameUtils.getBaseName(gameFile.getName());
    boolean hasProfile = profile != null && !profile.isEmpty();
    File tableIni = new File(folder, tableName + ".ini");
    File defaultIni = hasProfile ? new File(folder, tableName + profile + ".ini") : tableIni;
    if (folder == null) {
      return defaultIni;
    }
    List<String> names = new ArrayList<>();
    if (hasProfile) {
      names.add(tableName + profile + ".ini");
    }
    names.add(tableName + ".ini");
    File match = findFileIgnoreCase(folder, names);
    return match != null ? match : defaultIni;
  }

  /**
   * @return true if the given ini is not named after the table ({@code <table>.ini}, {@code <table><profile>.ini}), i.e.
   * a folder ini ({@code <folder>.ini}, {@code <folder><profile>.ini}) other tables of the folder may read too
   */
  public static boolean isFolderIni(@NonNull File iniFile, @NonNull File gameFile, @Nullable String profile) {
    String tableName = FilenameUtils.getBaseName(gameFile.getName());
    String name = iniFile.getName();
    if (name.equalsIgnoreCase(tableName + ".ini")) {
      return false;
    }
    return profile == null || profile.isEmpty() || !name.equalsIgnoreCase(tableName + profile + ".ini");
  }

  /**
   * The ini settings written for this one table go into: {@link #findTableIniFile(File, String)}. If the table has none
   * but uses a folder ini, the folder ini is copied to the table ini first, so the table keeps all settings it had (VPX
   * only reads the first ini it finds) and the other tables of the folder are not changed.
   */
  @NonNull
  public static File prepareTableIniFile(@NonNull File gameFile, @Nullable String profile) {
    File tableIni = findTableIniFile(gameFile, profile);
    if (tableIni.exists()) {
      return tableIni;
    }
    File effective = findEffectiveIniFile(gameFile, profile);
    if (effective.isFile() && isFolderIni(effective, gameFile, profile)) {
      try {
        org.apache.commons.io.FileUtils.copyFile(effective, tableIni);
      }
      catch (java.io.IOException e) {
        org.slf4j.LoggerFactory.getLogger(Game.class).error("Failed to copy folder ini \"{}\" to \"{}\": {}", effective.getAbsolutePath(), tableIni.getAbsolutePath(), e.getMessage(), e);
      }
    }
    return tableIni;
  }

  /**
   * The VR variant of the table ini for the active VR profile, used instead of the table ini in VR mode.
   */
  @NonNull
  @JsonIgnore
  public File getVRIniFile() {
    Supplier<String> supplier = vrProfileSupplier;
    return VRTableIniSwapper.getVRIniFile(getIniFile(), VRTableIniSwapper.getSuffix(supplier != null ? supplier.get() : null));
  }

  /**
   * @return the existing VR inis of the table, of all VR profiles
   */
  @NonNull
  @JsonIgnore
  public List<File> getVRIniFiles() {
    return VRTableIniSwapper.findVRIniFiles(getIniFile());
  }

  /**
   * The id of the active VR profile, set by the VRService.
   */
  @Nullable
  private static volatile Supplier<String> vrProfileSupplier;

  public static void setVRProfileSupplier(@Nullable Supplier<String> supplier) {
    vrProfileSupplier = supplier;
  }

  @NonNull
  @JsonIgnore
  public File getVBSFile() {
    return new File(getGameFolder(), FilenameUtils.getBaseName(gameFileName) + ".vbs");
  }

  @NonNull
  @JsonIgnore
  public File getResFile() {
    return new File(getGameFolder(), FilenameUtils.getBaseName(gameFileName) + ".res");
  }

  @NonNull
  @JsonIgnore
  public File getGameFile() {
    return gameFile;
  }

  public void setGameFile(@NonNull File gameFile) {
    this.gameFile = gameFile;
  }

  public long getGameFileSize() {
    if (this.getGameFile().exists()) {
      return this.getGameFile().length();
    }
    return -1;
  }

  public OffsetDateTime getModified() {
    if (this.gameFile != null && this.gameFile.lastModified() > 0) {
      return OffsetDateTime.ofInstant(Instant.ofEpochMilli(this.gameFile.lastModified()), ZoneId.systemDefault());
    }
    return null;
  }

  public String getPovPath() {
    if (this.getPOVFile().exists()) {
      return this.getPOVFile().getAbsolutePath();
    }
    return null;
  }

  public String getIniPath() {
    File iniFile = this.getEffectiveIniFile();
    if (iniFile.exists()) {
      return iniFile.getAbsolutePath();
    }
    return null;
  }

  public String getVrIniPath() {
    if (this.getVRIniFile().exists()) {
      return this.getVRIniFile().getAbsolutePath();
    }
    return null;
  }

  public String getVbsPath() {
    File vbsFile = getEffectiveVBSFile();
    if (vbsFile.exists()) {
      return vbsFile.getAbsolutePath();
    }
    return null;
  }

  public String getResPath() {
    if (this.getResFile().exists()) {
      return this.getResFile().getAbsolutePath();
    }
    return null;
  }

  /**
   * @return the display layout of the Nixie plugin of VPX 10.9: the file named after the table, or the one named after its
   * folder. Null if there is none or if the VPX version does not read it.
   */
  @Nullable
  public String getNixPath() {
    if (emulator == null || !emulator.isVpxEmulator() || !isIniFallbackSupported()) {
      return null;
    }
    File nixFile = VideoDisplays.findLayoutFile(this);
    return nixFile != null ? nixFile.getAbsolutePath() : null;
  }

  /**
   * @return the table information file of VPX 10.9: the file named after the table, or the one named after its folder.
   * Null if there is none or if the VPX version does not read it.
   */
  @Nullable
  public String getInfoPath() {
    if (emulator == null || !emulator.isVpxEmulator() || !isIniFallbackSupported() || getGameFile() == null) {
      return null;
    }
    File infoFile = VpxTableInfoFile.find(getGameFile());
    return infoFile != null ? infoFile.getAbsolutePath() : null;
  }

  public String getDirectB2SPath() {
    if (getDirectB2SFile().exists()) {
      return getDirectB2SFile().getAbsolutePath();
    }
    return null;
  }

  public String getGameFilePath() {
    if (this.getGameFile().exists()) {
      return this.getGameFile().getAbsolutePath();
    }
    return null;
  }

  public String getGameDisplayName() {
    return gameDisplayName;
  }

  public void setGameDisplayName(String gameDisplayName) {
    this.gameDisplayName = gameDisplayName;
  }

  public String getGameFileName() {
    return gameFileName;
  }

  public void setGameFileName(String gameFileName) {
    this.gameFileName = gameFileName;
  }

  public String getRom() {
    return rom;
  }

  public void setRom(String rom) {
    this.rom = rom;
  }

  public int getId() {
    return id;
  }

  public void setId(int id) {
    this.id = id;
  }

  public String getRomAlias() {
    return romAlias;
  }

  public void setRomAlias(String romAlias) {
    this.romAlias = romAlias;
  }

  public String getScannedRom() {
    return scannedRom;
  }

  public void setScannedRom(String scannedRom) {
    this.scannedRom = scannedRom;
  }

  public String getScannedAltRom() {
    return scannedAltRom;
  }

  public void setScannedAltRom(String scannedAltRom) {
    this.scannedAltRom = scannedAltRom;
  }

  public int getNvOffset() {
    return nvOffset;
  }

  public void setNvOffset(int nvOffset) {
    this.nvOffset = nvOffset;
  }

  public DMDPackageTypes getDMDType() {
    return dmdType;
  }

  public void setDMDType(DMDPackageTypes dmdType) {
    this.dmdType = dmdType;
  }

  @Nullable
  public String getDMDGameName() {
    return dmdGameName;
  }

  public void setDMDGameName(String dmdGameName) {
    this.dmdGameName = dmdGameName;
  }

  public String getDMDProjectFolder() {
    return dmdProjectFolder;
  }

  public void setDMDProjectFolder(String dmdProjectFolder) {
    this.dmdProjectFolder = dmdProjectFolder;
  }

  public boolean isRomRequired() {
    return getHighscoreType() != null && HighscoreType.NVRam.equals(getHighscoreType());
  }

  //---------------------------

  public HighscoreType getHighscoreType() {
    return highscoreType;
  }

  public void setHighscoreType(HighscoreType highscoreType) {
    this.highscoreType = highscoreType;
  }

  public String getHsFileName() {
    return hsFileName;
  }

  public void setHsFileName(String hsFileName) {
    this.hsFileName = hsFileName;
  }

  public String getScannedHsFileName() {
    return scannedHsFileName;
  }

  public void setScannedHsFileName(String scannedHsFileName) {
    this.scannedHsFileName = scannedHsFileName;
  }

  public ValidationState getValidationState() {
    return validationState;
  }

  public void setValidationState(ValidationState validationState) {
    this.validationState = validationState;
  }

  public boolean isHasMissingAssets() {
    return hasMissingAssets;
  }

  public void setHasMissingAssets(boolean hasMissingAssets) {
    this.hasMissingAssets = hasMissingAssets;
  }

  public List<Integer> getIssueTypes() {
    return issueTypes;
  }

  public void setIssueTypes(List<Integer> issueTypes) {
    this.issueTypes = issueTypes;
  }

  public boolean isValidScoreConfiguration() {
    return validScoreConfiguration;
  }

  public void setValidScoreConfiguration(boolean validScoreConfiguration) {
    this.validScoreConfiguration = validScoreConfiguration;
  }

  public AltColorTypes getAltColorType() {
    return altColorType;
  }

  public void setAltColorType(AltColorTypes altColorType) {
    this.altColorType = altColorType;
  }

  public boolean isAltSoundAvailable() {
    return altSoundAvailable;
  }

  public void setAltSoundAvailable(boolean altSoundAvailable) {
    this.altSoundAvailable = altSoundAvailable;
  }

  /**
   * Only relevant for tables that are located in a separate folder
   *
   * @return
   */
  @Nullable
  @JsonIgnore
  public File getB2STableSettingsFile() {
    File gameFile = getGameFile();
    if (gameFile.exists()) {
      String gamesDirectory = getEmulator().getGamesDirectory();
      if (!StringUtils.isEmpty(gamesDirectory)) {
        File gamesDir = new File(gamesDirectory);
        if (!gamesDir.equals(gameFile.getParentFile())) {
          return new File(gameFile.getParentFile(), "B2STableSettings.xml");
        }
      }
    }
    return null;
  }

  @NonNull
  @JsonIgnore
  public File getBAMCfgFile() {
    String baseName = FilenameUtils.getBaseName(this.getGameFileName());
    return new File(emulator.getInstallationFolder(), "BAM/cfg/" + baseName + ".cfg");
  }

  @NonNull
  @JsonIgnore
  public File getDirectB2SFile() {
    return BackglassNamingHelper.getBackglassFile(this);
  }

  public List<String> getDirectB2SVersions() {
    return directB2SVersions;
  }

  public void setDirectB2SVersions(List<String> nbDirectB2S) {
    this.directB2SVersions = nbDirectB2S;
  }

  // File getNvRamFile() -> MOVED IN highscoreResolver

  public String[] getScripts() {
    return scripts;
  }

  public void setScripts(String[] scripts) {
    this.scripts = scripts;
  }

  @Override
  public String toString() {
    return this.getGameDisplayName();
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;

    Game game = (Game) o;

    return id == game.id;
  }

  @Override
  public int hashCode() {
    return id;
  }

}
