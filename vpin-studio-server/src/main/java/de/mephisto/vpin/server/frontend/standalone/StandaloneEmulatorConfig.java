package de.mephisto.vpin.server.frontend.standalone;

import org.jspecify.annotations.Nullable;

/**
 * The configuration of a VPX installation of the Standalone mode, see {@link StandaloneEmulatorStore}.
 * Empty values are null, the defaults are resolved by the {@link StandaloneConnector}.
 *
 * @param tablesDir  null for the "Tables" folder of the installation folder
 * @param executable absolute or relative to the installation folder, null to detect it
 */
public record StandaloneEmulatorConfig(int id, @Nullable String name, @Nullable String description, @Nullable String installationDir,
                                       @Nullable String tablesDir, @Nullable String executable, boolean enabled) {
}
