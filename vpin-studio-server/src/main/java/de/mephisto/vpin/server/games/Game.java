package de.mephisto.vpin.server.games;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.connectors.vps.model.VPSChanges;
import de.mephisto.vpin.restclient.altcolor.AltColorTypes;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.dmd.DMDPackageTypes;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.validation.ValidationState;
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

  public Game() {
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
   * The VR variant of the table ini, swapped in place of the table ini when the table is launched in VR mode.
   */
  @NonNull
  @JsonIgnore
  public File getVRIniFile() {
    return VRTableIniSwapper.getVRIniFile(getIniFile());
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
    if (this.getIniFile().exists()) {
      return this.getIniFile().getAbsolutePath();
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
    if (this.getVBSFile().exists()) {
      return this.getVBSFile().getAbsolutePath();
    }
    return null;
  }

  public String getResPath() {
    if (this.getResFile().exists()) {
      return this.getResFile().getAbsolutePath();
    }
    return null;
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
