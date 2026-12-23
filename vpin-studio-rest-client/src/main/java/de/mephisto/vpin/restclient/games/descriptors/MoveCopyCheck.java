package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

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
}
