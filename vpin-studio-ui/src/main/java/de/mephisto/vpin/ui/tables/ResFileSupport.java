package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Decides whether the .res file of a table is used. The B2S plugin of VPX 10.9 does not read it, but the B2S server
 * does, which still shows the backglass if the plugin is disabled in the VPinballX.ini or in the table ini.
 */
public class ResFileSupport {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private ResFileSupport() {
  }

  /**
   * @param consumer called on the JavaFX thread: immediately for older VPX versions, otherwise once the server has
   *                 checked the plugin
   */
  public static void checkIgnored(@NonNull GameRepresentation game, @NonNull Consumer<Boolean> consumer) {
    GameEmulatorRepresentation emulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
    if (emulator == null || !emulator.isVpx109Emulator()) {
      consumer.accept(false);
      return;
    }
    JFXFuture.supplyAsync(() -> {
      try {
        return client.getBackglassServiceClient().isScreenResIgnored(game.getId());
      }
      catch (Exception e) {
        LOG.error("Failed to check if the .res file of \"{}\" is used: {}", game.getGameDisplayName(), e.getMessage());
        return false;
      }
    }).thenAcceptLater(consumer::accept);
  }
}
