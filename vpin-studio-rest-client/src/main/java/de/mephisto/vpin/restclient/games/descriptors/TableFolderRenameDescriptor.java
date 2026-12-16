package de.mephisto.vpin.restclient.games.descriptors;

/**
 * Renames the folder of the given table, see the VPX 10.8.1 file layout.
 */
public class TableFolderRenameDescriptor {
  private int gameId;
  private String name;

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }
}
