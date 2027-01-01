package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

/**
 * The result of copying the changed files of a table to its existing copy of another VPX emulator.
 */
public class TableUpdateResult {
  /**
   * The copied files, relative to the table folder of the copy if they are in it.
   */
  private List<String> updatedFiles = new ArrayList<>();
  /**
   * The files of the copy that have been kept, because they are newer than the ones of the original.
   */
  private List<String> keptFiles = new ArrayList<>();

  public List<String> getUpdatedFiles() {
    return updatedFiles;
  }

  public void setUpdatedFiles(List<String> updatedFiles) {
    this.updatedFiles = updatedFiles;
  }

  public List<String> getKeptFiles() {
    return keptFiles;
  }

  public void setKeptFiles(List<String> keptFiles) {
    this.keptFiles = keptFiles;
  }
}
