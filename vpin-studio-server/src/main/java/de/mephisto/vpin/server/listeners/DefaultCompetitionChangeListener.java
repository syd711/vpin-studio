package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionChangeListener;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;

import java.util.Set;
import java.util.stream.Collectors;

abstract public class DefaultCompetitionChangeListener implements CompetitionChangeListener {

  /**
   * Checks if there are any augmented wheel icons that do not belong
   * to any active competition anymore.
   */
  protected void runCheckedDeAugmentation(CompetitionService competitionService, GameService gameService, FrontendStatusService frontendStatusService) {
    Set<Integer> competedGameIds = competitionService.getFinishedByDateCompetitions().stream()
        .map(Competition::getGameId)
        .filter(id -> id > 0)
        .collect(Collectors.toSet());
    for (Integer competedGameId : competedGameIds) {
      Game game = gameService.getGame(competedGameId);
      if (game != null && !competitionService.isWheelBadgeClaimed(game, (Long) null)) {
        frontendStatusService.deAugmentWheel(game);
      }
    }
  }
}
