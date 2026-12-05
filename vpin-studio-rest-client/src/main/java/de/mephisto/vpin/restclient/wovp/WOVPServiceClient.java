package de.mephisto.vpin.restclient.wovp;

import de.mephisto.vpin.connectors.wovp.models.ApiKeyValidationResponse;
import de.mephisto.vpin.connectors.wovp.models.WovpPlayer;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

/*********************************************************************************************************************
 * Wovp
 ********************************************************************************************************************/
public class WOVPServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(WOVPServiceClient.class);

  /**
   * The players of the API keys, kept while the client is running, see {@link #invalidateApiKeyPlayers()}.
   */
  private volatile List<WovpStatus.WovpApiKeyStatus> apiKeyPlayers;

  public WOVPServiceClient(VPinStudioClient client) {
    super(client);
  }

  public ApiKeyValidationResponse test(@NonNull String key) {
    //the validation updates the server's player cache
    invalidateApiKeyPlayers();
    return getRestClient().get(API + "wovp/test/" + key, ApiKeyValidationResponse.class);
  }

  /**
   * @param validate validates all configured API keys against WOVP first, otherwise only the last sync error is returned
   */
  public WovpStatus getStatus(boolean validate) {
    return getRestClient().get(API + "wovp/status?validate=" + validate, WovpStatus.class);
  }

  public List<WovpPlayer> getPlayers() {
    return Arrays.asList(getRestClient().get(API + "wovp/players", WovpPlayer[].class));
  }

  /**
   * The players of the configured API keys as known from their last validation, the server does not contact WOVP.
   * The result is cached until {@link #invalidateApiKeyPlayers()} is called, e.g. after the API keys have been changed.
   */
  public List<WovpStatus.WovpApiKeyStatus> getApiKeyPlayers() {
    List<WovpStatus.WovpApiKeyStatus> result = apiKeyPlayers;
    if (result == null) {
      result = List.of(getRestClient().get(API + "wovp/apikeys", WovpStatus.WovpApiKeyStatus[].class));
      apiKeyPlayers = result;
    }
    return result;
  }

  /**
   * Assigns the API key of a slot (1-5) of the WOVP settings, a key of an older version, to a VPin Studio player.
   */
  public boolean assignApiKey(int index, long playerId) {
    invalidateApiKeyPlayers();
    return getRestClient().post(API + "wovp/apikeys/" + index + "/assign/" + playerId, new HashMap<>(), Boolean.class);
  }

  public void invalidateApiKeyPlayers() {
    apiKeyPlayers = null;
  }

  public boolean clearCache() {
    invalidateApiKeyPlayers();
    return getRestClient().get(API + "wovp/clearCache", Boolean.class);
  }

  /**
   * @return true if the table script contains the WoVP telemetry
   */
  public boolean isPatched(int gameId) {
    return getRestClient().get(API + "wovp/patch/" + gameId, Boolean.class);
  }

  /**
   * Adds the WoVP telemetry to the table. This extracts and re-assembles the table and can take a while.
   *
   * @param backup creates a .vpx.bak copy of the original table first
   */
  public WovpPatchResult patch(int gameId, boolean backup) {
    return getRestClient().post(API + "wovp/patch/" + gameId + "?backup=" + backup, new HashMap<>(), WovpPatchResult.class);
  }

  /**
   * Removes the WoVP telemetry from the table.
   */
  public WovpPatchResult unpatch(int gameId, boolean backup) {
    return getRestClient().post(API + "wovp/unpatch/" + gameId + "?backup=" + backup, new HashMap<>(), WovpPatchResult.class);
  }
}
