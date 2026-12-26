package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.ReleaseArtifact;
import de.mephisto.vpin.connectors.github.ReleaseArtifactActionLog;
import de.mephisto.vpin.restclient.components.B2SServerVariant;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;

public interface ComponentFacade {
  @NonNull
  String[] getDiffList();

  @NonNull
  String getReleasesUrl();

  List<GithubRelease> loadReleases() throws IOException;

  @Nullable
  File getTargetFolder();

  @Nullable
  OffsetDateTime getModificationDate();

  @NonNull
  List<String> getExcludedFilenames();

  /**
   * Is stronger than the exclusions
   * @return
   */
  @NonNull
  default List<String> getIncludedFilenames() {
    return Collections.emptyList();
  }

  List<String> getRootFolderInArchiveIndicators();

  /**
   * The folder the artifact is extracted to, for components with platform specific subfolders.
   */
  @NonNull
  default File getExtractionFolder(@NonNull File targetFolder, @NonNull String artifactName) {
    return targetFolder;
  }

  /**
   * The variant whose releases are offered, null for components without variants.
   */
  @Nullable
  default B2SServerVariant getVariant() {
    return null;
  }

  /**
   * Offers the releases of another variant, until it is installed or the server is restarted.
   */
  default void setVariant(@NonNull B2SServerVariant variant) {
    throw new UnsupportedOperationException("No variants supported");
  }

  @Nullable
  default B2SServerVariant getInstalledVariant() {
    return null;
  }

  @Nullable
  default String getInstalledFileVersion() {
    return null;
  }

  /**
   * The tag of the installed release, if it can be read from the installation.
   */
  @Nullable
  default String getInstalledReleaseTag() {
    return null;
  }

  /**
   * The tag of the installed 32-bit release, null if it is unknown or the same as {@link #getInstalledReleaseTag()}.
   */
  @Nullable
  default String getDifferingReleaseTag32Bit() {
    return null;
  }

  default boolean isInstalled() {
    return getModificationDate() != null;
  }

  /**
   * @return the reason why nothing can be installed into the folder at the moment, null if it is possible
   */
  @Nullable
  default String getInstallBlocker(@NonNull File targetFolder) {
    return null;
  }

  /**
   * Removes files of older releases that the extraction of the archive did not replace.
   */
  default void cleanUp(@NonNull File targetFolder, @NonNull File archive, @NonNull ReleaseArtifactActionLog install) {

  }

  /**
   * Executed after the installation of an update.
   * @param releaseArtifact
   * @param install
   */
  default void postProcess(@NonNull ReleaseArtifact releaseArtifact, @NonNull ReleaseArtifactActionLog install) {

  }

  default void preProcess(@NonNull ReleaseArtifact releaseArtifact, @NonNull ReleaseArtifactActionLog install) {

  }
}
