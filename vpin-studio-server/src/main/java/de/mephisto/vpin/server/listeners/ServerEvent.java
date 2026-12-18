package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.restclient.doftester.ServerEventType;
import de.mephisto.vpin.server.games.Game;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A server event published with Spring's {@code ApplicationEventPublisher} by producers that have no listener
 * interface (achievements, Discord, iScored), consumed e.g. by the custom DOF events.
 *
 * @param game the table of the event, null if it has none
 */
public record ServerEvent(@NonNull ServerEventType type, @Nullable Game game) {
}
