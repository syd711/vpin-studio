package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.GithubReleaseFactory;
import de.mephisto.vpin.connectors.github.ReleaseArtifact;
import de.mephisto.vpin.connectors.github.ReleaseArtifactActionLog;
import de.mephisto.vpin.server.dof.DOFService;
import de.mephisto.vpin.server.doftester.DOFTesterService;
import de.mephisto.vpin.server.frontend.FrontendService;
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
public class DOFComponent implements ComponentFacade {
  /** the installers can't be extracted, they are released as ".msi", ".exe" and ".exe.zip" */
  static final List<String> IGNORED_ARTIFACTS = List.of("Debug", "Source", ".msi", ".exe");

  @Autowired
  private DOFService dofService;

  @Autowired
  private DOFTesterService dofTesterService;

  @Autowired
  private FrontendService frontendService;

  @NonNull
  @Override
  public String[] getDiffList() {
    return new String[]{".dll"};
  }

  @NonNull
  @Override
  public String getReleasesUrl() {
    return "https://github.com/DirectOutput/DirectOutput/releases";
  }

  @Override
  public List<GithubRelease> loadReleases() throws IOException {
    return GithubReleaseFactory.loadReleases(getReleasesUrl(), Collections.emptyList(), IGNORED_ARTIFACTS);
  }

  @Nullable
  @Override
  public File getTargetFolder() {
    return dofService.getInstallationFolder();
  }

  @Nullable
  @Override
  public OffsetDateTime getModificationDate() {
    if (dofService.getInstallationFolder() != null) {
      File testExe = new File(DOFService.resolveConfigFolder(dofService.getInstallationFolder()), "tablemappings.xml");
      if (testExe.exists()) {
        return OffsetDateTime.ofInstant(Instant.ofEpochMilli(testExe.lastModified()), ZoneId.systemDefault());
      }
    }
    return null;
  }

  @Override
  public boolean isInstalled() {
    return dofService.isValid();
  }

  @NonNull
  @Override
  public List<String> getExcludedFilenames() {
    return Arrays.asList(".ini", ".xml", ".png");
  }

  @Override
  public void preProcess(@NonNull ReleaseArtifact releaseArtifact, @NonNull ReleaseArtifactActionLog install) {
    frontendService.killFrontend();
    // the test session locks the DLLs
    dofTesterService.closeSession();
  }

  @Override
  public void postProcess(@NonNull ReleaseArtifact releaseArtifact, @NonNull ReleaseArtifactActionLog install) {

  }

  @NonNull
  @Override
  public File getExtractionFolder(@NonNull File targetFolder, @NonNull String artifactName) {
    if (DOFService.isMultiPlatformInstallation(targetFolder)) {
      return new File(targetFolder, artifactName.toLowerCase().contains("x86") ? "x86" : "x64");
    }
    return targetFolder;
  }

  @Override
  public List<String> getRootFolderInArchiveIndicators() {
    return List.of("DirectOutput.dll");
  }
}
