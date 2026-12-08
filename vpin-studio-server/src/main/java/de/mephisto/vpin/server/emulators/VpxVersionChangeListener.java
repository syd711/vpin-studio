package de.mephisto.vpin.server.emulators;

import de.mephisto.vpin.server.games.GameEmulator;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Notified when the version of a VPX installation changed while the server is running, e.g. after a VPX update by
 * the component updater.
 */
public interface VpxVersionChangeListener {
  void vpxVersionChanged(@NonNull GameEmulator emulator, @Nullable String oldVersion);
}
