package de.mephisto.vpin.server.roms;

import de.mephisto.vpin.connectors.vps.matcher.ScriptHints;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ScanResult {
  
  private int nvOffset = 0;

  private String rom;
  private String gameName;
  private String hsFileName;
  private String someTextFile;
  private String tableName;
  private String pupPackName;
  private boolean foundControllerStop = false;
  private boolean foundTableExit = false;
  private boolean vpinSpa = false;
  private boolean vrRoomSupport = false;
  private boolean vrRoomDisabled = false;

  private String dmdType;
  private String dmdGameName;
  private String dmdProjectFolder;

  /**
   * Scan state only: music subfolder set by a script variable like MusicDirectory = GetMusicFolder & "\Folder"
   */
  private String musicSubFolder;

  public String getMusicSubFolder() {
    return musicSubFolder;
  }

  public void setMusicSubFolder(String musicSubFolder) {
    this.musicSubFolder = musicSubFolder;
  }

  /**
   * What the script tells about the VPS entry of the table, null if the script could not be read
   */
  private ScriptHints scriptHints;

  @Nullable
  public ScriptHints getScriptHints() {
    return scriptHints;
  }

  public void setScriptHints(@Nullable ScriptHints scriptHints) {
    this.scriptHints = scriptHints;
  }

  private List<String> assets = new ArrayList<>();
  private List<String> scripts = new ArrayList<>();

  public boolean isVrRoomSupport() {
    return vrRoomSupport;
  }

  public void setVrRoomSupport(boolean vrRoomSupport) {
    this.vrRoomSupport = vrRoomSupport;
  }

  public boolean isVrRoomDisabled() {
    return vrRoomDisabled;
  }

  public void setVrRoomDisabled(boolean vrRoomDisabled) {
    this.vrRoomDisabled = vrRoomDisabled;
  }

  public boolean isFoundTableExit() {
    return foundTableExit;
  }

  public void setFoundTableExit(boolean foundTableExit) {
    this.foundTableExit = foundTableExit;
  }

  public boolean isFoundControllerStop() {
    return foundControllerStop;
  }

  public void setFoundControllerStop(boolean foundControllerStop) {
    this.foundControllerStop = foundControllerStop;
  }

  public String getPupPackName() {
    return pupPackName;
  }

  public void setPupPackName(String pupPackName) {
    this.pupPackName = pupPackName;
  }

  public String getSomeTextFile() {
    return someTextFile;
  }

  public void setSomeTextFile(String someTextFile) {
    this.someTextFile = someTextFile;
  }

  public String getTableName() {
    return tableName;
  }

  public void setTableName(String tableName) {
    this.tableName = tableName;
  }

  public List<String> getAssets() {
    return assets;
  }

  public void setAssets(List<String> assets) {
    this.assets = assets;
  }

  /**
   * @return true if the script uses VPinSPA.Controller, the PinMAME for Spinball tables
   */
  public boolean isVpinSpa() {
    return vpinSpa;
  }

  public void setVpinSpa(boolean vpinSpa) {
    this.vpinSpa = vpinSpa;
  }

  public List<String> getScripts() {
    return scripts;
  }

  public void addScript(String script) {
    this.scripts.add(script);
  }

  public String getHsFileName() {
    return hsFileName;
  }

  public void setHsFileName(String hsFileName) {
    while (hsFileName != null && hsFileName.contains("\\")) {
      hsFileName = hsFileName.substring(hsFileName.indexOf("\\") + 1);
    }
    this.hsFileName = hsFileName;
  }

  public int getNvOffset() {
    return nvOffset;
  }

  public void setNvOffset(int nvOffset) {
    this.nvOffset = nvOffset;
  }

  public String getGameName() {
    return gameName;
  }

  public void setGameName(String gameName) {
    this.gameName = gameName;
  }

  @Nullable
  public String getRom() {
    return rom;
  }

  public void setRom(@Nullable String rom) {
    this.rom = rom;
  }

  public String getDMDType() {
    return dmdType;
  }

  public void setDMDType(String dmdType) {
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

  public boolean isScanComplete() {
    return this.nvOffset > 0 && this.rom != null && hsFileName != null;
  }
}
