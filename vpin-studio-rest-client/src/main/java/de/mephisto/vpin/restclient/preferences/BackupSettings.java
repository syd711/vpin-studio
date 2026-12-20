package de.mephisto.vpin.restclient.preferences;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;

public class BackupSettings extends JsonSettings {
  private boolean directb2s = true;
  private boolean pupPack = true;
  private boolean rom = true;
  private boolean nvRam = true;
  private boolean res = true;
  private boolean vbs = true;
  private boolean frontendMedia = true;
  private boolean pov = true;
  private boolean ini = true;
  private boolean music = true;
  private boolean altSound = true;
  private boolean altColor = true;
  private boolean highscore = true;
  private boolean dmd = true;
  private boolean vpx = true;
  private boolean registryData = true;
  private boolean b2sSettings = true;
  private boolean dmdDeviceData = true;
  private boolean studioData = true;
  private int emulatorId;

  private boolean overwriteBackup = true;

  public boolean isAssetEnabled(AssetType assetType) {
      return switch (assetType) {
          case DIRECTB2S -> directb2s;
          case PUP_PACK -> pupPack;
          case NV -> nvRam;
          case RES -> res;
          case VBS -> vbs;
          case FRONTEND_MEDIA -> frontendMedia;
          case POV -> pov;
          case INI -> ini;
          case MUSIC, MUSIC_BUNDLE -> music;
          case ALT_SOUND -> altSound;
          case ALT_COLOR -> altColor;
          case DMD_PACK -> dmd;
          // the Nixie and ScoreView plugin layouts belong to the table file
          case VPX, NIX, SCV -> vpx;
          case ROM -> rom;
          // the VPinMAME / Future Pinball machine settings, packed together with the registry entries
          case CFG, BAM_CFG -> registryData;
          default -> false;
      };
  }

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public boolean isDmdDeviceData() {
    return dmdDeviceData;
  }

  public void setDmdDeviceData(boolean dmdDeviceData) {
    this.dmdDeviceData = dmdDeviceData;
  }

  public boolean isStudioData() {
    return studioData;
  }

  public void setStudioData(boolean studioData) {
    this.studioData = studioData;
  }

  public boolean isOverwriteBackup() {
    return overwriteBackup;
  }

  public void setOverwriteBackup(boolean overwriteBackup) {
    this.overwriteBackup = overwriteBackup;
  }

  public boolean isB2sSettings() {
    return b2sSettings;
  }

  public void setB2sSettings(boolean b2sSettings) {
    this.b2sSettings = b2sSettings;
  }

  public boolean isDirectb2s() {
    return directb2s;
  }

  public void setDirectb2s(boolean directb2s) {
    this.directb2s = directb2s;
  }

  public boolean isPupPack() {
    return pupPack;
  }

  public void setPupPack(boolean pupPack) {
    this.pupPack = pupPack;
  }

  public boolean isRom() {
    return rom;
  }

  public void setRom(boolean rom) {
    this.rom = rom;
  }

  public boolean isNvRam() {
    return nvRam;
  }

  public void setNvRam(boolean nvRam) {
    this.nvRam = nvRam;
  }

  public boolean isRes() {
    return res;
  }

  public void setRes(boolean res) {
    this.res = res;
  }

  public boolean isVbs() {
    return vbs;
  }

  public void setVbs(boolean vbs) {
    this.vbs = vbs;
  }

  public boolean isFrontendMedia() {
    return frontendMedia;
  }

  public void setFrontendMedia(boolean frontendMedia) {
    this.frontendMedia = frontendMedia;
  }

  public boolean isPov() {
    return pov;
  }

  public void setPov(boolean pov) {
    this.pov = pov;
  }

  public boolean isIni() {
    return ini;
  }

  public void setIni(boolean ini) {
    this.ini = ini;
  }

  public boolean isMusic() {
    return music;
  }

  public void setMusic(boolean music) {
    this.music = music;
  }

  public boolean isAltSound() {
    return altSound;
  }

  public void setAltSound(boolean altSound) {
    this.altSound = altSound;
  }

  public boolean isAltColor() {
    return altColor;
  }

  public void setAltColor(boolean altColor) {
    this.altColor = altColor;
  }

  public boolean isHighscore() {
    return highscore;
  }

  public void setHighscore(boolean highscore) {
    this.highscore = highscore;
  }

  public boolean isDmd() {
    return dmd;
  }

  public void setDmd(boolean dmd) {
    this.dmd = dmd;
  }

  public boolean isVpx() {
    return vpx;
  }

  public void setVpx(boolean vpx) {
    this.vpx = vpx;
  }

  public boolean isRegistryData() {
    return registryData;
  }

  public void setRegistryData(boolean registryData) {
    this.registryData = registryData;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.BACKUP_SETTINGS;
  }
}
