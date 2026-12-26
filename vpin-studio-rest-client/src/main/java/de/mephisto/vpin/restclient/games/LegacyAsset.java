package de.mephisto.vpin.restclient.games;

import de.mephisto.vpin.restclient.frontend.VPinScreen;

/**
 * Files of a VPX 10.8 installation that are missing for a VPX 10.9 table and can be copied to it.
 */
public class LegacyAsset {
  /**
   * Identifies the asset of the table, the paths are never sent back to the server.
   */
  private String id;
  private LegacyAssetType type;
  /**
   * Only set for {@link LegacyAssetType#MEDIA}
   */
  private VPinScreen screen;
  private String source;
  private String target;
  private int fileCount;
  private long size;

  public String getId() {
    return id;
  }

  public void setId(String id) {
    this.id = id;
  }

  public LegacyAssetType getType() {
    return type;
  }

  public void setType(LegacyAssetType type) {
    this.type = type;
  }

  public VPinScreen getScreen() {
    return screen;
  }

  public void setScreen(VPinScreen screen) {
    this.screen = screen;
  }

  public String getSource() {
    return source;
  }

  public void setSource(String source) {
    this.source = source;
  }

  public String getTarget() {
    return target;
  }

  public void setTarget(String target) {
    this.target = target;
  }

  public int getFileCount() {
    return fileCount;
  }

  public void setFileCount(int fileCount) {
    this.fileCount = fileCount;
  }

  public long getSize() {
    return size;
  }

  public void setSize(long size) {
    this.size = size;
  }
}
