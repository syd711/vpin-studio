package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.GithubReleaseFactory;
import de.mephisto.vpin.connectors.github.ReleaseArtifact;
import de.mephisto.vpin.connectors.github.ReleaseArtifactActionLog;
import de.mephisto.vpin.restclient.components.B2SServerVariant;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.server.directb2s.B2SProServerDetector;
import de.mephisto.vpin.server.directb2s.BackglassService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class BackglassComponent implements ComponentFacade {

  private final static String RELEASES_URL = "https://github.com/vpinball/b2s-backglass/releases";
  private final static String B2S_PRO_RELEASES_URL = "https://github.com/KWildman69/B2S-Pro/releases";

  /**
   * The releases contain the designer, the server and their setups, only the server archive is installed
   */
  private final static String B2S_PRO_SERVER_ARTIFACT = "B2S-Pro-Server-";
  private final static Pattern B2S_PRO_SERVER_VERSION = Pattern.compile(B2S_PRO_SERVER_ARTIFACT + "(\\d+(?:\\.\\d+)*)\\.zip");

  @Autowired
  private BackglassService backglassService;

  @Autowired
  private ComponentRepository componentRepository;

  /**
   * The variant selected by the user, null for the installed one
   */
  @Nullable
  private volatile B2SServerVariant selectedVariant;

  @NonNull
  @Override
  public B2SServerVariant getVariant() {
    B2SServerVariant selected = selectedVariant;
    if (selected != null) {
      return selected;
    }
    B2SServerVariant installed = getInstalledVariant();
    return installed != null ? installed : B2SServerVariant.STANDARD;
  }

  @Override
  public void setVariant(@NonNull B2SServerVariant variant) {
    selectedVariant = variant == getInstalledVariant() ? null : variant;
  }

  @Nullable
  @Override
  public B2SServerVariant getInstalledVariant() {
    B2SProServerDetector.ServerInfo info = B2SProServerDetector.detect(getInstallationFolder());
    return info != null ? info.variant() : null;
  }

  @Nullable
  @Override
  public String getInstalledFileVersion() {
    B2SProServerDetector.ServerInfo info = B2SProServerDetector.detect(getInstallationFolder());
    return info != null ? info.fileVersion() : null;
  }

  /**
   * The file version of the B2S Pro server matches its release archive, e.g. 3.0.18.0 for B2S-Pro-Server-3.0.18.zip
   */
  @Nullable
  @Override
  public String getInstalledReleaseTag() {
    String version = getInstalledFileVersion();
    return version != null && getInstalledVariant() == B2SServerVariant.PRO ? version.replaceAll("^(\\d+\\.\\d+\\.\\d+)\\.0$", "$1") : null;
  }

  @Override
  public void postProcess(@NonNull ReleaseArtifact releaseArtifact, @NonNull ReleaseArtifactActionLog install) {
    if (selectedVariant == getInstalledVariant()) {
      selectedVariant = null;
    }
  }

  @NonNull
  @Override
  public String[] getDiffList() {
    return new String[]{".dll", ".cmd", ".exe"};
  }

  @NonNull
  @Override
  public String getReleasesUrl() {
    return getVariant() == B2SServerVariant.PRO ? B2S_PRO_RELEASES_URL : RELEASES_URL;
  }

  @Override
  public List<GithubRelease> loadReleases() throws IOException {
    String url = getReleasesUrl();
    if (B2S_PRO_RELEASES_URL.equals(url)) {
      // the releases are filtered by their artifacts, so the details of all of them are needed
      List<GithubRelease> releases = GithubReleaseFactory.loadReleases(url, List.of(B2S_PRO_SERVER_ARTIFACT), List.of("Source", ".sha256"));
      for (GithubRelease release : releases) {
        release.loadDetails();
      }
      return filterB2SProReleases(releases);
    }
    return GithubReleaseFactory.loadReleases(url, Collections.emptyList(), Arrays.asList("Source"));
  }

  /**
   * Every B2S Pro release contains a server archive, also when only the designer changed, and is tagged with the version
   * of the designer. Only the first release of each server version is kept and named after the server version.
   *
   * @param releases the releases, the newest first
   */
  @NonNull
  static List<GithubRelease> filterB2SProReleases(@NonNull List<GithubRelease> releases) {
    Map<String, GithubRelease> byArtifact = new LinkedHashMap<>();
    for (GithubRelease release : releases) {
      if (!release.getArtifacts().isEmpty()) {
        // keeps the position of the newest release, but replaces it with the older one
        byArtifact.put(release.getArtifacts().getFirst().getName(), release);
      }
    }
    List<GithubRelease> result = new ArrayList<>(byArtifact.values());
    for (GithubRelease release : result) {
      Matcher matcher = B2S_PRO_SERVER_VERSION.matcher(release.getArtifacts().getFirst().getName().trim());
      if (matcher.matches()) {
        release.setTag(matcher.group(1));
        release.setName("B2S Pro Server " + matcher.group(1));
      }
    }
    return result;
  }

  /**
   * The folder updates are installed to: the one configured by the user, else the detected one.
   */
  @Nullable
  private File getInstallationFolder() {
    String override = componentRepository.findByType(ComponentType.b2sbackglass).map(Component::getTargetFolder).orElse(null);
    return StringUtils.isEmpty(override) ? backglassService.getBackglassServerFolder() : new File(override);
  }

  @Nullable
  @Override
  public File getTargetFolder() {
    return backglassService.getBackglassServerFolder();
  }

  @Nullable
  @Override
  public OffsetDateTime getModificationDate() {
    File file = new File(getInstallationFolder(), "B2S_ScreenResIdentifier.exe");
    if (file.exists()) {
      return OffsetDateTime.ofInstant(Instant.ofEpochMilli(file.lastModified()), ZoneId.systemDefault());
    }
    return null;
  }

  @Override
  public boolean isInstalled() {
    return getInstalledVariant() != null || getModificationDate() != null;
  }

  @NonNull
  @Override
  public List<String> getExcludedFilenames() {
    return Arrays.asList("B2S_ScreenResIdentifier.exe.config", "B2SBackglassServerEXE.exe.config");
  }

  @Override
  public List<String> getRootFolderInArchiveIndicators() {
    return Arrays.asList("README.txt");
  }
}
