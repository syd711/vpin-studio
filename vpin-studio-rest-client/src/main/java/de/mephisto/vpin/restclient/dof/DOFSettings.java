package de.mephisto.vpin.restclient.dof;

import de.mephisto.vpin.restclient.Secret;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;

public class DOFSettings extends JsonSettings {
  @Secret
  private String apiKey;
  private String installationPath;
  /** the folder can be synchronized (or is not set), computed by the server */
  private boolean validDOFFolder;
  /** the folder is set, but has no DOF DLLs, computed by the server */
  private boolean binariesMissing;
  /** the DOF installation has no config folder yet, the synchronization creates it, computed by the server */
  private boolean configFolderMissing;

  private boolean syncEnabled;
  private int interval = 7;

  //do not delete
  public DOFSettings() {

  }

  public boolean getSyncEnabled() {
    return syncEnabled;
  }

  public void setSyncEnabled(boolean syncEnabled) {
    this.syncEnabled = syncEnabled;
  }

  public int getInterval() {
    return interval;
  }

  public void setInterval(int interval) {
    this.interval = interval;
  }

  public boolean isValidDOFFolder() {
    return validDOFFolder;
  }

  public void setValidDOFFolder(boolean validDOFFolder) {
    this.validDOFFolder = validDOFFolder;
  }

  public boolean isBinariesMissing() {
    return binariesMissing;
  }

  public void setBinariesMissing(boolean binariesMissing) {
    this.binariesMissing = binariesMissing;
  }

  public boolean isConfigFolderMissing() {
    return configFolderMissing;
  }

  public void setConfigFolderMissing(boolean configFolderMissing) {
    this.configFolderMissing = configFolderMissing;
  }

  public String getInstallationPath() {
    return installationPath;
  }

  public void setInstallationPath(String installationPath) {
    this.installationPath = installationPath;
  }

  public String getApiKey() {
    return apiKey;
  }

  public void setApiKey(String apiKey) {
    this.apiKey = apiKey;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.DOF_SETTINGS;
  }
}
