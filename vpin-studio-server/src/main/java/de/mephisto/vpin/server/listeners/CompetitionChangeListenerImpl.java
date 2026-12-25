package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionLifecycleService;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import org.apache.commons.lang3.StringUtils;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class CompetitionChangeListenerImpl extends DefaultCompetitionChangeListener implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(CompetitionChangeListenerImpl.class);

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private CompetitionLifecycleService competitionLifecycleService;

  @Autowired
  private GameService gameService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Override
  public void competitionStarted(@NonNull Competition competition) {
    refreshBadge(competition);
  }

  @Override
  public void competitionChanged(@NonNull Competition competition) {
    refreshBadge(competition);
  }

  @Override
  public void competitionDeleted(@NonNull Competition competition) {
    //iScored subscriptions belong to all installed copies of the table
    if (CompetitionType.ISCORED.name().equals(competition.getType())) {
      if (competition.getVpsTableId() != null) {
        for (Game match : gameService.getVpxAndFpGamesByVpsTableId(competition.getVpsTableId(), competition.getVpsTableVersionId())) {
          if (!competitionService.isWheelBadgeClaimed(match, competition.getId())) {
            frontendStatusService.deAugmentWheel(match);
          }
        }
      }
      return;
    }

    Game game = gameService.getGame(competition.getGameId());
    if (game == null) {
      game = gameService.getGameByVpsTable(competition.getVpsTableId(), competition.getVpsTableVersionId());
    }

    //the wheel has a single badge, keep it if another active competition of the table still uses it
    if (game != null && !competitionService.isWheelBadgeClaimed(game, competition.getId())) {
      frontendStatusService.deAugmentWheel(game);
    }
  }

  private void refreshBadge(@NonNull Competition competition) {
    Game game = gameService.getGame(competition.getGameId());
    boolean active = competition.isActive();

    //the data has already been saved, check other changes, like the badge
    if (game != null && active) {
      boolean wheelAugmented = frontendStatusService.isWheelAugmented(game);
      boolean setBadge = !StringUtils.isEmpty(competition.getBadge());
      if (setBadge && !wheelAugmented) {
        frontendStatusService.augmentWheel(game, competition.getBadge());
      }
      else if (!setBadge && wheelAugmented && !competitionService.isWheelBadgeClaimed(game, competition.getId())) {
        frontendStatusService.deAugmentWheel(game);
      }
    }
    runCheckedDeAugmentation(competitionService, gameService, frontendStatusService);
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    competitionLifecycleService.addCompetitionChangeListener(this);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
