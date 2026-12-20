package de.mephisto.vpin.server.emulators;

import java.io.File;
import java.util.List;

/**
 * Access to the package private lookups of {@link EmulatorVersion} for tests of other packages.
 */
public class EmulatorVersionTestAccess {

  public static List<File> getRenamedVpxExes(File installationFolder) {
    return EmulatorVersion.getRenamedVpxExes(installationFolder);
  }
}
