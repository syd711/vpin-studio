package de.mephisto.vpin.server.games;

import com.fasterxml.jackson.annotation.JsonInclude;

import de.mephisto.vpin.restclient.dmd.DMDPackageTypes;
import de.mephisto.vpin.server.util.IncrementGenerated;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "GameDetails")
@EntityListeners(AuditingEntityListener.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class GameDetails {
  @Id
  @IncrementGenerated
  @Column(name = "id", nullable = false, unique = true)
  private Long id;

  @Column(nullable = false, updatable = false)
  @CreatedDate
  private Instant createdAt;

  @Column(nullable = false)
  @LastModifiedDate
  private Instant updatedAt;

  public String assets;

  @Column(length = 4096)
  public String scripts;

  /**
   * The serialized {@link de.mephisto.vpin.connectors.vps.matcher.ScriptHints}, null if the script has not been read yet
   */
  @Column(length = 4096)
  private String scriptHints;

  @Column(length = 1024)
  public String updates;

  @Column(name = "extRating", nullable = false, columnDefinition = "integer default 0")
  private int extRating = 0;

  private String notes;

  private String eventLog;

  private Long templateId;
  private Long instructionCardTemplateId;
  private Long wheelTemplateId;

  private String romName;

  private String tableName;

  private String pupPack;

  private String extTableId;

  private String extTableVersionId;

  private String tableVersion;

  /**
   * True once the automatic VPS match of the Standalone mode has been done or the VPS link has been set or reset, so that
   * a table without match or with a reset link is not matched again, see {@link GameCachingService}.
   */
  private Boolean vpsAutoMatched;

  private String hsFileName;

  private String ignoredValidations;

  private int pupId;

  private int nvOffset = 0;

  /**
   * The state of the table file and its script override at the last scan, see GameCachingService#getScannedFiles, null if
   * the table has not been scanned since this is stored
   */
  @Column(length = 1024)
  private String scannedFiles;

  private Boolean cardsDisabled = false;

  /**
   * True if another backglass version is activated after each game, see BackglassRandomizerService
   */
  private Boolean backglassRandomized;

  /**
   * Future Pinball only: start as PinEvent table, null if the PUP pack decides, see FPLaunchService
   */
  private Boolean fpPinEvent;

  /**
   * Future Pinball only: show the DMD with dmdext, null for the default of the settings
   */
  private Boolean fpDmdExt;

  /**
   * True if the user marked the table as LCD table, see VideoDisplays
   */
  private Boolean lcdTable;

  private Boolean ignoreUpdates = false;

  private Boolean foundControllerStop = true;

  private Boolean foundTableExit = true;

  /**
   * True if the script uses VPinSPA.Controller, null if it has not been scanned for it yet
   */
  private Boolean vpinSpa;

  private Boolean vrRoomSupport = false;

  private Boolean vrRoomEnabled = false;

  private DMDPackageTypes dmdType;
  private String dmdGameName;
  private String dmdProjectFolder;

  public Boolean getIgnoreUpdates() {
    return ignoreUpdates;
  }

  public void setIgnoreUpdates(Boolean ignoreUpdates) {
    this.ignoreUpdates = ignoreUpdates;
  }

  public Boolean getVrRoomSupport() {
    return vrRoomSupport;
  }

  public void setVrRoomSupport(Boolean vrRoomSupport) {
    this.vrRoomSupport = vrRoomSupport;
  }

  public Boolean getVrRoomEnabled() {
    return vrRoomEnabled;
  }

  public void setVrRoomEnabled(Boolean vrRoomEnabled) {
    this.vrRoomEnabled = vrRoomEnabled;
  }

  public Boolean getFoundControllerStop() {
    return foundControllerStop;
  }

  public void setFoundControllerStop(Boolean foundControllerStop) {
    this.foundControllerStop = foundControllerStop;
  }

  public Boolean getVpinSpa() {
    return vpinSpa;
  }

  public void setVpinSpa(Boolean vpinSpa) {
    this.vpinSpa = vpinSpa;
  }

  public Boolean getFoundTableExit() {
    return foundTableExit;
  }

  public void setFoundTableExit(Boolean foundTableExit) {
    this.foundTableExit = foundTableExit;
  }

  public Boolean getLcdTable() {
    return lcdTable;
  }

  public void setLcdTable(Boolean lcdTable) {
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

  public Boolean getBackglassRandomized() {
    return backglassRandomized;
  }

  public void setBackglassRandomized(Boolean backglassRandomized) {
    this.backglassRandomized = backglassRandomized;
  }

  public Boolean getCardsDisabled() {
    return cardsDisabled;
  }

  public String getEventLog() {
    return eventLog;
  }

  public void setEventLog(String eventLog) {
    this.eventLog = eventLog;
  }

  public Boolean isCardsDisabled() {
    return cardsDisabled;
  }

  public void setCardsDisabled(Boolean cardsDisabled) {
    this.cardsDisabled = cardsDisabled;
  }

  public Long getTemplateId() {
    return templateId;
  }

  public void setTemplateId(Long templateId) {
    this.templateId = templateId;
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

  public String getPupPack() {
    return pupPack;
  }

  public void setPupPack(String pupPack) {
    this.pupPack = pupPack;
  }

  public String getUpdates() {
    return updates;
  }

  public void setUpdates(String updates) {
    this.updates = updates;
  }

  public String getNotes() {
    return notes;
  }

  public void setNotes(String notes) {
    this.notes = notes;
  }

  public boolean isVpsAutoMatched() {
    return Boolean.TRUE.equals(vpsAutoMatched);
  }

  public void setVpsAutoMatched(boolean vpsAutoMatched) {
    this.vpsAutoMatched = vpsAutoMatched;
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

  public String getTableVersion() {
    return tableVersion;
  }

  public void setTableVersion(String tableVersion) {
    this.tableVersion = tableVersion;
  }

  public String getTableName() {
    return tableName;
  }

  public void setTableName(String tableName) {
    this.tableName = tableName;
  }

  public String getAssets() {
    return assets;
  }

  public void setAssets(String assets) {
    this.assets = assets;
  }
  
  public String getScripts() {
    return scripts;
  }

  public void setScripts(String scripts) {
    this.scripts = scripts;
  }

  public String getScriptHints() {
    return scriptHints;
  }

  public void setScriptHints(String scriptHints) {
    this.scriptHints = scriptHints;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(Instant createdAt) {
    this.createdAt = createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public void setUpdatedAt(Instant updatedAt) {
    this.updatedAt = updatedAt;
  }

  public int getPupId() {
    return pupId;
  }

  public void setPupId(int pupId) {
    this.pupId = pupId;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public String getIgnoredValidations() {
    return ignoredValidations;
  }

  public void setIgnoredValidations(String ignoredValidations) {
    this.ignoredValidations = ignoredValidations;
  }

  @Nullable
  public String getHsFileName() {
    return hsFileName;
  }

  public void setHsFileName(@Nullable String hsFileName) {
    this.hsFileName = hsFileName;
  }

  @Nullable
  public String getRomName() {
    return romName;
  }

  public void setRomName(@Nullable String romName) {
    this.romName = romName;
  }

  @Nullable
  public String getScannedFiles() {
    return scannedFiles;
  }

  public void setScannedFiles(@Nullable String scannedFiles) {
    this.scannedFiles = scannedFiles;
  }

  public int getNvOffset() {
    return nvOffset;
  }

  public void setNvOffset(int nvOffset) {
    this.nvOffset = nvOffset;
  }

  public int getExtRating() {
    return extRating;
  }

  public void setExtRating(int extRating) {
    this.extRating = extRating;
  }

  public DMDPackageTypes getDMDType() {
    return dmdType;
  }

  public void setDMDType(DMDPackageTypes dmdType) {
    this.dmdType = dmdType;
  }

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
}
