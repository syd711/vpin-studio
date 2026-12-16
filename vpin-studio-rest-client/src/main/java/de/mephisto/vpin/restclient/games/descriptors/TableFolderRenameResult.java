package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

public class TableFolderRenameResult {
  /**
   * The reason why the folder has not been renamed, null on success
   */
  private String error;
  /**
   * All tables of the folder, their game file names have been updated
   */
  private List<Integer> gameIds = new ArrayList<>();

  public String getError() {
    return error;
  }

  public void setError(String error) {
    this.error = error;
  }

  public List<Integer> getGameIds() {
    return gameIds;
  }

  public void setGameIds(List<Integer> gameIds) {
    this.gameIds = gameIds;
  }
}
