package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

public class MoveCopyDescriptor {
  private int gameId;
  private int targetEmulatorId;
  private boolean move;
  private boolean createSubfolder;
  private SubfolderNaming subfolderNaming = SubfolderNaming.TABLE_NAME;
  private boolean skipVPinMAMEFiles;
  /**
   * Copies VPMKeys.vbs (coin door switches, VPX 10.9 has no ini setting for them) of the source installation into
   * the scripts folder of the target installation.
   */
  private boolean copyCoinDoorSettings;
  /**
   * Copies the frontend media into the medias folder of the table (VPX 10.8.1 layout), as "(Type) name.ext".
   */
  private boolean exportMediasFolder;
  /**
   * VPX 10.8.1/10.9 layout: the table folder already exists at the target, the files are copied into it and overwrite
   * the existing ones. Otherwise a new folder with a unique name is created.
   */
  private boolean overwriteExistingFolder;
  /**
   * The ids of the VPX plugins to enable in the VPinballX.ini of the target, see {@link MoveCopyCheck#getDisabledPlugins()}.
   */
  private List<String> enablePlugins = new ArrayList<>();
  /**
   * Only for a move: the target emulator is added to the SQL playlists of the frontend that select the tables of the
   * source emulator, see {@link MoveCopyCheck#getSqlPlaylists()}.
   */
  private boolean extendSqlPlaylists;

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public int getTargetEmulatorId() {
    return targetEmulatorId;
  }

  public void setTargetEmulatorId(int targetEmulatorId) {
    this.targetEmulatorId = targetEmulatorId;
  }

  public boolean isMove() {
    return move;
  }

  public void setMove(boolean move) {
    this.move = move;
  }

  public boolean isCreateSubfolder() {
    return createSubfolder;
  }

  public void setCreateSubfolder(boolean createSubfolder) {
    this.createSubfolder = createSubfolder;
  }

  public SubfolderNaming getSubfolderNaming() {
    return subfolderNaming;
  }

  public void setSubfolderNaming(SubfolderNaming subfolderNaming) {
    this.subfolderNaming = subfolderNaming;
  }

  public boolean isSkipVPinMAMEFiles() {
    return skipVPinMAMEFiles;
  }

  public void setSkipVPinMAMEFiles(boolean skipVPinMAMEFiles) {
    this.skipVPinMAMEFiles = skipVPinMAMEFiles;
  }

  public boolean isCopyCoinDoorSettings() {
    return copyCoinDoorSettings;
  }

  public void setCopyCoinDoorSettings(boolean copyCoinDoorSettings) {
    this.copyCoinDoorSettings = copyCoinDoorSettings;
  }

  public boolean isExportMediasFolder() {
    return exportMediasFolder;
  }

  public void setExportMediasFolder(boolean exportMediasFolder) {
    this.exportMediasFolder = exportMediasFolder;
  }

  public boolean isOverwriteExistingFolder() {
    return overwriteExistingFolder;
  }

  public void setOverwriteExistingFolder(boolean overwriteExistingFolder) {
    this.overwriteExistingFolder = overwriteExistingFolder;
  }

  public List<String> getEnablePlugins() {
    return enablePlugins;
  }

  public void setEnablePlugins(List<String> enablePlugins) {
    this.enablePlugins = enablePlugins;
  }

  public boolean isExtendSqlPlaylists() {
    return extendSqlPlaylists;
  }

  public void setExtendSqlPlaylists(boolean extendSqlPlaylists) {
    this.extendSqlPlaylists = extendSqlPlaylists;
  }
}
