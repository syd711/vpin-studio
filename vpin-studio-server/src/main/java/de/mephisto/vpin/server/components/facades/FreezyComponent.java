package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.GithubReleaseFactory;
import de.mephisto.vpin.connectors.github.ReleaseArtifact;
import de.mephisto.vpin.connectors.github.ReleaseArtifactActionLog;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.util.SystemUtil;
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
import java.util.Collections;
import java.util.List;

@Service
public class FreezyComponent extends DllVersionComponent {

  private final static List<String> INVALID_MAME_FILES = Arrays.asList("serum.dll", "serum.exp", "serum.lib", "serum64.dll", "serum64.exp", "serum64.lib");

  @Autowired
  private VPinMameService vPinMameService;

  @NonNull
  @Override
  protected ComponentType getComponentType() {
    return ComponentType.freezy;
  }

  @NonNull
  @Override
  protected String getDllName() {
    return "DmdDevice64.dll";
  }

  @NonNull
  @Override
  protected String getDllName32Bit() {
    return "DmdDevice.dll";
  }

  /**
   * The DLL of other DMD vendors has the same name.
   */
  @Nullable
  @Override
  protected String toReleaseTag(@NonNull String productVersion, @Nullable String productName) {
    return productName != null && productName.startsWith("Universal DmdDevice") ? "v" + productVersion : null;
  }

  @NonNull
  @Override
  public String[] getDiffList() {
    return new String[]{".dll"};
  }

  @NonNull
  @Override
  public String getReleasesUrl() {
    return "https://github.com/freezy/dmd-extensions/releases";
  }

  @Override
  public List<GithubRelease> loadReleases() throws IOException {
    return GithubReleaseFactory.loadReleases(getReleasesUrl(), Collections.emptyList(), Arrays.asList("Source", ".msi"));
  }

  @NonNull
  @Override
  public File getTargetFolder() {
    return vPinMameService.getMameFolder();
  }

  @Nullable
  @Override
  public OffsetDateTime getModificationDate() {
    File file = new File(vPinMameService.getMameFolder(), "DmdDevice64.dll");
    if (!file.exists()) {
      file = new File(vPinMameService.getMameFolder(), "DmdDevice.dll");
    }
    if (file.exists()) {
      return OffsetDateTime.ofInstant(Instant.ofEpochMilli(file.lastModified()), ZoneId.systemDefault());
    }
    return null;
  }

  @Override
  public void postProcess(@NonNull ReleaseArtifact releaseArtifact, @NonNull ReleaseArtifactActionLog install) {
    for (String deleteFile : INVALID_MAME_FILES) {
      SystemUtil.deleteFileOrFolder(new File(vPinMameService.getMameFolder(), deleteFile));
    }
  }

  @NonNull
  @Override
  public List<String> getExcludedFilenames() {
    return Arrays.asList("DmdDevice.log.config", "DmdDevice.ini", "dmdext.log.config");
  }

  @Override
  public List<String> getRootFolderInArchiveIndicators() {
    return Arrays.asList("DmdDevice.ini");
  }
}
