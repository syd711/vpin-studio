package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

public class BackupRestoreDescriptor {
  private int emulatorId = -1;
  private long archiveSourceId;
  private String filename;
  private boolean replaceExisting = true;
  /**
   * The ids of the VPX plugins to enable in the VPinballX.ini of the target, see {@link MoveCopyCheck#getDisabledPlugins()}.
   */
  private List<String> enablePlugins = new ArrayList<>();

  /**
   * @return true when an installed table with the same game file is replaced, false to install the backup as a new table
   */
  public boolean isReplaceExisting() {
    return replaceExisting;
  }

  public void setReplaceExisting(boolean replaceExisting) {
    this.replaceExisting = replaceExisting;
  }

  public String getFilename() {
    return filename;
  }

  public void setFilename(String filename) {
    this.filename = filename;
  }

  public long getArchiveSourceId() {
    return archiveSourceId;
  }

  public void setArchiveSourceId(long sourceId) {
    this.archiveSourceId = sourceId;
  }

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public List<String> getEnablePlugins() {
    return enablePlugins;
  }

  public void setEnablePlugins(List<String> enablePlugins) {
    this.enablePlugins = enablePlugins;
  }
}
