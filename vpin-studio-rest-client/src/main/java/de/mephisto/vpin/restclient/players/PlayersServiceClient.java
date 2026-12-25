package de.mephisto.vpin.restclient.players;

import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.highscores.ScoreSummaryRepresentation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;


/*********************************************************************************************************************
 * Player
 ********************************************************************************************************************/
public class PlayersServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public PlayersServiceClient(VPinStudioClient client) {
    super(client);
  }

  public PlayerRepresentation savePlayer(PlayerRepresentation p) throws Exception {
    try {
      PlayerRepresentation saved = getRestClient().post(API + "players/save", p, PlayerRepresentation.class);
      //the WOVP API key is stored on the player, the server has validated a new key already
      client.getWovpService().invalidateApiKeyPlayers();
      return saved;
    } catch (Exception e) {
      LOG.error("Failed to save player: " + e.getMessage(), e);
      throw e;
    }
  }

  public void deletePlayer(PlayerRepresentation p) {
    try {
      getRestClient().delete(API + "players/" + p.getId());
      client.getWovpService().invalidateApiKeyPlayers();
    } catch (Exception e) {
      LOG.error("Failed to delete player: " + e.getMessage(), e);
      throw e;
    }
  }

  public List<PlayerRepresentation> getPlayers() {
    return Arrays.asList(getRestClient().get(API + "players", PlayerRepresentation[].class));
  }

  public List<PlayerRepresentation> getPlayers(PlayerDomain domain) {
    return Arrays.asList(getRestClient().get(API + "players/domain/" + domain.name(), PlayerRepresentation[].class));
  }

  public PlayerRepresentation getPlayer(long serverId, String initials) {
    try {
      return getRestClient().get(API + "players/player/" + serverId + "/" + initials, PlayerRepresentation.class);
    } catch (Exception e) {
      //ignore
    }
    return null;
  }

  public List<RankedPlayerRepresentation> getRankedPlayers() {
    return Arrays.asList(getRestClient().get(API + "players/ranked", RankedPlayerRepresentation[].class));
  }

  public ScoreSummaryRepresentation getPlayerScores(String initials) {
    return getRestClient().get(API + "players/highscores/" + URLEncoder.encode(initials, StandardCharsets.UTF_8), ScoreSummaryRepresentation.class);
  }

  /**
   * @return the player who is currently playing on the cabinet (the default player if none was selected), null if
   * there are no players
   */
  public PlayerRepresentation getActivePlayer() {
    try {
      return getRestClient().get(API + "players/active", PlayerRepresentation.class);
    } catch (Exception e) {
      LOG.info("No active player: {}", e.getMessage());
    }
    return null;
  }

  public PlayerRepresentation setActivePlayer(long playerId) {
    return getRestClient().put(API + "players/active/" + playerId, new HashMap<>(), PlayerRepresentation.class);
  }

  /**
   * Switches to the next player, the last one wraps to the first.
   */
  public PlayerRepresentation switchToNextPlayer() {
    return getRestClient().post(API + "players/active/next", new HashMap<>(), PlayerRepresentation.class);
  }

  public PlayerRepresentation getDefaultPlayer() {
    List<PlayerRepresentation> players = this.getPlayers();
    for (PlayerRepresentation player : players) {
      if (player.isAdministrative()) {
        return player;
      }
    }
    return null;
  }
}
