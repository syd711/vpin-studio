package de.mephisto.vpin.restclient.doftester;

import java.util.ArrayList;
import java.util.List;

public class ToySummary {
  private List<DOFToy> toys = new ArrayList<>();
  private String error;
  private boolean dofMapped;
  /** the VPX emulator whose DOF plugin (libdof) is tested, null for the DirectOutput Framework */
  private String libDofEmulator;

  public String getLibDofEmulator() {
    return libDofEmulator;
  }

  public void setLibDofEmulator(String libDofEmulator) {
    this.libDofEmulator = libDofEmulator;
  }

  public boolean isDofMapped() {
    return dofMapped;
  }

  public void setDofMapped(boolean dofMapped) {
    this.dofMapped = dofMapped;
  }

  public String getError() {
    return error;
  }

  public void setError(String error) {
    this.error = error;
  }

  public List<DOFToy> getToys() {
    return toys;
  }

  public void setToys(List<DOFToy> toys) {
    this.toys = toys;
  }
}
