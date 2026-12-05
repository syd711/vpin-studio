package de.mephisto.vpin.server.highscores.parsing;

import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.AnonymousScores;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreRepository;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.system.SystemService;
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
public class HighscoreParsingService {
  private final static Logger LOG = LoggerFactory.getLogger(HighscoreParsingService.class);

  private static final String ANONYMOUS = "???";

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
    List<Score> scores = ScoreListFactory.create(raw, createdAt, game, systemService.getScoringDatabase());
    Map<Long, Long> anonymousPlayers = null;
    for (Score score : scores) {
      Player player = playerService.getPlayerForInitials(serverId, score.getPlayerInitials());
      score.setPlayer(player);

      if (ANONYMOUS.equals(score.getPlayerInitials()) && score.getScore() > 0) {
        if (anonymousPlayers == null) {
          anonymousPlayers = loadAnonymousPlayers(game);
        }
        Player owner = resolveAnonymous(anonymousPlayers, score.getScore());
        if (owner != null) {
          score.setPlayer(owner);
          score.setPlayerInitials(owner.getInitials());
        }
      }
    }

    return scores;
  }

  /**
   * Credits the anonymous scores that are new in the new highscore to the active player.
   * Must be called before the new highscore is parsed.
   *
   * @return the updated mapping for {@link Highscore#setAnonymousPlayers(String)}, null if nothing has changed
   */
  @Nullable
  public String recordAnonymousScores(@NonNull Highscore highscore, @Nullable String oldRaw, @NonNull String newRaw, @Nullable Game game) {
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
    Player active = activePlayerService.getActivePlayer();
    if (active == null || active.getId() == null) {
      return null;
    }
    for (Long value : newValues) {
      mapping.put(value, active.getId());
      LOG.info("Anonymous score {} of game {} is credited to the active player \"{}\".", value, highscore.getGameId(), active.getName());
    }
    return AnonymousScores.write(mapping);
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
  private Player resolveAnonymous(@NonNull Map<Long, Long> anonymousPlayers, long score) {
    Long playerId = anonymousPlayers.get(score);
    if (playerId != null) {
      Player player = playerService.getBuildInPlayer(playerId);
      if (player != null) {
        return player;
      }
    }
    // unknown (scores from before the active player) or the player was deleted
    return playerService.getAdminPlayer();
  }
}
