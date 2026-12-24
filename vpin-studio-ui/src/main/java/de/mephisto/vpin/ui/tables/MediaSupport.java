package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;

/**
 * Decides whether the media actions (asset manager, asset manager view, media uploads) are available and which tables
 * the media recorder and the designer (highscore cards, wheels, instruction cards) list.
 * The frontends support media for all emulators. In Standalone mode there is no frontend, the media is only used by
 * VPX itself, so the actions are limited to VPX 10.9 emulators.
 */
public class MediaSupport {

  private MediaSupport() {
  }

  /**
   * @param emulator the emulator selection, null or the "All VPX Tables" entry for all VPX emulators
   */
  public static boolean isSupported(@Nullable GameEmulatorRepresentation emulator) {
    // the emulators are only needed for Standalone mode, so they are not resolved for the other frontends
    if (!Features.MEDIA_ENABLED || !Features.IS_STANDALONE) {
      return Features.MEDIA_ENABLED;
    }
    List<GameEmulatorRepresentation> selected = client.getEmulatorService().isAllVpx(emulator)
        ? client.getEmulatorService().getVpxGameEmulators() : List.of(emulator);
    return selected.stream().anyMatch(GameEmulatorRepresentation::isVpx109Emulator);
  }

  /**
   * @return true if there is any emulator with media support
   */
  public static boolean isSupportedByAnyEmulator() {
    if (!Features.MEDIA_ENABLED || !Features.IS_STANDALONE) {
      return Features.MEDIA_ENABLED;
    }
    return client.getEmulatorService().getVpxGameEmulators().stream().anyMatch(GameEmulatorRepresentation::isVpx109Emulator);
  }

  public static boolean isSupported(@NonNull GameRepresentation game) {
    if (!Features.MEDIA_ENABLED || !Features.IS_STANDALONE) {
      return Features.MEDIA_ENABLED;
    }
    GameEmulatorRepresentation emulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
    return emulator != null && emulator.isVpx109Emulator();
  }

  /**
   * @return the emulators of a selection combo that support media. The "All VPX Tables" entry is only kept if there is
   * more than one of them.
   */
  public static List<GameEmulatorRepresentation> filterEmulators(@NonNull List<GameEmulatorRepresentation> emulators) {
    if (!Features.IS_STANDALONE) {
      return emulators;
    }
    long count = emulators.stream().filter(GameEmulatorRepresentation::isVpx109Emulator).count();
    return emulators.stream()
        .filter(e -> e.isVpx109Emulator() || (count > 1 && client.getEmulatorService().isAllVpx(e)))
        .collect(Collectors.toList());
  }
}
