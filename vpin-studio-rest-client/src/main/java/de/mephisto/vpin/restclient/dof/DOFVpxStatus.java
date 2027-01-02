package de.mephisto.vpin.restclient.dof;

import java.util.ArrayList;
import java.util.List;

/**
 * The DOF setup of the VPX emulators that drive DOF with their own plugin (VPX 10.9, libdof).
 */
public class DOFVpxStatus {
  private List<DOFVpxConfigFolder> folders = new ArrayList<>();

  /**
   * The DirectOutput plugin of the B2S server if the B2S plugins are switched on: a table that starts the B2S server
   * then drives the output controllers twice. Null otherwise.
   */
  private String b2sDofPlugin;

  /** the names of the VPX emulators without DOF effects, because their DOF plugin is off although DOF is installed */
  private List<String> disabledEmulators = new ArrayList<>();

  public List<String> getDisabledEmulators() {
    return disabledEmulators;
  }

  public void setDisabledEmulators(List<String> disabledEmulators) {
    this.disabledEmulators = disabledEmulators;
  }

  public List<DOFVpxConfigFolder> getFolders() {
    return folders;
  }

  public void setFolders(List<DOFVpxConfigFolder> folders) {
    this.folders = folders;
  }

  public String getB2sDofPlugin() {
    return b2sDofPlugin;
  }

  public void setB2sDofPlugin(String b2sDofPlugin) {
    this.b2sDofPlugin = b2sDofPlugin;
  }
}
