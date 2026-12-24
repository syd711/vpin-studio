package de.mephisto.vpin.restclient.games;

import java.time.OffsetDateTime;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
//TODO change to a record?
public class FrontendMediaItemRepresentation {
  private String mimeType;
  private String uri;
  private VPinScreen screen;
  private String name;
  private OffsetDateTime modificationDate;
  private long size;
  private boolean defaultItem;

  /**
   * @return true if the frontend is known to show this file, false for all files of a screen if the default is resolved by name
   */
  public boolean isDefaultItem() {
    return defaultItem;
  }

  public void setDefaultItem(boolean defaultItem) {
    this.defaultItem = defaultItem;
  }

  public long getSize() {
    return size;
  }

  public void setSize(long size) {
    this.size = size;
  }

  public OffsetDateTime getModificationDate() {
    return modificationDate;
  }

  public void setModificationDate(OffsetDateTime modificationDate) {
    this.modificationDate = modificationDate;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getMimeType() {
    return mimeType;
  }

  public void setMimeType(String mimeType) {
    this.mimeType = mimeType;
  }

  public String getUri() {
    return uri;
  }

  public void setUri(String uri) {
    this.uri = uri;
  }

  public VPinScreen getScreen() {
    return screen;
  }

  public void setScreen(VPinScreen screen) {
    this.screen = screen;
  }

  @Override
  public String toString() {
    return this.name;
  }
}
