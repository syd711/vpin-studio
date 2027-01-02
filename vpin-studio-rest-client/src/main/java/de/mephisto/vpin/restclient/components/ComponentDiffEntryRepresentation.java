package de.mephisto.vpin.restclient.components;

/**
 * A single file of a component comparison, simulation or installation: an installed file and the one of a release artifact.
 */
public class ComponentDiffEntryRepresentation {
  public static final String FILE_MATCH = "FILE_MATCH";
  public static final String SIZE_DIFF = "SIZE_DIFF";
  public static final String TARGET_FOLDER_NOT_EXIST = "TARGET_FOLDER_NOT_EXIST";
  public static final String TARGET_FILE_NOT_EXIST = "TARGET_FILE_NOT_EXIST";
  public static final String SKIPPED = "SKIPPED";

  /** the results of an installation or its simulation */
  public static final String NEW = "NEW";
  public static final String OVERWRITTEN = "OVERWRITTEN";
  public static final String KEPT = "KEPT";

  private String file;
  private String state;
  /** size of the installed file, -1 if unknown */
  private long installedSize = -1;
  /** size of the file in the release artifact, -1 if unknown */
  private long releaseSize = -1;

  public String getFile() {
    return file;
  }

  public void setFile(String file) {
    this.file = file;
  }

  public String getState() {
    return state;
  }

  public void setState(String state) {
    this.state = state;
  }

  public long getInstalledSize() {
    return installedSize;
  }

  public void setInstalledSize(long installedSize) {
    this.installedSize = installedSize;
  }

  public long getReleaseSize() {
    return releaseSize;
  }

  public void setReleaseSize(long releaseSize) {
    this.releaseSize = releaseSize;
  }

  @Override
  public String toString() {
    return state + ": " + file;
  }
}
