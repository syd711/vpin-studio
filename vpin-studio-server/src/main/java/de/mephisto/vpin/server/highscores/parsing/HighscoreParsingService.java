package de.mephisto.vpin.server.highscores.parsing;

import java.util.HashMap;
import org.apache.commons.lang3.StringUtils;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.players.PlayerLifecycleListener;
import org.springframework.beans.factory.InitializingBean;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.AnonymousScores;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreRepository;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.system.SystemService;
import net.nvrams.mapping.spike.Spike2RankedScores;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * e.g.:
 * <p>
 * CANNON BALL CHAMPION
 * TEX - 50
 * <p>
 * GRAND CHAMPION
 * RRR      60.000.000
 * <p>
 * HIGHEST SCORES
 * 1) POP      45.000.000
 * 2) LTD      40.000.000
 * 3) ROB      35.000.000
 * 4) ZAB      30.000.000
 * <p>
 * PARTY CHAMPION
 * PAB      20.000.000
 */
@Service
public class HighscoreParsingService implements InitializingBean, PlayerLifecycleListener {
  private final static Logger LOG = LoggerFactory.getLogger(HighscoreParsingService.class);

  private static final String ANONYMOUS = "???";
  /** key of the default player in the {@link PlayerLookup}, no id and no initials */
  private static final Object DEFAULT_PLAYER = new Object();

  @Autowired
  private PlayerService playerService;

  @Autowired
  private ActivePlayerService activePlayerService;

  @Autowired
  private HighscoreRepository highscoreRepository;

  @Autowired
  private SystemService systemService;

  /**
   * Parses the scores, anonymous ("???") scores are credited to the player who was active when the score appeared
   * (see {@link #recordAnonymousScores}), to the default player if that is not known.
   */
  @NonNull
  public List<Score> parseScores(@NonNull Instant createdAt, @NonNull String raw, @Nullable Game game, long serverId) {
    return parseScores(createdAt, raw, game, new PlayerLookup(serverId));
  }

  /**
   * @param players shared by all calls of a query that parses the scores of several tables or versions
   */
  @NonNull
  public List<Score> parseScores(@NonNull Instant createdAt, @NonNull String raw, @Nullable Game game, @NonNull PlayerLookup players) {
    List<Score> scores = ScoreListFactory.create(raw, createdAt, game, systemService.getScoringDatabase());
    Map<Long, Long> anonymousPlayers = null;
    boolean spike2 = game != null && Spike2RankedScores.isSupportedRom(game.getRom());
    for (Score score : scores) {
      if (spike2 && score.getScore() == 0) {
        continue;
      }
      String initials = score.getPlayerInitials();
      if (!StringUtils.isEmpty(initials)) {
        score.setPlayer(players.get(initials, () -> playerService.getPlayerForInitials(players.getServerId(), initials)));
      }

      if (ANONYMOUS.equals(score.getPlayerInitials()) && score.getScore() > 0) {
        if (anonymousPlayers == null) {
          anonymousPlayers = loadAnonymousPlayers(game);
        }
        Player owner = resolveAnonymous(anonymousPlayers, score.getScore(), players);
        if (owner != null) {
          score.setPlayer(owner);
          score.setPlayerInitials(owner.getInitials());
        }
      }
    }

    return scores;
  }

  /**
   * Credits the anonymous scores that are new in the new highscore to the player of the game. Must be called before the new
   * highscore is parsed.
   * <p>
   * Only scans after a game credit new scores. All others (first scan, copied tables, restored backups, ...) find scores that
   * have been made some time ago, they belong to the default player. The exception are scores that another table with the same
   * highscore file knows already, e.g. if VPX 10.8 and 10.9 share the nvram folder: they keep their player.
   *
   * @param filename the file the new highscore has been read from
   * @return the updated mapping for {@link Highscore#setAnonymousPlayers(String)}, null if nothing has changed
   */
  @Nullable
  public String recordAnonymousScores(@NonNull Highscore highscore, @Nullable String filename, @Nullable String oldRaw, @NonNull String newRaw,
                                      @Nullable Game game, @NonNull EventOrigin eventOrigin) {
    Set<Long> newValues = anonymousScoreValues(newRaw, game);
    if (newValues.isEmpty()) {
      return null;
    }
    newValues.removeAll(anonymousScoreValues(oldRaw, game));
    Map<Long, Long> mapping = AnonymousScores.parse(highscore.getAnonymousPlayers());
    newValues.removeAll(mapping.keySet());
    if (newValues.isEmpty()) {
      return null;
    }
    Map<Long, Long> shared = loadSharedAnonymousPlayers(highscore.getGameId(), filename);
    Player player = getPlayerOfNewScores(highscore.getGameId(), eventOrigin);
    boolean changed = false;
    for (Long value : newValues) {
      Long playerId = shared.get(value);
      if (playerId == null && player != null) {
        playerId = player.getId();
      }
      if (playerId != null) {
        mapping.put(value, playerId);
        changed = true;
        LOG.info("Anonymous score {} of game {} is credited to the player with id {} ({}).", value, highscore.getGameId(), playerId, eventOrigin);
      }
    }
    return changed ? AnonymousScores.write(mapping) : null;
  }

  /**
   * @return the player new scores belong to, null if the scan has not been triggered by a game
   */
  @Nullable
  private Player getPlayerOfNewScores(int gameId, @NonNull EventOrigin eventOrigin) {
    return switch (eventOrigin) {
      // COMPETITION_UPDATE: the scan for a screenshot during the game
      case TABLE_EXIT_EVENT, FRONTEND_LAUNCH_EVENT, COMPETITION_UPDATE -> activePlayerService.getPlayerOfGame(gameId);
      // all tables that use the file are scanned, not only the one that was played
      case HIGHSCORE_FILE_CHANGE -> activePlayerService.getPlayerOfLastGame();
      default -> null;
    };
  }

  /**
   * The players of the anonymous scores of the other tables that read the same highscore file.
   */
  @NonNull
  private Map<Long, Long> loadSharedAnonymousPlayers(int gameId, @Nullable String filename) {
    Map<Long, Long> result = new HashMap<>();
    if (StringUtils.isEmpty(filename)) {
      return result;
    }
    for (Highscore other : highscoreRepository.findByFilename(filename)) {
      if (other.getGameId() != gameId) {
        AnonymousScores.parse(other.getAnonymousPlayers()).forEach(result::putIfAbsent);
      }
    }
    return result;
  }

  @NonNull
  private Set<Long> anonymousScoreValues(@Nullable String raw, @Nullable Game game) {
    Set<Long> values = new HashSet<>();
    if (raw == null) {
      return values;
    }
    for (Score score : ScoreListFactory.create(raw, Instant.now(), game, systemService.getScoringDatabase())) {
      if (ANONYMOUS.equals(score.getPlayerInitials()) && score.getScore() > 0) {
        values.add(score.getScore());
      }
    }
    return values;
  }

  @NonNull
  private Map<Long, Long> loadAnonymousPlayers(@Nullable Game game) {
    if (game == null) {
      return Collections.emptyMap();
    }
    try {
      return highscoreRepository.findByGameId(game.getId())
          .map(h -> AnonymousScores.parse(h.getAnonymousPlayers()))
          .orElse(Collections.emptyMap());
    }
    catch (Exception e) {
      LOG.warn("Failed to read the anonymous scores of {}: {}", game.getGameDisplayName(), e.getMessage());
      return Collections.emptyMap();
    }
  }

  @Nullable
  private Player resolveAnonymous(@NonNull Map<Long, Long> anonymousPlayers, long score, @NonNull PlayerLookup players) {
    Long playerId = anonymousPlayers.get(score);
    if (playerId != null) {
      Player player = players.get(playerId, () -> playerService.getBuildInPlayer(playerId));
      if (player != null) {
        return player;
      }
    }
    // unknown (scores from before the active player) or the player was deleted
    return players.get(DEFAULT_PLAYER, playerService::getAdminPlayer);
  }

  //------------------------------------------- PlayerLifecycleListener -----------------------------------------------

  /**
   * Ids of deleted players are used again, the new player must not get the scores of the deleted one.
   */
  private void removeAnonymousPlayer(@NonNull Player player) {
    if (player.getId() == null) {
      return;
    }
    for (Highscore highscore : highscoreRepository.findByAnonymousPlayersIsNotNull()) {
      Map<Long, Long> mapping = AnonymousScores.parse(highscore.getAnonymousPlayers());
      if (mapping.values().removeIf(id -> id.equals(player.getId()))) {
        highscore.setAnonymousPlayers(AnonymousScores.write(mapping));
        highscoreRepository.saveAndFlush(highscore);
      }
    }
  }

  /**
   * Removes the scores of a player that was deleted by an older version.
   */
  @Override
  public void playerCreated(@NonNull Player player) {
    removeAnonymousPlayer(player);
  }

  @Override
  public void playerUpdated(@NonNull Player player) {
  }

  @Override
  public void playerDeleted(@NonNull Player player) {
    removeAnonymousPlayer(player);
  }

  @Override
  public void afterPropertiesSet() {
    playerService.addPlayerLifecycleListener(this);
  }
}
