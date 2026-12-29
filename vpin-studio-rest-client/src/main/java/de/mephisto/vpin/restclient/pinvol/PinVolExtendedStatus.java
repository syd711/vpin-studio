package de.mephisto.vpin.restclient.pinvol;

import java.util.ArrayList;
import java.util.List;

/**
 * The state of the experimental PinVol (Ltek), https://github.com/Ltek/PinVol: a fork of PinVol that is told the running table
 * by the PinVolLink plugin of VPX 10.9 and by the Studio.
 */
public class PinVolExtendedStatus {
  /** false if the server does not run on Windows */
  private boolean supported;
  /** true if the PinVol.exe used by the Studio is PinVol (Ltek) */
  private boolean active;
  /** the folder of the PinVol.exe used by the Studio */
  private String folder;
  /** null if it is not active */
  private String installedVersion;
  /** null if it could not be loaded, see {@link #getLatestVersionError()} */
  private String latestVersion;
  private String latestVersionError;
  private boolean updateAvailable;
  private PinVolExtendedSettings settings = new PinVolExtendedSettings();
  /** only after an installation: why the PinVolLink plugin could not be installed, one entry per emulator */
  private List<String> pluginErrors = new ArrayList<>();

  public boolean isSupported() {
    return supported;
  }

  public void setSupported(boolean supported) {
    this.supported = supported;
  }

  public boolean isActive() {
    return active;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  public String getFolder() {
    return folder;
  }

  public void setFolder(String folder) {
    this.folder = folder;
  }

  public String getInstalledVersion() {
    return installedVersion;
  }

  public void setInstalledVersion(String installedVersion) {
    this.installedVersion = installedVersion;
  }

  public String getLatestVersion() {
    return latestVersion;
  }

  public void setLatestVersion(String latestVersion) {
    this.latestVersion = latestVersion;
  }

  public String getLatestVersionError() {
    return latestVersionError;
  }

  public void setLatestVersionError(String latestVersionError) {
    this.latestVersionError = latestVersionError;
  }

  public boolean isUpdateAvailable() {
    return updateAvailable;
  }

  public void setUpdateAvailable(boolean updateAvailable) {
    this.updateAvailable = updateAvailable;
  }

  public PinVolExtendedSettings getSettings() {
    return settings;
  }

  public void setSettings(PinVolExtendedSettings settings) {
    this.settings = settings;
  }

  public List<String> getPluginErrors() {
    return pluginErrors;
  }

  public void setPluginErrors(List<String> pluginErrors) {
    this.pluginErrors = pluginErrors;
  }
}
