package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

/**
 * The result of checking tables before they are moved or copied to another VPX emulator: things the user has to set
 * up by hand on the target (VPX 10.8.1/10.9 plugins, PUP pack screens, ...) and which optional steps are available.
 */
public class MoveCopyCheck {
  /**
   * The VPMKeys.vbs (coin door switches) of the source installation differs from the one of the target installation.
   */
  private boolean coinDoorSettingsDiffer;
  private List<MoveCopyHint> hints = new ArrayList<>();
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

  public List<MoveCopyHint> getHints() {
    return hints;
  }

  public void setHints(List<MoveCopyHint> hints) {
    this.hints = hints;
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
