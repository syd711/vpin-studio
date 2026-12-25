package de.mephisto.vpin.restclient.vr;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class VRFilesInfo {
  private File dmdDeviceIniFile;
  private File dmdDeviceIniVrFile;

  private File vPinballXIniFile;
  private File vPinballXIniVrFile;

  private String dmdDeviceIni;
  private String dmdDeviceIniVr;

  @JsonProperty("vPinballXIni")
  private String vPinballXIni;

  @JsonProperty("vPinballXIniVr")
  private String vPinballXIniVr;

  private boolean dmdDeviceIniVrAvailable;
  private boolean dmdDeviceIniVrActive;

  @JsonProperty("vPinballXIniVrAvailable")
  private boolean vPinballXIniVrAvailable;

  @JsonProperty("vPinballXIniVrActive")
  private boolean vPinballXIniVrActive;

  @JsonProperty("vPinballXIniOverridden")
  private boolean vPinballXIniOverridden;

  private List<String> dmdDeviceIniSharedWith = new ArrayList<>();

  private String dmdDeviceIniVrUsedOf;

  @JsonProperty("vPinballXIniSharedWith")
  private List<String> vPinballXIniSharedWith = new ArrayList<>();

  @JsonProperty("vPinballXIniVrUsedOf")
  private String vPinballXIniVrUsedOf;

  /**
   * @return the names of the other emulators that use the same file
   */
  public List<String> getDmdDeviceIniSharedWith() {
    return dmdDeviceIniSharedWith;
  }

  public void setDmdDeviceIniSharedWith(List<String> dmdDeviceIniSharedWith) {
    this.dmdDeviceIniSharedWith = dmdDeviceIniSharedWith;
  }

  /**
   * @return the emulator whose VR version is used in VR mode, relevant for shared files, null if there is none
   */
  public String getDmdDeviceIniVrUsedOf() {
    return dmdDeviceIniVrUsedOf;
  }

  public void setDmdDeviceIniVrUsedOf(String dmdDeviceIniVrUsedOf) {
    this.dmdDeviceIniVrUsedOf = dmdDeviceIniVrUsedOf;
  }

  /**
   * @return the names of the other emulators that use the same file
   */
  @JsonProperty("vPinballXIniSharedWith")
  public List<String> getvPinballXIniSharedWith() {
    return vPinballXIniSharedWith;
  }

  public void setvPinballXIniSharedWith(List<String> vPinballXIniSharedWith) {
    this.vPinballXIniSharedWith = vPinballXIniSharedWith;
  }

  /**
   * @return the emulator whose VR version is used in VR mode, relevant for shared files, null if there is none
   */
  @JsonProperty("vPinballXIniVrUsedOf")
  public String getvPinballXIniVrUsedOf() {
    return vPinballXIniVrUsedOf;
  }

  public void setvPinballXIniVrUsedOf(String vPinballXIniVrUsedOf) {
    this.vPinballXIniVrUsedOf = vPinballXIniVrUsedOf;
  }

  /**
   * @return true if a VR version of the DMDDevice.ini has been uploaded
   */
  public boolean isDmdDeviceIniVrAvailable() {
    return dmdDeviceIniVrAvailable;
  }

  public void setDmdDeviceIniVrAvailable(boolean dmdDeviceIniVrAvailable) {
    this.dmdDeviceIniVrAvailable = dmdDeviceIniVrAvailable;
  }

  /**
   * @return true while the VR version is in place of the DMDDevice.ini, changes then go to the DMDDevice.ini itself
   */
  public boolean isDmdDeviceIniVrActive() {
    return dmdDeviceIniVrActive;
  }

  public void setDmdDeviceIniVrActive(boolean dmdDeviceIniVrActive) {
    this.dmdDeviceIniVrActive = dmdDeviceIniVrActive;
  }

  @JsonProperty("vPinballXIniVrAvailable")
  public boolean isvPinballXIniVrAvailable() {
    return vPinballXIniVrAvailable;
  }

  public void setvPinballXIniVrAvailable(boolean vPinballXIniVrAvailable) {
    this.vPinballXIniVrAvailable = vPinballXIniVrAvailable;
  }

  @JsonProperty("vPinballXIniVrActive")
  public boolean isvPinballXIniVrActive() {
    return vPinballXIniVrActive;
  }

  public void setvPinballXIniVrActive(boolean vPinballXIniVrActive) {
    this.vPinballXIniVrActive = vPinballXIniVrActive;
  }

  /**
   * @return true if the VPinballX.ini is not replaced in VR mode (VPX 10.9+): VR is enabled in it and the values of the VR
   * version, which is optional, are set
   */
  @JsonProperty("vPinballXIniOverridden")
  public boolean isvPinballXIniOverridden() {
    return vPinballXIniOverridden;
  }

  public void setvPinballXIniOverridden(boolean vPinballXIniOverridden) {
    this.vPinballXIniOverridden = vPinballXIniOverridden;
  }

  /**
   * @return the file holding the current VR version of the DMDDevice.ini, null if there is none
   */
  @JsonIgnore
  public String getDmdDeviceIniVrEditPath() {
    if (dmdDeviceIniVrActive) {
      return dmdDeviceIni;
    }
    return dmdDeviceIniVrAvailable ? dmdDeviceIniVr : null;
  }

  /**
   * @return the file holding the current VR version of the VPinballX.ini, null if there is none
   */
  @JsonIgnore
  public String getvPinballXIniVrEditPath() {
    if (vPinballXIniVrActive && !vPinballXIniOverridden) {
      return vPinballXIni;
    }
    return vPinballXIniVrAvailable ? vPinballXIniVr : null;
  }

  @JsonIgnore
  public File getDmdDeviceIniFile() {
    return dmdDeviceIniFile;
  }

  public void setDmdDeviceIniFile(File dmdDeviceIniFile) {
    this.dmdDeviceIniFile = dmdDeviceIniFile;
  }

  @JsonIgnore
  public File getDmdDeviceIniVrFile() {
    return dmdDeviceIniVrFile;
  }

  public void setDmdDeviceIniVrFile(File dmdDeviceIniVrFile) {
    this.dmdDeviceIniVrFile = dmdDeviceIniVrFile;
  }

  @JsonIgnore
  public File getvPinballXIniFile() {
    return vPinballXIniFile;
  }

  public void setvPinballXIniFile(File vPinballXIniFile) {
    this.vPinballXIniFile = vPinballXIniFile;
  }

  @JsonIgnore
  public File getvPinballXIniVrFile() {
    return vPinballXIniVrFile;
  }

  public void setvPinballXIniVrFile(File vPinballXIniVrFile) {
    this.vPinballXIniVrFile = vPinballXIniVrFile;
  }

  public String getDmdDeviceIni() {
    return dmdDeviceIni;
  }

  public void setDmdDeviceIni(String dmdDeviceIni) {
    this.dmdDeviceIni = dmdDeviceIni;
  }

  public String getDmdDeviceIniVr() {
    return dmdDeviceIniVr;
  }

  public void setDmdDeviceIniVr(String dmdDeviceIniVr) {
    this.dmdDeviceIniVr = dmdDeviceIniVr;
  }


  public String getvPinballXIni() {
    return vPinballXIni;
  }

  public void setvPinballXIni(String vPinballXIni) {
    this.vPinballXIni = vPinballXIni;
  }

  public String getvPinballXIniVr() {
    return vPinballXIniVr;
  }

  public void setvPinballXIniVr(String vPinballXIniVr) {
    this.vPinballXIniVr = vPinballXIniVr;
  }
}
