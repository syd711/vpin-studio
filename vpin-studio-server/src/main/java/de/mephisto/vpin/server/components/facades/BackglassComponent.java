package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.GithubReleaseFactory;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.server.directb2s.BackglassService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class BackglassComponent implements ComponentFacade {

  private final static Logger LOG = LoggerFactory.getLogger(BackglassComponent.class);

  private final static String RELEASES_URL = "https://github.com/vpinball/b2s-backglass/releases";
  private final static String B2S_PRO_RELEASES_URL = "https://github.com/KWildman69/B2S-Pro/releases";

  /**
   * The releases contain the designer, the server and their setups, only the server archive is installed
   */
  private final static String B2S_PRO_SERVER_ARTIFACT = "B2S-Pro-Server-";

  /**
   * Part of the file description of the B2S Pro server, which uses the same file names as the standard server
   */
  private final static byte[] B2S_PRO_MARKER = "Display B2S Pro".getBytes(StandardCharsets.UTF_16LE);

  @Autowired
  private BackglassService backglassService;

  @Autowired
  private ComponentRepository componentRepository;

  private String b2sProCheckKey;
  private boolean b2sPro;

  @NonNull
  @Override
  public String[] getDiffList() {
    return new String[]{".dll", ".cmd", ".exe"};
  }

  @NonNull
  @Override
  public String getReleasesUrl() {
    return isB2SProServer() ? B2S_PRO_RELEASES_URL : RELEASES_URL;
  }

  @Override
  public List<GithubRelease> loadReleases() throws IOException {
    String url = getReleasesUrl();
    if (B2S_PRO_RELEASES_URL.equals(url)) {
      return filterB2SProReleases(GithubReleaseFactory.loadReleases(url, List.of(B2S_PRO_SERVER_ARTIFACT), List.of("Source", ".sha256")));
    }
    return GithubReleaseFactory.loadReleases(url, Collections.emptyList(), Arrays.asList("Source"));
  }

  /**
   * Every B2S Pro release contains a server archive, also when only the designer changed. The first release of each
   * server version is kept, so that designer updates are not offered as server updates.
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
    return new ArrayList<>(byArtifact.values());
  }

  /**
   * The B2S Pro server and the standard server must not be replaced with each other by an update.
   */
  private synchronized boolean isB2SProServer() {
    File folder = getInstallationFolder();
    File dll = folder != null ? new File(folder, "B2SBackglassServer.dll") : null;
    if (dll == null || !dll.isFile()) {
      return false;
    }
    String key = dll.getAbsolutePath() + "|" + dll.length() + "|" + dll.lastModified();
    if (!key.equals(b2sProCheckKey)) {
      try {
        b2sPro = contains(Files.readAllBytes(dll.toPath()), B2S_PRO_MARKER);
        b2sProCheckKey = key;
        LOG.info("Detected {} in {}", b2sPro ? "B2S Pro server" : "standard B2S server", folder.getAbsolutePath());
      }
      catch (IOException e) {
        LOG.warn("Failed to check the type of the B2S server {}: {}", dll.getAbsolutePath(), e.getMessage());
        return b2sPro;
      }
    }
    return b2sPro;
  }

  /**
   * The folder updates are installed to: the one configured by the user, else the detected one.
   */
  @Nullable
  private File getInstallationFolder() {
    String override = componentRepository.findByType(ComponentType.b2sbackglass).map(Component::getTargetFolder).orElse(null);
    return StringUtils.isEmpty(override) ? backglassService.getBackglassServerFolder() : new File(override);
  }

  private static boolean contains(byte[] data, byte[] pattern) {
    for (int i = 0; i <= data.length - pattern.length; i++) {
      if (Arrays.equals(data, i, i + pattern.length, pattern, 0, pattern.length)) {
        return true;
      }
    }
    return false;
  }

  @Nullable
  @Override
  public File getTargetFolder() {
    return backglassService.getBackglassServerFolder();
  }

  @Nullable
  @Override
  public OffsetDateTime getModificationDate() {
    File file = new File(backglassService.getBackglassServerFolder(), "B2S_ScreenResIdentifier.exe");
    if (file.exists()) {
      return OffsetDateTime.ofInstant(Instant.ofEpochMilli(file.lastModified()), ZoneId.systemDefault());
    }
    return null;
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
