package de.mephisto.vpin.restclient.dof;

/**
 * The "directoutputconfig" folder of a VPX emulator with the DOF plugin (libdof) enabled. VPX 10.9 reads the DOF
 * config from there, not from the DOF installation folder.
 */
public class DOFVpxConfigFolder {

  public enum Status {
    /** the config files are the same as in the DOF installation, or there is no DOF installation to compare with */
    OK,
    /** there are no config files in the folder (yet) */
    MISSING,
    /** the config files differ from the ones of the DOF installation */
    OUTDATED,
    /** the folder set as [Plugin.DOF] DOFPath does not exist, the synchronization does not create it */
    BASE_FOLDER_MISSING
  }

  private int emulatorId;
  private String emulatorName;
  private String folder;
  /** true if set by [Plugin.DOF] DOFPath, otherwise the folder of the VPinballX.ini */
  private boolean dofPathSet;
  private Status status;

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public String getEmulatorName() {
    return emulatorName;
  }

  public void setEmulatorName(String emulatorName) {
    this.emulatorName = emulatorName;
  }

  public String getFolder() {
    return folder;
  }

  public void setFolder(String folder) {
    this.folder = folder;
  }

  public boolean isDofPathSet() {
    return dofPathSet;
  }

  public void setDofPathSet(boolean dofPathSet) {
    this.dofPathSet = dofPathSet;
  }

  public Status getStatus() {
    return status;
  }

  public void setStatus(Status status) {
    this.status = status;
  }
}
