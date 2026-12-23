package de.mephisto.vpin.restclient.puppacks;

/**
 * An existing folder with a PUP pack of a table: a pack can be installed next to the table and in a shared folder.
 */
public class PupPackLocation {

  public enum Type {
    /** the pupvideos folder next to the table */
    TABLE,
    /** the PUPVideos folder of the PinUP Player / PinUP Popper installation */
    PINUP,
    /** the pupvideos folder in another folder, set as PUPFolder in the VPinballX.ini */
    PUP_FOLDER
  }

  private Type type;
  private String path;
  private boolean shown;
  private boolean used;

  public PupPackLocation() {
  }

  public PupPackLocation(Type type, String path, boolean shown, boolean used) {
    this.type = type;
    this.path = path;
    this.shown = shown;
    this.used = used;
  }

  public Type getType() {
    return type;
  }

  public void setType(Type type) {
    this.type = type;
  }

  public String getPath() {
    return path;
  }

  public void setPath(String path) {
    this.path = path;
  }

  /**
   * @return true if the data of the {@link PupPackRepresentation} has been read from this folder
   */
  public boolean isShown() {
    return shown;
  }

  public void setShown(boolean shown) {
    this.shown = shown;
  }

  /**
   * @return true if the pack of this folder is played when the table runs, at most one folder is used
   */
  public boolean isUsed() {
    return used;
  }

  public void setUsed(boolean used) {
    this.used = used;
  }
}
