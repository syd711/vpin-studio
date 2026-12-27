package de.mephisto.vpin.server.components;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.mephisto.vpin.restclient.components.B2SServerVariant;
import de.mephisto.vpin.restclient.components.ComponentType;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Arrays;

@Entity
@Table(name = "Components")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Component {

  @Id
  private ComponentType type;

  private Instant lastCheck;

  private String installedVersion;

  private String ignoredVersions;

  private String latestReleaseVersion;

  /**
   * A user-configured override of the installation folder, used instead of auto-detection when set.
   */
  private String targetFolder;

  /**
   * The name of the B2S server variant the installed version belongs to
   */
  private String variant;

  /**
   * The GitHub page the latest release version belongs to, only set for components with variants
   */
  private String releasesUrl;

  public B2SServerVariant getVariant() {
    return variant != null ? B2SServerVariant.valueOf(variant) : null;
  }

  public void setVariant(B2SServerVariant variant) {
    this.variant = variant != null ? variant.name() : null;
  }

  public String getReleasesUrl() {
    return releasesUrl;
  }

  public void setReleasesUrl(String releasesUrl) {
    this.releasesUrl = releasesUrl;
  }

  public String getTargetFolder() {
    return targetFolder;
  }

  public void setTargetFolder(String targetFolder) {
    this.targetFolder = targetFolder;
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

  public Instant getLastCheck() {
    return lastCheck;
  }

  public void setLastCheck(Instant lastCheck) {
    this.lastCheck = lastCheck;
  }

  public String getIgnoredVersions() {
    return ignoredVersions;
  }

  public void setIgnoredVersions(String ignoredVersions) {
    this.ignoredVersions = ignoredVersions;
  }

  public boolean isVersionIgnored(String version) {
    return ignoredVersions != null && Arrays.asList(ignoredVersions.split(",")).contains(version);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;

    Component that = (Component) o;

    return type.equals(that.type);
  }

  @Override
  public int hashCode() {
    return type.hashCode();
  }

  @Override
  public String toString() {
    return type.toString();
  }
}
