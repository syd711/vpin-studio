package de.mephisto.vpin.commons.utils.runtime;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Model of the runtime.json in the repository root: the Java runtime a release is built with and recommends.
 * The file is bundled into the commons jar and attached to every GitHub release.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class RuntimeManifest {
  public final static String WINDOWS_X64 = "windows-x64";
  public final static String LINUX_X64 = "linux-x64";
  public final static String MACOS_X64 = "macos-x64";
  public final static String MACOS_AARCH64 = "macos-aarch64";

  /**
   * Recommended Zulu distro version (e.g. 25.34.17), offered as runtime update.
   */
  private String distroVersion;

  /**
   * Java version of the recommended distro (e.g. 25.0.3), for display only.
   */
  private String javaVersion;

  /**
   * Hard requirement of the release's jars. Below it, the runtime is swapped together with the app update.
   */
  private String minimumDistroVersion;

  private Map<String, Platform> platforms = new LinkedHashMap<>();

  public String getDistroVersion() {
    return distroVersion;
  }

  public void setDistroVersion(String distroVersion) {
    this.distroVersion = distroVersion;
  }

  public String getJavaVersion() {
    return javaVersion;
  }

  public void setJavaVersion(String javaVersion) {
    this.javaVersion = javaVersion;
  }

  public String getMinimumDistroVersion() {
    return minimumDistroVersion;
  }

  public void setMinimumDistroVersion(String minimumDistroVersion) {
    this.minimumDistroVersion = minimumDistroVersion;
  }

  public Map<String, Platform> getPlatforms() {
    return platforms;
  }

  public void setPlatforms(Map<String, Platform> platforms) {
    this.platforms = platforms;
  }

  @Nullable
  public Platform getPlatform(@Nullable String key) {
    return key != null && platforms != null ? platforms.get(key) : null;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public static class Platform {
    private String url;
    private String sha256;
    private long size;

    public String getUrl() {
      return url;
    }

    public void setUrl(String url) {
      this.url = url;
    }

    public String getSha256() {
      return sha256;
    }

    public void setSha256(String sha256) {
      this.sha256 = sha256;
    }

    public long getSize() {
      return size;
    }

    public void setSize(long size) {
      this.size = size;
    }

    /**
     * The archive name is derived from the URL, so no vendor naming scheme is assumed.
     */
    public String getArchiveName() {
      String path = url;
      int query = path.indexOf('?');
      if (query > 0) {
        path = path.substring(0, query);
      }
      return path.substring(path.lastIndexOf('/') + 1);
    }
  }
}
