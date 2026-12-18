package de.mephisto.vpin.server.doftester;

import de.mephisto.vpin.server.dof.VpxDofTarget;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;

/**
 * The DOF that drives the output controllers of a table: the DirectOutput Framework (B2S server, DOF COM object) or
 * the DOF plugin of VPX 10.9 (libdof), each with its own config folder.
 *
 * @param configFolder the folder with the "directoutputconfig*.ini" files, null if DOF is not configured
 * @param dllFile      the DOF COM object or libdof, null if DOF is not installed
 * @param vpx          the VPX emulator for libdof, null for the DirectOutput Framework
 */
record DOFEngine(@Nullable File configFolder, @Nullable File dllFile, @Nullable VpxDofTarget vpx) {

  boolean isLibDof() {
    return vpx != null;
  }

  @NonNull
  String key() {
    return (dllFile != null ? dllFile.getAbsolutePath() : "-") + "|" + (configFolder != null ? configFolder.getAbsolutePath() : "-");
  }

  @Override
  public String toString() {
    return isLibDof() ? "libdof of \"" + vpx.emulator().getName() + "\"" : "DirectOutput";
  }
}
