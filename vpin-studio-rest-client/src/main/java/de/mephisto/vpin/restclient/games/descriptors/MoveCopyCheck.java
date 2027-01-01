package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The result of checking tables before they are moved, copied or restored to a VPX emulator: which optional steps are
 * available and what the user should know to decide about them. Permanent problems of a table with VPX 10.9 are reported
 * by the table validation, see {@link de.mephisto.vpin.restclient.validation.Vpx109Issue}.
 */
public class MoveCopyCheck {
  /**
   * The VPMKeys.vbs (coin door switches) of the source installation differs from the one of the target installation.
   */
  private boolean coinDoorSettingsDiffer;
  /**
   * The ids of the plugins the tables need, but which are not enabled in the VPinballX.ini of the target.
   */
  private List<String> disabledPlugins = new ArrayList<>();
  /**
   * The VPinballX.ini of the target does not exist yet, so the {@link #disabledPlugins} can not be enabled.
   */
  private boolean vpxIniMissing;
  /**
   * The target emulator has no media folder in the frontend, the frontend media can not be copied there.
   */
  private boolean mediaFolderMissing;
  /**
   * The names of the tables whose ALT sound or colorization is not found by the plugins of VPX 10.9 if the VPinMAME
   * files are skipped, because it stays in the VPinMAME folder.
   */
  private List<String> skippedAssetTables = new ArrayList<>();
  /**
   * The names of the tables with files whose path is longer than {@link #maxPathLength} at the target.
   */
  private List<String> longPathTables = new ArrayList<>();
  private int maxPathLength;
  /**
   * The ids of the tables whose folder already exists at the target (VPX 10.8.1/10.9 layout only), the user has to
   * confirm that the files are copied into it and overwrite the existing ones.
   */
  private List<Integer> existingFolderGameIds = new ArrayList<>();
  /**
   * The names of these folders, relative to the tables folder of the target.
   */
  private List<String> existingFolders = new ArrayList<>();
  /**
   * The full path of the table file at the target for each naming of the table folder, only set for a single table.
   */
  private Map<SubfolderNaming, String> targetFiles = new LinkedHashMap<>();
  /**
   * The full path of the table file at the target if no subfolder is created, only set for a single table and targets
   * where the subfolder is optional.
   */
  private String targetFileWithoutSubfolder;
  /**
   * The names of the playlists with an SQL query that selects the tables of the source emulator, but not the ones of the
   * target: moved tables would disappear from them.
   */
  private List<String> sqlPlaylists = new ArrayList<>();
  /**
   * The ids of the {@link #existingFolderGameIds} whose table is registered with the target emulator under the same file
   * name: instead of overwriting everything, only the files changed since can be copied.
   */
  private List<Integer> updatableGameIds = new ArrayList<>();
  /**
   * The drives without enough free space, only set if requested, see {@link MoveCopyCheckDescriptor#isCheckSpace()}.
   */
  private List<MissingSpace> missingSpace = new ArrayList<>();

  /**
   * @param drive    the root of the drive, e.g. "C:\\"
   * @param required the estimated size of the files in bytes
   * @param free     the free space in bytes
   */
  public record MissingSpace(String drive, long required, long free) {
  }

  public List<String> getSqlPlaylists() {
    return sqlPlaylists;
  }

  public void setSqlPlaylists(List<String> sqlPlaylists) {
    this.sqlPlaylists = sqlPlaylists;
  }

  public List<Integer> getUpdatableGameIds() {
    return updatableGameIds;
  }

  public void setUpdatableGameIds(List<Integer> updatableGameIds) {
    this.updatableGameIds = updatableGameIds;
  }

  public List<MissingSpace> getMissingSpace() {
    return missingSpace;
  }

  public void setMissingSpace(List<MissingSpace> missingSpace) {
    this.missingSpace = missingSpace;
  }

  public boolean isCoinDoorSettingsDiffer() {
    return coinDoorSettingsDiffer;
  }

  public void setCoinDoorSettingsDiffer(boolean coinDoorSettingsDiffer) {
    this.coinDoorSettingsDiffer = coinDoorSettingsDiffer;
  }

  public List<String> getDisabledPlugins() {
    return disabledPlugins;
  }

  public void setDisabledPlugins(List<String> disabledPlugins) {
    this.disabledPlugins = disabledPlugins;
  }

  public boolean isVpxIniMissing() {
    return vpxIniMissing;
  }

  public void setVpxIniMissing(boolean vpxIniMissing) {
    this.vpxIniMissing = vpxIniMissing;
  }

  public boolean isMediaFolderMissing() {
    return mediaFolderMissing;
  }

  public void setMediaFolderMissing(boolean mediaFolderMissing) {
    this.mediaFolderMissing = mediaFolderMissing;
  }

  public List<String> getSkippedAssetTables() {
    return skippedAssetTables;
  }

  public void setSkippedAssetTables(List<String> skippedAssetTables) {
    this.skippedAssetTables = skippedAssetTables;
  }

  public List<String> getLongPathTables() {
    return longPathTables;
  }

  public void setLongPathTables(List<String> longPathTables) {
    this.longPathTables = longPathTables;
  }

  public int getMaxPathLength() {
    return maxPathLength;
  }

  public void setMaxPathLength(int maxPathLength) {
    this.maxPathLength = maxPathLength;
  }

  public List<Integer> getExistingFolderGameIds() {
    return existingFolderGameIds;
  }

  public void setExistingFolderGameIds(List<Integer> existingFolderGameIds) {
    this.existingFolderGameIds = existingFolderGameIds;
  }

  public List<String> getExistingFolders() {
    return existingFolders;
  }

  public void setExistingFolders(List<String> existingFolders) {
    this.existingFolders = existingFolders;
  }

  public Map<SubfolderNaming, String> getTargetFiles() {
    return targetFiles;
  }

  public void setTargetFiles(Map<SubfolderNaming, String> targetFiles) {
    this.targetFiles = targetFiles;
  }

  public String getTargetFileWithoutSubfolder() {
    return targetFileWithoutSubfolder;
  }

  public void setTargetFileWithoutSubfolder(String targetFileWithoutSubfolder) {
    this.targetFileWithoutSubfolder = targetFileWithoutSubfolder;
  }
}
