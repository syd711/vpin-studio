package de.mephisto.vpin.server.players;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public interface ActivePlayerChangeListener {
  /**
   * @param previous the player that was active before, null if there was none
   * @param active           the player that is active now
   * @param showNotification false if the player was switched in the Studio UI: no notification on the cabinet
   */
  void activePlayerChanged(@Nullable Player previous, @NonNull Player active, boolean showNotification);
}
