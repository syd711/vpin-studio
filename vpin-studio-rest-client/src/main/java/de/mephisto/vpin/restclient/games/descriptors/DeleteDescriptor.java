package de.mephisto.vpin.restclient.games.descriptors;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class DeleteDescriptor {
  private boolean deleteTable = true;
  private boolean deleteDirectB2s = true;
  private boolean deleteFromFrontend = true;
  private boolean deletePupPack = false;
  private boolean deleteDMDs = true;
  private boolean deleteHighscores = true;
  private boolean deleteMusic = false;
  private boolean deleteAltSound = false;
  private boolean deleteAltColor = false;
  private boolean deleteCfg = false;
  private boolean deleteRom = false;
  private boolean deleteBAMCfg = true;
  private boolean deletePov = true;
  private boolean deleteRes = true;
  private boolean deleteIni = true;
  private boolean deleteVbs = true;
  private boolean deletePinVol = true;
  private boolean deleteAlias = true;
  private boolean deleteB2STableSettings = true;
  private boolean deleteDMDDeviceIni = true;

  public boolean isDeleteRom() {
    return deleteRom;
  }

  public void setDeleteRom(boolean deleteRom) {
    this.deleteRom = deleteRom;
  }

  public boolean isDeleteAlias() {
    return deleteAlias;
  }

  public void setDeleteAlias(boolean deleteAlias) {
    this.deleteAlias = deleteAlias;
  }

  public boolean isDeleteB2STableSettings() {
    return deleteB2STableSettings;
  }

  public void setDeleteB2STableSettings(boolean deleteB2STableSettings) {
    this.deleteB2STableSettings = deleteB2STableSettings;
  }

  public boolean isDeleteDMDDeviceIni() {
    return deleteDMDDeviceIni;
  }

  public void setDeleteDMDDeviceIni(boolean deleteDMDDeviceIni) {
    this.deleteDMDDeviceIni = deleteDMDDeviceIni;
  }

  private boolean keepAssets = false;

  public boolean isDeleteBAMCfg() {
    return deleteBAMCfg;
  }

  public void setDeleteBAMCfg(boolean deleteBAMCfg) {
    this.deleteBAMCfg = deleteBAMCfg;
  }

  public boolean isDeletePinVol() {
    return deletePinVol;
  }

  public void setDeletePinVol(boolean deletePinVol) {
    this.deletePinVol = deletePinVol;
  }

  public boolean isKeepAssets() {
    return keepAssets;
  }

  public void setKeepAssets(boolean keepAssets) {
    this.keepAssets = keepAssets;
  }

  public boolean isDeleteCfg() {
    return deleteCfg;
  }

  public void setDeleteCfg(boolean deleteCfg) {
    this.deleteCfg = deleteCfg;
  }

  public boolean isDeletePov() {
    return deletePov;
  }

  public void setDeletePov(boolean deletePov) {
    this.deletePov = deletePov;
  }

  public boolean isDeleteRes() {
    return deleteRes;
  }

  public void setDeleteRes(boolean deleteRes) {
    this.deleteRes = deleteRes;
  }

  public boolean isDeleteIni() {
    return deleteIni;
  }

  public void setDeleteIni(boolean deleteIni) {
    this.deleteIni = deleteIni;
  }

  public boolean isDeleteVbs() {
    return deleteVbs;
  }

  public void setDeleteVbs(boolean deleteVbs) {
    this.deleteVbs = deleteVbs;
  }

  private List<Integer> gameIds = new ArrayList<>();

  public List<Integer> getGameIds() {
    return gameIds;
  }

  public void setGameIds(List<Integer> gameIds) {
    this.gameIds = gameIds;
  }

  /**
   * All tables of the user's selection. The client deletes them one by one (one game id per request), the server
   * must not keep the ROM files of a table because of another table that is deleted together with it.
   */
  private List<Integer> selectionIds = new ArrayList<>();

  public List<Integer> getSelectionIds() {
    return selectionIds;
  }

  public void setSelectionIds(List<Integer> selectionIds) {
    this.selectionIds = selectionIds;
  }

  /**
   * @return true if the option is selected and tables of the given emulator type have that part
   */
  public boolean isEnabled(DeleteOption option, @Nullable EmulatorType emulatorType) {
    return option.isSelected(this) && option.isSupported(emulatorType);
  }

  public boolean isDeleteAltColor() {
    return deleteAltColor;
  }

  public void setDeleteAltColor(boolean deleteAltColor) {
    this.deleteAltColor = deleteAltColor;
  }

  public boolean isDeleteTable() {
    return deleteTable;
  }

  public void setDeleteTable(boolean deleteTable) {
    this.deleteTable = deleteTable;
  }

  public boolean isDeleteDirectB2s() {
    return deleteDirectB2s;
  }

  public void setDeleteDirectB2s(boolean deleteDirectB2s) {
    this.deleteDirectB2s = deleteDirectB2s;
  }

  public boolean isDeleteFromFrontend() {
    return deleteFromFrontend;
  }

  public void setDeleteFromFrontend(boolean deleteFromFrontend) {
    this.deleteFromFrontend = deleteFromFrontend;
  }

  public boolean isDeletePupPack() {
    return deletePupPack;
  }

  public void setDeletePupPack(boolean deletePupPack) {
    this.deletePupPack = deletePupPack;
  }

  public boolean isDeleteDMDs() {
    return deleteDMDs;
  }

  public void setDeleteDMDs(boolean deleteDMDs) {
    this.deleteDMDs = deleteDMDs;
  }

  public boolean isDeleteHighscores() {
    return deleteHighscores;
  }

  public void setDeleteHighscores(boolean deleteHighscores) {
    this.deleteHighscores = deleteHighscores;
  }

  public boolean isDeleteMusic() {
    return deleteMusic;
  }

  public void setDeleteMusic(boolean deleteMusic) {
    this.deleteMusic = deleteMusic;
  }

  public boolean isDeleteAltSound() {
    return deleteAltSound;
  }

  public void setDeleteAltSound(boolean deleteAltSound) {
    this.deleteAltSound = deleteAltSound;
  }

  /**
   * True if nothing that is stored inside the table folder is kept. With the per table file structure,
   * the folder holds the table, ROM, NVRAM, config, music, altsound, colorization, DMD and highscore files,
   * so the whole folder can go. The frontend entry, the PUP pack and the shared settings live elsewhere.
   */
  @JsonIgnore
  public boolean isDeleteTableFolder() {
    return deleteTable && deleteDirectB2s && deleteIni && deleteVbs && deletePov && deleteRes
        && deleteRom && deleteCfg && deleteHighscores && deleteMusic && deleteAltSound && deleteAltColor && deleteDMDs;
  }
}
