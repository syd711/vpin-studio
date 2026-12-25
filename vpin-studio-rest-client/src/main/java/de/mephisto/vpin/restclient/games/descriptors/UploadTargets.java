package de.mephisto.vpin.restclient.games.descriptors;

/**
 * The folders the server installs the uploaded assets of a table into. They depend on the VPX version, the folder of the
 * table and the VPX plugin settings. A folder is null if it can not be resolved, e.g. because the table has no ROM.
 */
public class UploadTargets {
  private String tableFolder;
  private String altSoundFolder;
  private String serumFolder;
  private String vniFolder;
  private String musicFolder;
  private String romFolder;
  private String nvRamFolder;
  private String cfgFolder;
  private String pupPackFolder;

  public String getTableFolder() {
    return tableFolder;
  }

  public void setTableFolder(String tableFolder) {
    this.tableFolder = tableFolder;
  }

  public String getAltSoundFolder() {
    return altSoundFolder;
  }

  public void setAltSoundFolder(String altSoundFolder) {
    this.altSoundFolder = altSoundFolder;
  }

  public String getSerumFolder() {
    return serumFolder;
  }

  public void setSerumFolder(String serumFolder) {
    this.serumFolder = serumFolder;
  }

  public String getVniFolder() {
    return vniFolder;
  }

  public void setVniFolder(String vniFolder) {
    this.vniFolder = vniFolder;
  }

  public String getMusicFolder() {
    return musicFolder;
  }

  public void setMusicFolder(String musicFolder) {
    this.musicFolder = musicFolder;
  }

  public String getRomFolder() {
    return romFolder;
  }

  public void setRomFolder(String romFolder) {
    this.romFolder = romFolder;
  }

  public String getNvRamFolder() {
    return nvRamFolder;
  }

  public void setNvRamFolder(String nvRamFolder) {
    this.nvRamFolder = nvRamFolder;
  }

  public String getCfgFolder() {
    return cfgFolder;
  }

  public void setCfgFolder(String cfgFolder) {
    this.cfgFolder = cfgFolder;
  }

  public String getPupPackFolder() {
    return pupPackFolder;
  }

  public void setPupPackFolder(String pupPackFolder) {
    this.pupPackFolder = pupPackFolder;
  }
}
