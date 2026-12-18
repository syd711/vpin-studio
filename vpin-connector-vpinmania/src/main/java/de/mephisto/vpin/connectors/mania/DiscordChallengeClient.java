package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.DiscordChallengeOptOutResponse;
import de.mephisto.vpin.connectors.mania.model.DiscordChallengesResponse;
import de.mephisto.vpin.connectors.mania.model.DiscordServer;
import de.mephisto.vpin.connectors.mania.model.DiscordServersResponse;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client for the Discord challenges of the current user and the challenge opt-outs of Discord servers and channels.
 * All operations require authentication (VPin-Token header).
 */
public class DiscordChallengeClient extends VPinManiaClientService {
  private final static Logger LOG = LoggerFactory.getLogger(DiscordChallengeClient.class);

  public DiscordChallengeClient(VPinManiaClient client) {
    super(client);
  }

  /**
   * Get the challenges the user has scores in and the running challenges of the Discord servers of the user,
   * together with the opt-outs of the user.
   * GET /api/user/discord/challenges
   *
   * @return challenges (running first) and opt-outs
   */
  public DiscordChallengesResponse getChallenges() {
    try {
      return getRestClient().get(API + "user/discord/challenges", DiscordChallengesResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Get Discord challenges failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Get Discord challenges failed: " + e.getMessage());
    }
  }

  /**
   * Get the Discord servers with the VPin Mania bot the user is a member of, with the channels that have challenges
   * and the opt-out state of both. Servers and channels the user opted out of that are no longer known are included
   * with a null name.
   * GET /api/user/discord/servers
   * Fails with 409 (CONFLICT) if the user has no linked Discord account.
   *
   * @return the servers, sorted by name
   */
  public List<DiscordServer> getServers() {
    try {
      DiscordServersResponse response = getRestClient().get(API + "user/discord/servers", DiscordServersResponse.class);
      return response != null ? response.getServers() : Collections.emptyList();
    }
    catch (HttpClientErrorException e) {
      LOG.error("Get Discord servers failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Get Discord servers failed: " + e.getMessage());
    }
  }

  /**
   * Stop participating in the challenges of a Discord server, or of a single channel.
   * Scores of the affected running challenges are removed, finished challenges keep their results.
   * POST /api/user/discord/challenges/optout
   *
   * @param guildId   the Discord server id
   * @param channelId the Discord channel id, null to opt out of the whole server
   * @return message response with the opt-outs of the user
   */
  public DiscordChallengeOptOutResponse optOut(@NonNull String guildId, @Nullable String channelId) throws Exception {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("guildId", guildId);
      if (channelId != null) {
        data.put("channelId", channelId);
      }
      return getRestClient().post(API + "user/discord/challenges/optout", data, DiscordChallengeOptOutResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Discord challenge opt-out failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Discord challenge opt-out failed: " + e.getMessage());
    }
  }

  /**
   * Participate again in the challenges of a Discord server or channel, scores count from now on.
   * DELETE /api/user/discord/challenges/optout?guildId=...&channelId=...
   *
   * @param guildId   the Discord server id
   * @param channelId the Discord channel id of a channel opt-out, null for a server opt-out
   * @return message response with the remaining opt-outs of the user
   */
  public DiscordChallengeOptOutResponse optIn(@NonNull String guildId, @Nullable String channelId) throws Exception {
    try {
      String path = API + "user/discord/challenges/optout?guildId=" + URLEncoder.encode(guildId, StandardCharsets.UTF_8);
      if (channelId != null) {
        path += "&channelId=" + URLEncoder.encode(channelId, StandardCharsets.UTF_8);
      }
      return getRestClient().exchange(path, HttpMethod.DELETE, HttpEntity.EMPTY, DiscordChallengeOptOutResponse.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Discord challenge opt-in failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Discord challenge opt-in failed: " + e.getMessage());
    }
  }
}
