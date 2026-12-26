package de.mephisto.vpin.server.mania;

import de.mephisto.vpin.server.players.PlayerLifecycleListener;
import org.springframework.beans.factory.InitializingBean;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
public class ManiaServiceCache implements InitializingBean, PlayerLifecycleListener {
  private final static Logger LOG = LoggerFactory.getLogger(ManiaServiceCache.class);

  @Autowired
  private GameService gameService;

  @Autowired
  private PlayerService playerService;

  private ManiaService maniaService;
  /**
   * The accounts by player initials, empty for players without an existing account. Null if not loaded yet.
   * Both maps are filled and cleared by different threads, so they are never modified, only replaced.
   */
  private volatile Map<String, Optional<Account>> playerCache = null;
  private volatile Map<String, List<Game>> gamesByVpsId = Collections.emptyMap();

  public boolean clear() {
    playerCache = null;
    gamesByVpsId = Collections.emptyMap();
    LOG.info("Mania service cache has been cleared.");
    return true;
  }

  public void clearGames() {
    if (!gamesByVpsId.isEmpty()) {
      gamesByVpsId = Collections.emptyMap();
      LOG.info("Mania games cache has been cleared.");
    }
  }

  /**
   * Clears the games cache if the VPS mapping of the given game differs from the cached one.
   */
  public void invalidateIfVpsMappingChanged(@NonNull Game game) {
    if (gamesByVpsId.isEmpty()) {
      return;
    }

    Game cachedGame = null;
    for (List<Game> games : gamesByVpsId.values()) {
      for (Game g : games) {
        if (g.getId() == game.getId()) {
          cachedGame = g;
          break;
        }
      }
    }

    String cachedTableId = cachedGame != null ? cachedGame.getExtTableId() : null;
    String cachedVersionId = cachedGame != null ? cachedGame.getExtTableVersionId() : null;
    if (!Objects.equals(StringUtils.trimToNull(cachedTableId), StringUtils.trimToNull(game.getExtTableId()))
        || !Objects.equals(StringUtils.trimToNull(cachedVersionId), StringUtils.trimToNull(game.getExtTableVersionId()))) {
      LOG.info("VPS mapping of \"{}\" has changed, clearing Mania games cache.", game.getGameDisplayName());
      clearGames();
    }
  }

  public List<Account> getCachedPlayerAccounts() {
    Map<String, Optional<Account>> accounts = playerCache;
    return accounts == null ? new ArrayList<>() : new ArrayList<>(accounts.values().stream().flatMap(Optional::stream).toList());
  }

  /**
   * @throws RuntimeException if the accounts of the players could not be loaded from VPin Mania. Nothing is cached then,
   *                          otherwise the scores of these players would be skipped until the cache is cleared.
   */
  public void preCache() {
    if (gamesByVpsId.isEmpty()) {
      Map<String, List<Game>> loadedGames = new HashMap<>();
      List<Game> knownGames = new ArrayList<>(gameService.getKnownGames(-1));
      knownGames.addAll(gameService.getKnownFpGames(-1));
      for (Game game : knownGames) {
        if (game == null) {
          continue;
        }
        if (StringUtils.isEmpty(game.getExtTableId())) {
          LOG.info("Skipped highscore sync for \"{}\", because invalid VPS mapping", game.getGameDisplayName());
        }
        else {
          loadedGames.computeIfAbsent(game.getExtTableId(), id -> new ArrayList<>()).add(game);
        }
      }
      gamesByVpsId = loadedGames;
    }

    //preload players
    if (playerCache == null) {
      Map<String, Optional<Account>> accounts = new HashMap<>();
      List<Player> buildInPlayers = playerService.getBuildInPlayers();
      for (Player buildInPlayer : buildInPlayers) {
        //players without an account are not requested, an empty search term would return all accounts
        if (!StringUtils.isEmpty(buildInPlayer.getManiaAccountUuid())) {
          Account account = maniaService.getClient().getAccountClient().findAccountByUuid(buildInPlayer.getManiaAccountUuid());
          accounts.put(buildInPlayer.getInitials(), Optional.ofNullable(account));
        }
      }
      playerCache = accounts;
    }
  }

  public List<Game> getGamesByVpsId(String vpsTableId) {
    return gamesByVpsId.getOrDefault(vpsTableId, Collections.emptyList());
  }

  public boolean containsAccountForInitials(String playerInitials) {
    return getAccountForInitials(playerInitials) != null;
  }

  @Nullable
  public Account getAccountForInitials(String playerInitials) {
    Map<String, Optional<Account>> accounts = playerCache;
    return accounts == null ? null : accounts.getOrDefault(playerInitials, Optional.empty()).orElse(null);
  }

  public void setManiaService(ManiaService maniaService) {
    this.maniaService = maniaService;
  }

  //-------------------- PlayerLifecycleListener: the accounts are cached by the initials of the players ----------------

  @Override
  public void playerCreated(@NonNull Player player) {
    playerCache = null;
  }

  @Override
  public void playerUpdated(@NonNull Player player) {
    playerCache = null;
  }

  @Override
  public void playerDeleted(@NonNull Player player) {
    playerCache = null;
  }

  @Override
  public void afterPropertiesSet() {
    playerService.addPlayerLifecycleListener(this);
  }
}
