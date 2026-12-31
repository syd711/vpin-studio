package de.mephisto.vpin.restclient.preferences;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;

import java.util.ArrayList;
import java.util.List;

public class ServerSettings extends JsonSettings {
  private boolean vpxKeepFileNames;
  private boolean vpxKeepDisplayNames;
  private boolean backupTableOnOverwrite = true;
  private boolean keepVbsFiles = true;
  private boolean keepModificationDate = false;
  /** Copies the ROM, NVRAM, ... of new and replaced tables in their own folder from the shared VPinMAME folder */
  private boolean copySharedRomFiles = true;
  private boolean useSubfolders = false;
  /** The default naming of the table folders created by uploads and by moving or copying tables */
  private SubfolderNaming subfolderNaming = SubfolderNaming.TABLE_NAME;
  private boolean launchPopperOnExit = false;
  private boolean highscoreMonitorEnabled = false;
  private int volume = 0;
  private boolean initialMute = false;
  private String mappingVpsTableId = "WEBGameID";
  private String mappingVpsTableVersionId = "CUSTOM3";
  private String mappingHsFileName = "CUSTOM4";
  private String mappingPatchVersion = "CUSTOM5";
  private boolean stickyKeysEnabled = true;
  private int startupDelay = 0;

  /** When virtual DMD is disabled, disable DMD in DmdDevice.ini */
  private boolean disableDmdViaIni = false;
  /** When virtual DMD is disabled, turn external dmd off in VpinMame */
  private boolean disableDmdInMame = true;
  /** For alphanumeric DMD, turn off backglass scores rendering */
  private boolean disableBackglassScore = true;

  /** Only read to migrate the value of older versions, see {@link MediasFolderSettings} */
  private List<Integer> mediasFolderEmulatorIds = new ArrayList<>();

  public List<Integer> getMediasFolderEmulatorIds() {
    return mediasFolderEmulatorIds;
  }

  public void setMediasFolderEmulatorIds(List<Integer> mediasFolderEmulatorIds) {
    this.mediasFolderEmulatorIds = mediasFolderEmulatorIds != null ? mediasFolderEmulatorIds : new ArrayList<>();
  }

  public int getStartupDelay() {
    return startupDelay;
  }

  public void setStartupDelay(int startupDelay) {
    this.startupDelay = startupDelay;
  }

  public boolean isInitialMute() {
    return initialMute;
  }

  public void setInitialMute(boolean initialMute) {
    this.initialMute = initialMute;
  }

  public boolean isStickyKeysEnabled() {
    return stickyKeysEnabled;
  }

  public void setStickyKeysEnabled(boolean stickyKeysEnabled) {
    this.stickyKeysEnabled = stickyKeysEnabled;
  }

  public boolean isKeepModificationDate() {
    return keepModificationDate;
  }

  public void setKeepModificationDate(boolean keepModificationDate) {
    this.keepModificationDate = keepModificationDate;
  }

  public boolean isCopySharedRomFiles() {
    return copySharedRomFiles;
  }

  public void setCopySharedRomFiles(boolean copySharedRomFiles) {
    this.copySharedRomFiles = copySharedRomFiles;
  }

  public boolean isHighscoreMonitorEnabled() {
    return highscoreMonitorEnabled;
  }

  public void setHighscoreMonitorEnabled(boolean highscoreMonitorEnabled) {
    this.highscoreMonitorEnabled = highscoreMonitorEnabled;
  }

  public SubfolderNaming getSubfolderNaming() {
    return subfolderNaming;
  }

  public void setSubfolderNaming(SubfolderNaming subfolderNaming) {
    this.subfolderNaming = subfolderNaming != null ? subfolderNaming : SubfolderNaming.TABLE_NAME;
  }

  public boolean isUseSubfolders() {
    return useSubfolders;
  }

  public void setUseSubfolders(boolean useSubfolders) {
    this.useSubfolders = useSubfolders;
  }

  public int getVolume() {
    return volume;
  }

  public void setVolume(int volume) {
    this.volume = volume;
  }

  public boolean isKeepVbsFiles() {
    return keepVbsFiles;
  }

  public void setKeepVbsFiles(boolean keepVbsFiles) {
    this.keepVbsFiles = keepVbsFiles;
  }

  public boolean isBackupTableOnOverwrite() {
    return backupTableOnOverwrite;
  }

  public void setBackupTableOnOverwrite(boolean backupTableOnOverwrite) {
    this.backupTableOnOverwrite = backupTableOnOverwrite;
  }

  public String getMappingVpsTableVersionId() {
    return mappingVpsTableVersionId;
  }

  public void setMappingVpsTableVersionId(String mappingVpsTableVersionId) {
    this.mappingVpsTableVersionId = mappingVpsTableVersionId;
  }

  public String getMappingVpsTableId() {
    return mappingVpsTableId;
  }

  public void setMappingVpsTableId(String mappingVpsTableId) {
    this.mappingVpsTableId = mappingVpsTableId;
  }

  public String getMappingPatchVersion() {
    return mappingPatchVersion;
  }

  public void setMappingPatchVersion(String mappingPatchVersion) {
    this.mappingPatchVersion = mappingPatchVersion;
  }

  public String getMappingHsFileName() {
    return mappingHsFileName;
  }

  public void setMappingHsFileName(String mappingHsFileName) {
    this.mappingHsFileName = mappingHsFileName;
  }

  public boolean isLaunchPopperOnExit() {
    return launchPopperOnExit;
  }

  public void setLaunchPopperOnExit(boolean launchPopperOnExit) {
    this.launchPopperOnExit = launchPopperOnExit;
  }

  public boolean isVpxKeepFileNames() {
    return vpxKeepFileNames;
  }

  public void setVpxKeepFileNames(boolean vpxKeepFileNames) {
    this.vpxKeepFileNames = vpxKeepFileNames;
  }

  public boolean isVpxKeepDisplayNames() {
    return vpxKeepDisplayNames;
  }

  public void setVpxKeepDisplayNames(boolean vpxKeepDisplayNames) {
    this.vpxKeepDisplayNames = vpxKeepDisplayNames;
  }

  public boolean isDisableDmdViaIni() {
    return disableDmdViaIni;
  }

  public void setDisableDmdViaIni(boolean disableDmdViaIni) {
    this.disableDmdViaIni = disableDmdViaIni;
  }

  public boolean isDisableDmdInMame() {
    return disableDmdInMame;
  }

  public void setDisableDmdInMame(boolean disableDmdInMame) {
    this.disableDmdInMame = disableDmdInMame;
  }

  public boolean isDisableBackglassScore() {
    return disableBackglassScore;
  }

  public void setDisableBackglassScore(boolean disableBackglassScore) {
    this.disableBackglassScore = disableBackglassScore;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.SERVER_SETTINGS;
  }
}
