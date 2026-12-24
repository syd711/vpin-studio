package de.mephisto.vpin.connectors.github;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class GithubRelease {
  private String name;
  private String releasesUrl;
  private String url;
  private String releaseNotes;
  private List<ReleaseArtifact> artifacts = new ArrayList<>();
  private String tag;
  /** true if the release is marked as pre-release on GitHub */
  private boolean preRelease;

  /**
   * Loads the artifacts and the complete release notes of a release.
   */
  @FunctionalInterface
  public interface DetailsLoader {
    void load(GithubRelease release) throws IOException;
  }

  /** null once the details are loaded */
  @Nullable
  private volatile DetailsLoader detailsLoader;

  /**
   * True if the artifacts and the complete release notes are loaded, see {@link #loadDetails()}.
   */
  public boolean isDetailsLoaded() {
    return detailsLoader == null;
  }

  void setDetailsLoader(@Nullable DetailsLoader detailsLoader) {
    this.detailsLoader = detailsLoader;
  }

  /**
   * Loads the artifacts and the complete release notes from GitHub, if not done yet.
   * A failed load is retried with the next call.
   */
  public synchronized void loadDetails() throws IOException {
    DetailsLoader loader = detailsLoader;
    if (loader != null) {
      loader.load(this);
      detailsLoader = null;
    }
  }

  public boolean isPreRelease() {
    return preRelease;
  }

  public void setPreRelease(boolean preRelease) {
    this.preRelease = preRelease;
  }

  public String getReleaseNotes() {
    return releaseNotes;
  }

  public void setReleaseNotes(String releaseNotes) {
    this.releaseNotes = releaseNotes;
  }

  public String getReleasesUrl() {
    return releasesUrl;
  }

  public void setReleasesUrl(String releasesUrl) {
    this.releasesUrl = releasesUrl;
  }

  public String getTag() {
    return tag;
  }

  public void setTag(String tag) {
    this.tag = tag;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getUrl() {
    return url;
  }

  public void setUrl(String url) {
    this.url = url;
  }

  public List<ReleaseArtifact> getArtifacts() {
    return artifacts;
  }

  @Nullable
  public ReleaseArtifact getLatestArtifact() {
    if (!this.artifacts.isEmpty()) {
      return this.artifacts.getFirst();
    }
    return null;
  }

  public void setArtifacts(List<ReleaseArtifact> artifacts) {
    this.artifacts = artifacts;
  }
}
