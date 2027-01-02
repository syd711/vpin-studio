package de.mephisto.vpin.restclient.games;

import de.mephisto.vpin.connectors.vps.model.VPSChanges;
import de.mephisto.vpin.restclient.altcolor.AltColorTypes;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.validation.ValidationState;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore; // This import is correct for Jackson 3

/**
 * {
 * rom: "term3",
 * gameDisplayName: "Terminator 3",
 * gameFileName: "Terminator 3.vpx",
 * id: 48,
 * lastPlayed: null,
 * numberPlays: 0,
 * emulatorName: "Visual Pinball X",
 * },
 */
public class GameRepresentation {
  private String rom;
  private String romAlias;
  private String scannedRom;
  private String scannedAltRom;
  private int nvOffset;
  private String gameDisplayName;
  private String gameFileName;
  private String mediaSearch;
  private OffsetDateTime dateAdded;
  private OffsetDateTime dateUpdated;
  private String gameName;
  private String version;
  private long gameFileSize;
  private String tableName;
  private boolean disabled;
  private boolean updateAvailable;
  private int id;
  private String comment;
  private int rating;
  private OffsetDateTime modified;
  private ValidationState validationState;
  private boolean hasMissingAssets;
  private List<Integer> issueTypes = new ArrayList<>();
  private boolean validScoreConfiguration;

  private boolean played;
  private int gameStatus;
  private List<CompetitionType> competitionTypes = new ArrayList<>();

  private String hsFileName;
  private String highscoreIniFilename;
  private String scannedHsFileName;
  private boolean romExists;
  private List<Integer> ignoredValidations;
  private HighscoreType highscoreType;
  private boolean selected;
  private boolean romRequired;
  private String assets;
  private AltColorTypes altColorType;
  private String extTableId;
  private String extTableVersionId;
  private String extVersion;
  private String launcher;
  private int emulatorId;
  private String pupPackName;
  private String scannedPupPackName;

  private Long highscoreCardTemplateId;
  private Long instructionCardTemplateId;
  private Long wheelTemplateId;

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
  private boolean eventLogAvailable;
  private boolean ignoreUpdates;

  private VPSChanges vpsUpdates = new VPSChanges();

  private String patchVersion;

  private String directB2SPath;
  private String gameFilePath;
  private String povPath;
  private String iniPath;
  private boolean iniShared;
  private String vrIniPath;
  private String resPath;
  /** the display layout of the Nixie plugin (VPX 10.9), may be named after the table folder */
  private String nixPath;
  /** the table information file (VPX 10.9), may be named after the table folder */
  private String infoPath;
  private String vbsPath;
  private boolean altSoundAvailable;
  private boolean musicScripted;

  private boolean backedUp;
  private Instant backupDate;

  private List<AssetType> unusedAssets = new ArrayList<>();

  private List<String> tags = new ArrayList<>();

  private List<String> directB2SVersions = new ArrayList<>();

  /**
   * @return the date of the newest backup, null if there is none
   */
  public Instant getBackupDate() {
    return backupDate;
  }

  public void setBackupDate(Instant backupDate) {
    this.backupDate = backupDate;
  }

  /**
   * @return the installed assets the plugins of VPX 10.9 don't use
   */
  public List<AssetType> getUnusedAssets() {
    return unusedAssets;
  }

  public void setUnusedAssets(List<AssetType> unusedAssets) {
    this.unusedAssets = unusedAssets != null ? unusedAssets : new ArrayList<>();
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

  public String getHighscoreIniFilename() {
    return highscoreIniFilename;
  }

  public void setHighscoreIniFilename(String highscoreIniFilename) {
    this.highscoreIniFilename = highscoreIniFilename;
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

  public OffsetDateTime getDateUpdated() {
    return dateUpdated;
  }

  public void setDateUpdated(OffsetDateTime dateUpdated) {
    this.dateUpdated = dateUpdated;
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

  public boolean isPlayed() {
    return played;
  }
  public void setPlayed(boolean played) {
    this.played = played;
  }

  public int getGameStatus() {
    return gameStatus;
  }
  public void setGameStatus(int gameStatus) {
    this.gameStatus = gameStatus;
  }

  public String getDirectB2SPath() {
    return directB2SPath;
  }

  public void setDirectB2SPath(String directB2SPath) {
    this.directB2SPath = directB2SPath;
  }

  public String getGameFilePath() {
    return gameFilePath;
  }

  public void setGameFilePath(String gameFilePath) {
    this.gameFilePath = gameFilePath;
  }

  public String getPovPath() {
    return povPath;
  }

  public void setPovPath(String povPath) {
    this.povPath = povPath;
  }

  public String getIniPath() {
    return iniPath;
  }

  public void setIniPath(String iniPath) {
    this.iniPath = iniPath;
  }

  /**
   * @return true if the ini is named after the folder and also used by other tables in it
   */
  public boolean isIniShared() {
    return iniShared;
  }

  public void setIniShared(boolean iniShared) {
    this.iniShared = iniShared;
  }

  public String getVrIniPath() {
    return vrIniPath;
  }

  public void setVrIniPath(String vrIniPath) {
    this.vrIniPath = vrIniPath;
  }

  public String getResPath() {
    return resPath;
  }

  public void setResPath(String resPath) {
    this.resPath = resPath;
  }

  public String getNixPath() {
    return nixPath;
  }

  public void setNixPath(String nixPath) {
    this.nixPath = nixPath;
  }

  public String getInfoPath() {
    return infoPath;
  }

  public void setInfoPath(String infoPath) {
    this.infoPath = infoPath;
  }

  public String getVbsPath() {
    return vbsPath;
  }

  public void setVbsPath(String vbsPath) {
    this.vbsPath = vbsPath;
  }

  public String getComment() {
    return comment;
  }

  public void setComment(String comment) {
    this.comment = comment;
  }

  public String getPupPackName() {
    return pupPackName;
  }

  public void setPupPackName(String pupPackName) {
    this.pupPackName = pupPackName;
  }

  /**
   * The PUP pack name the table script references, whether it is installed or not.
   */
  public String getScannedPupPackName() {
    return scannedPupPackName;
  }

  public void setScannedPupPackName(String scannedPupPackName) {
    this.scannedPupPackName = scannedPupPackName;
  }

  @JsonIgnore
  public Long getTemplateId(CardTemplateType templateType) {
      return switch (templateType) {
          case HIGSCORE_CARD -> getHighscoreCardTemplateId();
          case INSTRUCTIONS_CARD -> getInstructionCardTemplateId();
          case WHEEL -> getWheelTemplateId();
      };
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

  public VPSChanges getVpsUpdates() {
    return vpsUpdates;
  }

  public void setVpsUpdates(VPSChanges updates) {
    this.vpsUpdates = updates;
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

  public boolean isDisabled() {
    return disabled;
  }

  public void setDisabled(boolean disabled) {
    this.disabled = disabled;
  }

  public String getVersion() {
    return version;
  }

  public void setVersion(String version) {
    this.version = version;
  }

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public String getGameName() {
    return gameName;
  }

  public void setGameName(String gameName) {
    this.gameName = gameName;
  }

  public AltColorTypes getAltColorType() {
    return altColorType;
  }

  public void setAltColorType(AltColorTypes altColorType) {
    this.altColorType = altColorType;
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

  public boolean isAltSoundAvailable() {
    return altSoundAvailable;
  }

  public void setAltSoundAvailable(boolean altSoundAvailable) {
    this.altSoundAvailable = altSoundAvailable;
  }

  public boolean isMusicScripted() {
    return musicScripted;
  }

  public void setMusicScripted(boolean musicScripted) {
    this.musicScripted = musicScripted;
  }

  public String getAssets() {
    return assets;
  }

  public void setAssets(String assets) {
    this.assets = assets;
  }

  public boolean isRomRequired() {
    return romRequired;
  }

  public void setRomRequired(boolean romRequired) {
    this.romRequired = romRequired;
  }

  public long getGameFileSize() {
    return gameFileSize;
  }

  public void setGameFileSize(long gameFileSize) {
    this.gameFileSize = gameFileSize;
  }

  public HighscoreType getHighscoreType() {
    return highscoreType;
  }

  public void setHighscoreType(HighscoreType highscoreType) {
    this.highscoreType = highscoreType;
  }

  public boolean isSelected() {
    return selected;
  }

  public void setSelected(boolean selected) {
    this.selected = selected;
  }

  public OffsetDateTime getModified() {
    return modified;
  }

  public void setModified(OffsetDateTime modified) {
    this.modified = modified;
  }

  public String getTableName() {
    return tableName;
  }

  public void setTableName(String tableName) {
    this.tableName = tableName;
  }

  public List<Integer> getIgnoredValidations() {
    return ignoredValidations;
  }

  public void setIgnoredValidations(List<Integer> ignoredValidations) {
    this.ignoredValidations = ignoredValidations;
  }

  public boolean isRomExists() {
    return romExists;
  }

  public void setRomExists(boolean romExists) {
    this.romExists = romExists;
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

  public String getRom() {
    return rom;
  }

  public void setRom(String rom) {
    this.rom = rom;
  }

  public String getGameDisplayName() {
    return gameDisplayName;
  }

  public void setGameDisplayName(String gameDisplayName) {
    this.gameDisplayName = gameDisplayName;
  }

  public int getId() {
    return id;
  }

  public void setId(int id) {
    this.id = id;
  }

  public int getNvOffset() {
    return nvOffset;
  }

  public void setNvOffset(int nvOffset) {
    this.nvOffset = nvOffset;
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

  public String getGameFileName() {
    return gameFileName;
  }

  public void setGameFileName(String gameFileName) {
    this.gameFileName = gameFileName;
  }

  public List<String> getDirectB2SVersions() {
    return directB2SVersions;
  }

  public void setDirectB2SVersions(List<String> nbDirectB2S) {
    this.directB2SVersions = nbDirectB2S;
  }

  @Override
  public String toString() {
    return this.getGameDisplayName();
  }

  @Override
  public boolean equals(Object obj) {
    return (obj instanceof GameRepresentation) && ((GameRepresentation) obj).getId() == this.getId();
  }
}
