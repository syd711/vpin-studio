package de.mephisto.vpin.server.highscores.parsing;

import de.mephisto.vpin.server.players.Player;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The players of the scores that are parsed for one query, e.g. for the ranking of all tables. Every database query returns
 * new player objects incl. the image of the avatar, so the scores of a player have to share one of them.
 * <p>
 * Only for the duration of a query and one thread, never keep it: changes of the players are not noticed.
 */
public class PlayerLookup {
  private final long serverId;
  private final Map<Object, Player> players = new HashMap<>();

  /**
   * @param serverId the Discord server to search for players that are not built-in ones
   */
  public PlayerLookup(long serverId) {
    this.serverId = serverId;
  }

  long getServerId() {
    return serverId;
  }

  /**
   * @param key the initials or the id of the player
   * @return the player for the key, null if there is none (which is remembered too)
   */
  @Nullable
  Player get(@NonNull Object key, @NonNull Supplier<Player> loader) {
    if (!players.containsKey(key)) {
      players.put(key, loader.get());
    }
    return players.get(key);
  }
}
