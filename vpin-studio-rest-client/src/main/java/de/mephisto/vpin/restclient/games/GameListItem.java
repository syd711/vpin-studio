package de.mephisto.vpin.restclient.games;

public class GameListItem {
  private String name;
  private String fileName;
  private long fileSize;
  private int emuId;
  /**
   * The path of the game file relative to the games folder of the emulator, e.g. "Twister (Sega 1996)/Twister.vpx"
   */
  private String gameFileName;
  /**
   * The folder of the game file relative to the games folder, e.g. "Twister (Sega 1996)", null on the root level
   */
  private String folder;
  /**
   * True if the folder of the game file uses the VPX 10.8.1 file layout (the "pinmame" folder exists next to it)
   */
  private boolean perTableLayout;

  public String getGameFileName() {
    return gameFileName;
  }

  public void setGameFileName(String gameFileName) {
    this.gameFileName = gameFileName;
  }

  public String getFolder() {
    return folder;
  }

  public void setFolder(String folder) {
    this.folder = folder;
  }

  public boolean isPerTableLayout() {
    return perTableLayout;
  }

  public void setPerTableLayout(boolean perTableLayout) {
    this.perTableLayout = perTableLayout;
  }

  public long getFileSize() {
    return fileSize;
  }

  public void setFileSize(long fileSize) {
    this.fileSize = fileSize;
  }

  public String getFileName() {
    return fileName;
  }

  public void setFileName(String fileName) {
    this.fileName = fileName;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public int getEmuId() {
    return emuId;
  }

  public void setEmuId(int emuId) {
    this.emuId = emuId;
  }
}
