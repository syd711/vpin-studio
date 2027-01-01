package de.mephisto.vpin.restclient.components;

import de.mephisto.vpin.restclient.vpx.VpxEmulatorUpdate;
import de.mephisto.vpin.restclient.vpx.VpxPluginUpdate;
import de.mephisto.vpin.restclient.vpx.VpxPluginUpdateError;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public class ComponentRepresentation {
  private ComponentType type;

  private List<GithubReleaseRepresentation> releases = new ArrayList<>();

  private boolean installed;

  private OffsetDateTime lastCheck;

  private OffsetDateTime lastModified;

  private String installedVersion;

  private String latestReleaseVersion;

  private String targetFolder;

  private String targetFolderOverride;

  private String url;

  /** the variant the releases belong to, null for components without variants */
  private B2SServerVariant variant;

  /** the variant of the installation, null if it is not installed */
  private B2SServerVariant installedVariant;

  /** the file version of the installation, if known */
  private String installedFileVersion;

  /** the installed version is read from the installation, so it can't be set manually */
  private boolean installedVersionDetected;

  /** the version of the 32-bit files if it is not the installed version, else null */
  private String differingVersion32Bit;

  /** all VPX installations are 10.9 or newer and use their own plugin instead of the component */
  private boolean replacedByVpxPlugin;

  /** the available updates of the VPX plugins that are not part of VPX, only set for VPX */
  private List<VpxPluginUpdate> pluginUpdates = new ArrayList<>();

  public List<VpxPluginUpdate> getPluginUpdates() {
    return pluginUpdates;
  }

  public void setPluginUpdates(List<VpxPluginUpdate> pluginUpdates) {
    this.pluginUpdates = pluginUpdates;
  }

  /** the installed VPX plugins whose latest release could not be loaded, only set for VPX */
  private List<VpxPluginUpdateError> pluginUpdateErrors = new ArrayList<>();

  public List<VpxPluginUpdateError> getPluginUpdateErrors() {
    return pluginUpdateErrors;
  }

  public void setPluginUpdateErrors(List<VpxPluginUpdateError> pluginUpdateErrors) {
    this.pluginUpdateErrors = pluginUpdateErrors;
  }

  /** the available updates of the VPX emulators in other folders than the one of the component, only set for VPX */
  private List<VpxEmulatorUpdate> emulatorUpdates = new ArrayList<>();

  public List<VpxEmulatorUpdate> getEmulatorUpdates() {
    return emulatorUpdates;
  }

  public void setEmulatorUpdates(List<VpxEmulatorUpdate> emulatorUpdates) {
    this.emulatorUpdates = emulatorUpdates;
  }

  /**
   * @return the number of available updates: the one of the component itself, the ones of the other emulators and plugins
   */
  @JsonIgnore
  public int getUpdateCount() {
    return (isUpdateAvailable() ? 1 : 0) + emulatorUpdates.size() + pluginUpdates.size();
  }

  public boolean isReplacedByVpxPlugin() {
    return replacedByVpxPlugin;
  }

  public void setReplacedByVpxPlugin(boolean replacedByVpxPlugin) {
    this.replacedByVpxPlugin = replacedByVpxPlugin;
  }

  /**
   * @return true if nothing uses the component. The DMD extensions are also used by other emulators, e.g. Pinball FX.
   */
  @JsonIgnore
  public boolean isNotNeeded() {
    return replacedByVpxPlugin && type != ComponentType.freezy;
  }

  /**
   * @return true if the installed version is outdated and the component is needed
   */
  @JsonIgnore
  public boolean isUpdateAvailable() {
    return installed && !isNotNeeded() && isVersionDiff();
  }

  public String getDifferingVersion32Bit() {
    return differingVersion32Bit;
  }

  public void setDifferingVersion32Bit(String differingVersion32Bit) {
    this.differingVersion32Bit = differingVersion32Bit;
  }

  public B2SServerVariant getVariant() {
    return variant;
  }

  public void setVariant(B2SServerVariant variant) {
    this.variant = variant;
  }

  public B2SServerVariant getInstalledVariant() {
    return installedVariant;
  }

  public void setInstalledVariant(B2SServerVariant installedVariant) {
    this.installedVariant = installedVariant;
  }

  public String getInstalledFileVersion() {
    return installedFileVersion;
  }

  public void setInstalledFileVersion(String installedFileVersion) {
    this.installedFileVersion = installedFileVersion;
  }

  public boolean isInstalledVersionDetected() {
    return installedVersionDetected;
  }

  public void setInstalledVersionDetected(boolean installedVersionDetected) {
    this.installedVersionDetected = installedVersionDetected;
  }

  /**
   * @return true if the releases belong to another variant than the installed one, so the versions are not comparable
   */
  @JsonIgnore
  public boolean isVariantSwitch() {
    return installedVariant != null && variant != null && installedVariant != variant;
  }

  /**
   * @return false if the latest release of the installed variant is unknown, always true for components without variants
   */
  @JsonIgnore
  public boolean isVersionComparable() {
    return variant == null || (!isVariantSwitch() && latestReleaseVersion != null);
  }

  public boolean isInstalled() {
    return installed;
  }

  public void setInstalled(boolean installed) {
    this.installed = installed;
  }

  private List<String> exclusions = new ArrayList<>();

  public List<String> getExclusions() {
    return exclusions;
  }

  public void setExclusions(List<String> exclusions) {
    this.exclusions = exclusions;
  }

  public List<GithubReleaseRepresentation> getReleases() {
    return releases;
  }

  public void setReleases(List<GithubReleaseRepresentation> releases) {
    this.releases = releases;
  }

  public String getLatestReleaseVersion() {
    return latestReleaseVersion;
  }

  public void setLatestReleaseVersion(String latestReleaseVersion) {
    this.latestReleaseVersion = latestReleaseVersion;
  }

  public ComponentType getType() {
    return type;
  }

  public void setType(ComponentType type) {
    this.type = type;
  }

  public String getInstalledVersion() {
    return installedVersion;
  }

  public void setInstalledVersion(String installedVersion) {
    this.installedVersion = installedVersion;
  }

  public OffsetDateTime getLastCheck() {
    return lastCheck;
  }

  public void setLastCheck(OffsetDateTime lastCheck) {
    this.lastCheck = lastCheck;
  }

  public OffsetDateTime getLastModified() {
    return lastModified;
  }

  public void setLastModified(OffsetDateTime lastModified) {
    this.lastModified = lastModified;
  }

  public String getUrl() {
    return url;
  }

  public void setUrl(String url) {
    this.url = url;
  }

  public String getTargetFolder() {
    return targetFolder;
  }

  public void setTargetFolder(String targetFolder) {
    this.targetFolder = targetFolder;
  }

  public String getTargetFolderOverride() {
    return targetFolderOverride;
  }

  public void setTargetFolderOverride(String targetFolderOverride) {
    this.targetFolderOverride = targetFolderOverride;
  }

  public boolean isVersionDiff() {
    if (isVariantSwitch()) {
      return false;
    }
    if (installedVersion == null || installedVersion.equals("?")) {
      return false;
    }
    if (latestReleaseVersion == null) {
      return false;
    }

    // a newer version than the latest release is no update, e.g. a development build
    Integer c = VpxVersions.compare(installedVersion, latestReleaseVersion);
    if (c != null && c > 0) {
      return false;
    }
    // only the tags of these components contain the build number, others may differ in a suffix like "-BETA2"
    if (c != null && c == 0 && (ComponentType.vpinball.equals(type) || ComponentType.vpinmame.equals(type))) {
      return false;
    }
    return !installedVersion.equals(latestReleaseVersion);
  }

  @Override
  public String toString() {
    return type.toString();
  }
}
