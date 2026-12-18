package de.mephisto.vpin.server.dof;

import de.mephisto.vpin.server.games.GameEmulator;
import org.jspecify.annotations.NonNull;

import java.io.File;

/**
 * A VPX emulator with the DOF plugin enabled: VPX drives DOF with libdof, which reads the config from its own
 * "directoutputconfig" folder.
 *
 * @param configFolder the "directoutputconfig" folder, in [Plugin.DOF] DOFPath or the folder of the VPinballX.ini
 * @param dofPathSet   true if the folder is set by [Plugin.DOF] DOFPath
 */
public record VpxDofTarget(@NonNull GameEmulator emulator, @NonNull File configFolder, boolean dofPathSet) {

  /**
   * The 64-bit libdof the DOF plugin of VPX loads.
   */
  public static final String LIBDOF_DLL = "dof64.dll";

  /**
   * The base path of libdof (Config::SetBasePath), it reads "directoutputconfig" inside.
   */
  @NonNull
  public File basePath() {
    return configFolder.getAbsoluteFile().getParentFile();
  }

  @NonNull
  public File libDofDll() {
    return new File(emulator.getInstallationFolder(), "plugins/dof/" + LIBDOF_DLL);
  }
}
