package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

/**
 * The tables to check before they are moved or copied to the given VPX emulator, see {@link MoveCopyCheck}.
 */
public class MoveCopyCheckDescriptor {
  private List<Integer> gameIds = new ArrayList<>();
  private int targetEmulatorId;
  /**
   * The naming of the table folders, used to look up the folders that already exist at the target.
   */
  private SubfolderNaming subfolderNaming = SubfolderNaming.TABLE_NAME;
  /**
   * Also checks the free disk space, which reads the size of all files of the tables. The other options are only used for it.
   */
  private boolean checkSpace;
  private boolean move;
  private boolean skipVPinMAMEFiles;
  private boolean exportMediasFolder;

  public List<Integer> getGameIds() {
    return gameIds;
  }

  public void setGameIds(List<Integer> gameIds) {
    this.gameIds = gameIds;
  }

  public int getTargetEmulatorId() {
    return targetEmulatorId;
  }

  public void setTargetEmulatorId(int targetEmulatorId) {
    this.targetEmulatorId = targetEmulatorId;
  }

  public SubfolderNaming getSubfolderNaming() {
    return subfolderNaming;
  }

  public void setSubfolderNaming(SubfolderNaming subfolderNaming) {
    this.subfolderNaming = subfolderNaming;
  }

  public boolean isCheckSpace() {
    return checkSpace;
  }

  public void setCheckSpace(boolean checkSpace) {
    this.checkSpace = checkSpace;
  }

  public boolean isMove() {
    return move;
  }

  public void setMove(boolean move) {
    this.move = move;
  }

  public boolean isSkipVPinMAMEFiles() {
    return skipVPinMAMEFiles;
  }

  public void setSkipVPinMAMEFiles(boolean skipVPinMAMEFiles) {
    this.skipVPinMAMEFiles = skipVPinMAMEFiles;
  }

  public boolean isExportMediasFolder() {
    return exportMediasFolder;
  }

  public void setExportMediasFolder(boolean exportMediasFolder) {
    this.exportMediasFolder = exportMediasFolder;
  }
}
