package de.mephisto.vpin.server.competitions;

import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreRepository;
import de.mephisto.vpin.server.highscores.HighscoreVersion;
import de.mephisto.vpin.server.highscores.HighscoreVersionRepository;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Keeps the competitions of a table that is moved or copied to another emulator: it gets a new game id there.
 */
@Service
public class CompetitionGameMoveService {
  private final static Logger LOG = LoggerFactory.getLogger(CompetitionGameMoveService.class);

  @Autowired
  private CompetitionsRepository competitionsRepository;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private HighscoreRepository highscoreRepository;

  @Autowired
  private HighscoreVersionRepository highscoreVersionRepository;

  @Autowired
  private FrontendStatusService frontendStatusService;

  /**
   * The competition ids of the moved or copied table. A moved table keeps all of its competitions. A copy only keeps the
   * iScored ones, which match all tables with the VPS version, the other types belong to a single table.
   *
   * @param original the ids of the original table
   * @param target   the ids the target table has already, i.e. if an existing table is overwritten
   */
  @Nullable
  public static String resolveTourneyId(@Nullable String original, @Nullable String target, boolean move) {
    List<String> result = new ArrayList<>();
    for (String id : StringUtils.split(StringUtils.defaultString(target), ',')) {
      if (!StringUtils.isBlank(id)) {
        result.add(id);
      }
    }
    String iScored = "/" + CompetitionType.ISCORED.name().toLowerCase() + "/";
    for (String id : StringUtils.split(StringUtils.defaultString(original), ',')) {
      if (StringUtils.isBlank(id) || result.stream().anyMatch(id::equalsIgnoreCase)) {
        continue;
      }
      if (move || id.toLowerCase().contains(iScored) || !id.toLowerCase().startsWith("vps://competition/")) {
        result.add(id);
      }
    }
    return result.isEmpty() && original == null ? target : String.join(",", result);
  }

  /**
   * Assigns the competitions and the recorded scores to the moved table. The scores keep their dates, scores from before
   * the start of a competition would count for it otherwise. Must be called before the original table is deleted.
   */
  public void reassign(int oldGameId, int newGameId) {
    if (oldGameId == newGameId) {
      return;
    }
    try {
      for (Competition competition : competitionsRepository.findByGameId(oldGameId)) {
        competition.setGameId(newGameId);
        competitionsRepository.saveAndFlush(competition);
        LOG.info("Assigned {} to the moved table (game id {} -> {})", competition, oldGameId, newGameId);
      }
      reassignScores(oldGameId, newGameId);
    }
    catch (Exception e) {
      LOG.error("Failed to assign the competitions and scores of game {} to {}: {}", oldGameId, newGameId, e.getMessage(), e);
    }
  }

  private void reassignScores(int oldGameId, int newGameId) {
    Optional<Highscore> oldHighscore = highscoreRepository.findByGameId(oldGameId);
    if (oldHighscore.isEmpty()) {
      return;
    }
    Highscore highscore = oldHighscore.get();
    //the moved table has been scanned already, all of its scores are dated with the time of the move
    Optional<Highscore> scanned = highscoreRepository.findByGameId(newGameId);
    if (scanned.isPresent()) {
      highscore.setFilename(scanned.get().getFilename());
      highscoreRepository.deleteById(scanned.get().getId());
      highscoreRepository.flush();
    }
    highscoreVersionRepository.deleteAll(highscoreVersionRepository.findByGameIdOrderByCreatedAtDesc(newGameId));

    highscore.setGameId(newGameId);
    highscoreRepository.saveAndFlush(highscore);
    List<HighscoreVersion> versions = highscoreVersionRepository.findByGameIdOrderByCreatedAtDesc(oldGameId);
    versions.forEach(version -> version.setGameId(newGameId));
    highscoreVersionRepository.saveAllAndFlush(versions);
    LOG.info("Assigned the highscore and {} highscore version(s) of game {} to {}", versions.size(), oldGameId, newGameId);
  }

  /**
   * Adds the badge of the active competition of the game to its wheel icon.
   */
  public void refreshWheelBadge(@Nullable Game game) {
    if (game == null) {
      return;
    }
    try {
      competitionService.getWheelBadgeOwner(game, c -> false)
          .ifPresent(competition -> frontendStatusService.augmentWheel(game, competition.getBadge()));
    }
    catch (Exception e) {
      LOG.error("Failed to add the competition badge to the wheel of {}: {}", game, e.getMessage(), e);
    }
  }
}
