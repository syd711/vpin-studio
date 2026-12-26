package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.GithubReleaseFactory;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class VPinMAMEComponent extends DllVersionComponent {

  private final static Pattern PRODUCT_VERSION = Pattern.compile("(\\d+\\.\\d+\\.\\d+)\\.(\\d+)\\.([0-9a-f]+)");

  /**
   * The DLLs of these releases don't contain the build number
   */
  private final static Map<String, String> OLD_RELEASES = Map.of(
      "3.5", "v3.5-217-bd54096",
      "3.4", "v3.4-336-cb9701e",
      "3.3b", "3.3b");

  @Autowired
  private VPinMameService vPinMameService;

  @NonNull
  @Override
  protected ComponentType getComponentType() {
    return ComponentType.vpinmame;
  }

  @NonNull
  @Override
  protected String getDllName() {
    return "VPinMAME64.dll";
  }

  @NonNull
  @Override
  protected String getDllName32Bit() {
    return "VPinMAME.dll";
  }

  /**
   * "3.6.0.1227.ecd032e" is the release "v3.6.0-1227-ecd032e".
   */
  @Nullable
  @Override
  protected String toReleaseTag(@NonNull String productVersion, @Nullable String productName) {
    Matcher matcher = PRODUCT_VERSION.matcher(productVersion);
    return matcher.matches() ? "v" + matcher.group(1) + "-" + matcher.group(2) + "-" + matcher.group(3) : OLD_RELEASES.get(productVersion);
  }

  @NonNull
  @Override
  public String[] getDiffList() {
    return new String[]{"Setup64.exe", "Setup.exe", ".dll"};
  }

  @NonNull
  @Override
  public String getReleasesUrl() {
    return "https://github.com/vpinball/pinmame/releases";
  }

  @Override
  public List<GithubRelease> loadReleases() throws IOException {
    return GithubReleaseFactory.loadReleasesWithStable(getReleasesUrl(), Arrays.asList("win-", "VPinMAME"), Arrays.asList("linux", "osx"));
  }

  @NonNull
  @Override
  public File getTargetFolder() {
    return vPinMameService.getMameFolder();
  }

  @Nullable
  @Override
  public OffsetDateTime getModificationDate() {
    File setupExe = new File(vPinMameService.getMameFolder(), "Setup64.exe");
    if (!setupExe.exists()) {
      setupExe = new File(vPinMameService.getMameFolder(), "Setup.exe");
    }
    if (setupExe.exists()) {
      return OffsetDateTime.ofInstant(Instant.ofEpochMilli(setupExe.lastModified()), ZoneId.systemDefault());
    }
    return null;
  }

  @NonNull
  @Override
  public List<String> getExcludedFilenames() {
    return Arrays.asList("VPMAlias.txt", "DMDDevice.ini");
  }

  @Override
  public List<String> getRootFolderInArchiveIndicators() {
    return Arrays.asList("VPMAlias.txt");
  }
}
