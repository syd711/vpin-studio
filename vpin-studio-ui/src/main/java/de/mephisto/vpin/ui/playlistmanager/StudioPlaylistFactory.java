package de.mephisto.vpin.ui.playlistmanager;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.connectors.iscored.GameRoom;
import de.mephisto.vpin.connectors.iscored.IScored;
import de.mephisto.vpin.connectors.iscored.IScoredGame;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.competitions.CompetitionRepresentation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

import static de.mephisto.vpin.ui.Studio.client;

public class StudioPlaylistFactory {
  private final static Logger LOG = LoggerFactory.getLogger(StudioPlaylistFactory.class);

  public final static List<PlaylistTemplatesController.PlaylistTemplate> TEMPLATE_LIST = Arrays.asList(
      new PlaylistTemplatesController.PlaylistTemplate(0, Messages.get("dialog.playlist_template_iscored_visible")),
      new PlaylistTemplatesController.PlaylistTemplate(1, Messages.get("dialog.playlist_template_iscored_hidden")),
//      new PlaylistTemplatesController.PlaylistTemplate(2, "Tables where I have no highscore"),
      new PlaylistTemplatesController.PlaylistTemplate(3, Messages.get("dialog.playlist_template_pup_pack"))
  );

  public static List<GameRepresentation> create(int templateId, int count, boolean shuffle) {
    List<GameRepresentation> result = new ArrayList<>();
    switch (templateId) {
      case 0: {
        List<CompetitionRepresentation> iScoredSubscriptions = client.getCompetitionService().getIScoredSubscriptions();
        for (CompetitionRepresentation value : iScoredSubscriptions) {
          GameRoom gameRoom = IScored.getGameRoom(value.getUrl(), false);
          IScoredGame gameByVps = gameRoom != null ? gameRoom.getGameByVps(value.getVpsTableId(), value.getVpsTableVersionId()) : null;
          if (gameByVps != null && !gameByVps.isGameHidden()) {
            addSubscribedGames(result, value);
          }
        }
        break;
      }
      case 1: {
        List<CompetitionRepresentation> iScoredSubscriptions = client.getCompetitionService().getIScoredSubscriptions();
        for (CompetitionRepresentation iScoredSubscription : iScoredSubscriptions) {
          addSubscribedGames(result, iScoredSubscription);
        }
        break;
      }
      case 3: {
        List<GameRepresentation> vpxGamesCached = client.getGameService().getVpxGamesCached();
        for (GameRepresentation gameRepresentation : vpxGamesCached) {
          if (gameRepresentation.getPupPackName() != null) {
            result.add(gameRepresentation);
          }
        }
        break;
      }
      default: {
        LOG.error("No valid playlist template found for id {}", templateId);
      }
    }

    Collections.sort(result, Comparator.comparing(o -> o.getGameDisplayName().toLowerCase()));
    if (shuffle) {
      Collections.shuffle(result);
    }
    if (count > 0) {
      result = result.subList(0, Math.min(count, result.size()));
    }
    return result;
  }

  /**
   * iScored subscriptions are not bound to a game id: all tables with the VPS table and version belong to them, and
   * several subscriptions may match the same table.
   */
  private static void addSubscribedGames(List<GameRepresentation> result, CompetitionRepresentation subscription) {
    if (subscription.getVpsTableId() == null) {
      return;
    }
    for (GameRepresentation game : client.getGameService().getGamesByVpsTable(subscription.getVpsTableId(), subscription.getVpsTableVersionId())) {
      if (result.stream().noneMatch(g -> g.getId() == game.getId())) {
        result.add(game);
      }
    }
  }

  //could be used instead of SQL
  private static List<GameRepresentation> getByVPSFeature(String feature) {
    List<GameRepresentation> result = new ArrayList<>();
    List<GameEmulatorRepresentation> gameEmulators = client.getEmulatorService().getValidatedGameEmulators();
    for (GameEmulatorRepresentation gameEmulator : gameEmulators) {
      List<GameRepresentation> gamesByEmulator = client.getGameService().getGamesByEmulator(gameEmulator.getId());
      for (GameRepresentation gameRepresentation : gamesByEmulator) {
        VpsTable vpsTable = client.getVpsService().getTableById(gameRepresentation.getExtTableId());
        if (vpsTable != null) {
          VpsTableVersion tableVersion = vpsTable.getTableVersionById(gameRepresentation.getExtTableVersionId());
          if (tableVersion != null && tableVersion.getFeatures() != null && tableVersion.getFeatures().contains(feature)) {
            result.add(gameRepresentation);
          }
        }
      }
    }
    return result;
  }
}
