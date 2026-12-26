package de.mephisto.vpin.restclient.components;

/**
 * The folder check of a side by side VPX installation.
 */
public class NewVpxFolder {

  public enum Error {
    /** no absolute path, a file or an unknown drive */
    INVALID,
    /** the folder contains files, which are never overwritten */
    NOT_EMPTY,
    /** the folder is the one of a VPX emulator or a subfolder of it */
    INSIDE_INSTALLATION
  }

  private String folder;
  private Error error;
  private String suggestion;

  /**
   * @return the checked folder, the default one if none was given
   */
  public String getFolder() {
    return folder;
  }

  public void setFolder(String folder) {
    this.folder = folder;
  }

  /**
   * @return null if VPX can be installed into the folder
   */
  public Error getError() {
    return error;
  }

  public void setError(Error error) {
    this.error = error;
  }

  /**
   * @return an unused subfolder if the folder is not empty, null otherwise
   */
  public String getSuggestion() {
    return suggestion;
  }

  public void setSuggestion(String suggestion) {
    this.suggestion = suggestion;
  }
}
