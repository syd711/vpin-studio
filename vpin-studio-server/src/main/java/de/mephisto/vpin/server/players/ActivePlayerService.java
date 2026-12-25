package de.mephisto.vpin.server.players;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.players.PlayerSettings;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The active player is the built-in player who is currently playing on the cabinet: anonymous ("???") highscores
 * and achievements are credited to this player. Without a selection, or if the selected player was deleted, the
 * default (administrative) player is active.
 * <p>
 * Depends only on the {@link PlayerService} and the {@link PreferencesService}, so that services in the highscore
 * chain can use it without dependency cycles. Notifications and the frontend status handling live in
 * {@link ActivePlayerStatusListener}.
 */
@Service
public class ActivePlayerService implements InitializingBean, PlayerLifecycleListener {
  private final static Logger LOG = LoggerFactory.getLogger(ActivePlayerService.class);

  @Autowired
  private PlayerService playerService;

  @Autowired
  private PreferencesService preferencesService;

  private final List<ActivePlayerChangeListener> listeners = new CopyOnWriteArrayList<>();

  /**
   * How long a highscore file written after the end of a game belongs to the player of this game.
   */
  static final long LAST_GAME_MS = 10 * 60 * 1000;

  /** the players of the finished games by game id: their scores are read a while after the game has ended */
  private final Map<Integer, Long> gamePlayers = new ConcurrentHashMap<>();
  private int currentGameId = -1;
  private long lastGamePlayer = -1;
  private long lastGameEnd = 0;

  /**
   * @return the active player, the default player if none is selected, null if there are no players at all
   */
  @Nullable
  public Player getActivePlayer() {
    List<Player> players = playerService.getBuildInPlayers();
    long id = getActivePlayerId();
    if (id > 0) {
      for (Player player : players) {
        if (player.getId() != null && player.getId() == id) {
          return player;
        }
      }
    }
    return players.stream().filter(Player::isAdministrative).findFirst().orElse(null);
  }

  /**
   * @return the players that can be switched between, in switch order (by name, like the built-in player list)
   */
  @NonNull
  public List<Player> getSwitchablePlayers() {
    return playerService.getBuildInPlayers().stream().filter(p -> p.getId() != null).toList();
  }

  /**
   * Makes the given player the active one, a notification is shown on the cabinet.
   *
   * @return the active player, null if there is no player with the given id
   */
  @Nullable
  public Player setActivePlayer(long playerId) {
    return setActivePlayer(playerId, true);
  }

  /**
   * Makes the given player the active one.
   *
   * @param showNotification false for a switch in the Studio UI, the cabinet only shows switches made there
   * @return the active player, null if there is no player with the given id
   */
  @Nullable
  public synchronized Player setActivePlayer(long playerId, boolean showNotification) {
    Player player = playerService.getBuildInPlayer(playerId);
    if (player == null) {
      LOG.warn("Can't activate player {}, no such player.", playerId);
      return null;
    }
    Player previous = getActivePlayer();
    storeActivePlayerId(playerId);
    LOG.info("Active player is now \"{}\" ({})", player.getName(), player.getInitials());
    if (previous == null || !Objects.equals(previous.getId(), player.getId())) {
      notifyListeners(previous, player, showNotification);
    }
    return player;
  }

  /**
   * Switches to the next player, the last one wraps to the first.
   *
   * @return the new active player, null if there are less than two players
   */
  @Nullable
  public synchronized Player switchToNextPlayer() {
    List<Player> players = getSwitchablePlayers();
    if (players.size() < 2) {
      LOG.info("Player switch ignored, there are {} player(s).", players.size());
      return null;
    }
    Player active = getActivePlayer();
    int index = -1;
    for (int i = 0; i < players.size(); i++) {
      if (active != null && Objects.equals(players.get(i).getId(), active.getId())) {
        index = i;
        break;
      }
    }
    Player next = players.get((index + 1) % players.size());
    return setActivePlayer(next.getId());
  }

  /**
   * Resets the active player to the default player, unless the active player should be remembered.
   */
  public synchronized void resetIfNotRemembered(@NonNull String reason) {
    PlayerSettings settings = preferencesService.getJsonPreference(PreferenceNames.PLAYER_SETTINGS, PlayerSettings.class);
    if (settings != null && settings.isRememberActivePlayer()) {
      return;
    }
    if (getActivePlayerId() <= 0) {
      return;
    }
    Player previous = getActivePlayer();
    storeActivePlayerId(-1);
    Player active = getActivePlayer();
    LOG.info("Active player reset to the default player ({}).", reason);
    if (previous != null && active != null && !Objects.equals(previous.getId(), active.getId())) {
      notifyListeners(previous, active, true);
    }
  }

  //------------------------------------------- Players of the games --------------------------------------------------

  /**
   * The given game is played by the active player until {@link #gameEnded(int)}, also if the player is switched.
   */
  public synchronized void gameStarted(int gameId) {
    gameEnded();
    currentGameId = gameId;
  }

  /**
   * Keeps the active player as the player of the game: a later switch or reset does not affect the game anymore, although its
   * scores and achievements have not been read yet. Ignored if another game is running.
   */
  public synchronized void gameEnded(int gameId) {
    if (gameId == currentGameId) {
      gameEnded();
    }
  }

  /**
   * Ends the running game, if there is one.
   */
  public synchronized void gameEnded() {
    if (currentGameId < 0) {
      return;
    }
    Player player = getActivePlayer();
    if (player != null && player.getId() != null) {
      gamePlayers.put(currentGameId, player.getId());
      lastGamePlayer = player.getId();
      lastGameEnd = System.currentTimeMillis();
    }
    currentGameId = -1;
  }

  public synchronized boolean isGameRunning(int gameId) {
    return gameId >= 0 && gameId == currentGameId;
  }

  /**
   * @return the player of the last round of the given game, the active player if it is running or not known
   */
  @Nullable
  public synchronized Player getPlayerOfGame(int gameId) {
    Long playerId = gameId == currentGameId ? null : gamePlayers.get(gameId);
    Player player = playerId != null ? playerService.getBuildInPlayer(playerId) : null;
    return player != null ? player : getActivePlayer();
  }

  /**
   * @return the player of the game that has just ended, the active player if a game is running or the last one ended a while ago
   */
  @Nullable
  public synchronized Player getPlayerOfLastGame() {
    boolean recent = currentGameId < 0 && lastGamePlayer > 0 && System.currentTimeMillis() - lastGameEnd < LAST_GAME_MS;
    Player player = recent ? playerService.getBuildInPlayer(lastGamePlayer) : null;
    return player != null ? player : getActivePlayer();
  }

  public void addActivePlayerChangeListener(@NonNull ActivePlayerChangeListener listener) {
    listeners.add(listener);
  }

  private long getActivePlayerId() {
    Long id = preferencesService.getPreferenceValueLong(PreferenceNames.ACTIVE_PLAYER_ID, -1);
    return id != null ? id : -1;
  }

  private void storeActivePlayerId(long id) {
    try {
      // silent: the id is no setting a client has to reload
      preferencesService.savePreference(PreferenceNames.ACTIVE_PLAYER_ID, id, true);
    }
    catch (Exception e) {
      LOG.error("Failed to store the active player: {}", e.getMessage(), e);
    }
  }

  private void notifyListeners(@Nullable Player previous, @NonNull Player active, boolean showNotification) {
    for (ActivePlayerChangeListener listener : listeners) {
      try {
        listener.activePlayerChanged(previous, active, showNotification);
      }
      catch (Exception e) {
        LOG.error("Active player listener failed: {}", e.getMessage(), e);
      }
    }
  }

  //------------------------------------------- PlayerLifecycleListener -----------------------------------------------

  @Override
  public void playerCreated(@NonNull Player player) {
  }

  @Override
  public void playerUpdated(@NonNull Player player) {
  }

  @Override
  public void playerDeleted(@NonNull Player player) {
    if (player.getId() != null && player.getId() == getActivePlayerId()) {
      storeActivePlayerId(-1);
      Player active = getActivePlayer();
      LOG.info("The active player \"{}\" was deleted, the default player is active again.", player.getName());
      if (active != null) {
        // players are deleted in the Studio UI
        notifyListeners(player, active, false);
      }
    }
  }

  @Override
  public void afterPropertiesSet() {
    playerService.addPlayerLifecycleListener(this);
    resetIfNotRemembered("server start");
  }
}
