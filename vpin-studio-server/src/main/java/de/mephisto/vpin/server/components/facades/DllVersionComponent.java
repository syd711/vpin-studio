package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.File;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * A component whose installed release is detected from the version resource of its DLLs.
 */
abstract class DllVersionComponent implements ComponentFacade {

  @Autowired
  private ComponentRepository componentRepository;

  @NonNull
  protected abstract ComponentType getComponentType();

  /**
   * The DLL that defines the installed version. The 64-bit one if there are two.
   */
  @NonNull
  protected abstract String getDllName();

  /**
   * The 32-bit DLL, null if the component has only one DLL.
   */
  @Nullable
  protected String getDllName32Bit() {
    return null;
  }

  /**
   * @return the tag of the GitHub release with the given version, null if it is unknown
   */
  @Nullable
  protected abstract String toReleaseTag(@NonNull String productVersion, @Nullable String productName);

  @Nullable
  @Override
  public String getInstalledReleaseTag() {
    String tag = readReleaseTag(getDllName());
    if (tag != null || getDllName32Bit() == null) {
      return tag;
    }
    // only a 32-bit installation, an unknown 64-bit DLL is not replaced with the version of the other one
    File folder = getInstallationFolder();
    return folder != null && !new File(folder, getDllName()).exists() ? readReleaseTag(getDllName32Bit()) : null;
  }

  @Nullable
  @Override
  public String getDifferingReleaseTag32Bit() {
    String tag = readReleaseTag(getDllName());
    String tag32Bit = getDllName32Bit() != null ? readReleaseTag(getDllName32Bit()) : null;
    return tag != null && tag32Bit != null && !tag.equals(tag32Bit) ? tag32Bit : null;
  }

  /**
   * @return the modification date of the first existing file of the installation, null if there is none
   */
  @Nullable
  protected OffsetDateTime getModificationDate(@NonNull String... fileNames) {
    File folder = getInstallationFolder();
    if (folder != null) {
      for (String fileName : fileNames) {
        File file = new File(folder, fileName);
        if (file.exists()) {
          return OffsetDateTime.ofInstant(Instant.ofEpochMilli(file.lastModified()), ZoneId.systemDefault());
        }
      }
    }
    return null;
  }

  @Nullable
  private String readReleaseTag(@NonNull String dllName) {
    File folder = getInstallationFolder();
    DllVersionInfo info = folder != null ? DllVersionInfo.read(new File(folder, dllName)) : null;
    return info != null && info.productVersion() != null ? toReleaseTag(info.productVersion(), info.productName()) : null;
  }

  /**
   * The folder updates are installed to: the one configured by the user, else the detected one.
   */
  @Nullable
  protected File getInstallationFolder() {
    String override = componentRepository.findByType(getComponentType()).map(Component::getTargetFolder).orElse(null);
    return StringUtils.isEmpty(override) ? getTargetFolder() : new File(override);
  }
}
