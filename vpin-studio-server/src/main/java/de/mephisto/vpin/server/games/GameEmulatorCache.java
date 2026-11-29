package de.mephisto.vpin.server.games;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The cached games of one emulator, thread safe and indexed by game id.
 * A cache is either fully loaded (built from the complete game list of the emulator) or a partial stub that only
 * contains the games fetched one by one through {@link GameCachingService#getGame(int)}.
 */
class GameEmulatorCache {
  private final Map<Integer, Game> games = new ConcurrentHashMap<>();
  private final List<Integer> pendingNewGameIds = new ArrayList<>();
  private final boolean fullyLoaded;

  public GameEmulatorCache() {
    this.fullyLoaded = false;
  }

  public GameEmulatorCache(@NonNull List<Game> gamesByEmulator) {
    for (Game game : gamesByEmulator) {
      games.put(game.getId(), game);
    }
    this.fullyLoaded = true;
  }

  public boolean isFullyLoaded() {
    return fullyLoaded;
  }

  @Nullable
  public Game get(int gameId) {
    return games.get(gameId);
  }

  public boolean contains(int gameId) {
    return games.containsKey(gameId);
  }

  /**
   * Adds the game or replaces the cached instance with the same id, so the game never disappears from the list.
   */
  public void put(@NonNull Game game) {
    games.put(game.getId(), game);
  }

  public void delete(int gameId) {
    games.remove(gameId);
  }

  public synchronized void addPendingNewGameId(int gameId) {
    pendingNewGameIds.add(gameId);
  }

  public synchronized List<Integer> drainPendingNewGameIds() {
    List<Integer> ids = new ArrayList<>(pendingNewGameIds);
    pendingNewGameIds.clear();
    return ids;
  }

  public List<Game> getGames() {
    return new ArrayList<>(games.values());
  }

  public List<Game> findGames(@NonNull Predicate<Game> filter) {
    return games.values().stream().filter(filter).toList();
  }
}
