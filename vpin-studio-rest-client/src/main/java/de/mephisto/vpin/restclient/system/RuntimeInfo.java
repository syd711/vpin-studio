package de.mephisto.vpin.restclient.system;

/**
 * The Java runtime a Studio process (server or client) is running on, compared against the runtime manifest
 * (runtime.json) of the latest release.
 */
public class RuntimeInfo {

  /**
   * Reasons why a runtime is not managed by Studio and therefore never updated.
   */
  public final static String REASON_NOT_BUNDLED = "notBundled";
  public final static String REASON_READONLY = "readonly";
  public final static String REASON_SHARED = "shared";
  public final static String REASON_UNSUPPORTED_PLATFORM = "unsupportedPlatform";

  private String javaVersion;
  private String distroVersion;
  private String vendor;
  private String platform;
  private String javaHome;
  private boolean managed;
  private String unmanagedReason;
  private boolean pendingSwap;

  private String latestDistroVersion;
  private String latestJavaVersion;
  private String minimumDistroVersion;
  private boolean updateAvailable;
  private boolean updateRequired;

  public String getJavaVersion() {
    return javaVersion;
  }

  public void setJavaVersion(String javaVersion) {
    this.javaVersion = javaVersion;
  }

  public String getDistroVersion() {
    return distroVersion;
  }

  public void setDistroVersion(String distroVersion) {
    this.distroVersion = distroVersion;
  }

  public String getVendor() {
    return vendor;
  }

  public void setVendor(String vendor) {
    this.vendor = vendor;
  }

  public String getPlatform() {
    return platform;
  }

  public void setPlatform(String platform) {
    this.platform = platform;
  }

  public String getJavaHome() {
    return javaHome;
  }

  public void setJavaHome(String javaHome) {
    this.javaHome = javaHome;
  }

  public boolean isManaged() {
    return managed;
  }

  public void setManaged(boolean managed) {
    this.managed = managed;
  }

  public String getUnmanagedReason() {
    return unmanagedReason;
  }

  public void setUnmanagedReason(String unmanagedReason) {
    this.unmanagedReason = unmanagedReason;
  }

  public boolean isPendingSwap() {
    return pendingSwap;
  }

  public void setPendingSwap(boolean pendingSwap) {
    this.pendingSwap = pendingSwap;
  }

  public String getLatestDistroVersion() {
    return latestDistroVersion;
  }

  public void setLatestDistroVersion(String latestDistroVersion) {
    this.latestDistroVersion = latestDistroVersion;
  }

  public String getLatestJavaVersion() {
    return latestJavaVersion;
  }

  public void setLatestJavaVersion(String latestJavaVersion) {
    this.latestJavaVersion = latestJavaVersion;
  }

  public String getMinimumDistroVersion() {
    return minimumDistroVersion;
  }

  public void setMinimumDistroVersion(String minimumDistroVersion) {
    this.minimumDistroVersion = minimumDistroVersion;
  }

  /**
   * True if the runtime is managed and the manifest recommends a newer distro version.
   */
  public boolean isUpdateAvailable() {
    return updateAvailable;
  }

  public void setUpdateAvailable(boolean updateAvailable) {
    this.updateAvailable = updateAvailable;
  }

  /**
   * True if the installed distro version is below the manifest's minimumDistroVersion.
   */
  public boolean isUpdateRequired() {
    return updateRequired;
  }

  public void setUpdateRequired(boolean updateRequired) {
    this.updateRequired = updateRequired;
  }

  @Override
  public String toString() {
    return "Runtime " + vendor + " " + distroVersion + " (Java " + javaVersion + ", " + platform + ", " + javaHome
        + ", managed: " + managed + (managed ? "" : "/" + unmanagedReason) + ", latest: " + latestDistroVersion + ")";
  }
}
