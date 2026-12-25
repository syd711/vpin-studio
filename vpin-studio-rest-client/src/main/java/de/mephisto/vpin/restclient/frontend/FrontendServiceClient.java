package de.mephisto.vpin.restclient.frontend;

import de.mephisto.vpin.connectors.vps.matcher.VpsMatch;
import de.mephisto.vpin.restclient.DatabaseLockException;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.games.GameList;
import de.mephisto.vpin.restclient.games.GameListItem;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientResponseException;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/*********************************************************************************************************************
 * Frontend
 ********************************************************************************************************************/
public class FrontendServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  private static final String API_SEGMENT_FRONTEND = "frontend";

  private FrontendType frontendType;

  public FrontendServiceClient(VPinStudioClient client) {
    super(client);
  }

  private final Map<Integer, FrontendMediaRepresentation> frontendMediaCache = new ConcurrentHashMap<>();

  public int getVersion() {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/version", Integer.class);
  }

  public Frontend getFrontendCached() {
    return getRestClient().getCached(API + API_SEGMENT_FRONTEND, Frontend.class);
  }

  public Frontend getFrontend() {
    return getRestClient().get(API + API_SEGMENT_FRONTEND, Frontend.class);
  }

  public FrontendType getFrontendType() {
    if (frontendType == null) {
      frontendType = getFrontendCached().getFrontendType();
    }
    return frontendType;
  }

  public GameList getImportableTablesVpx() {
    GameList games = new GameList();
    List<GameEmulatorRepresentation> gameEmulators = client.getEmulatorService().getValidatedGameEmulators();
    for (GameEmulatorRepresentation gameEmulator : gameEmulators) {
      if (gameEmulator.isVpxEmulator()) {
        GameList l = getImportableTables(gameEmulator.getId());
        games.addItems(l.getItems());
      }
    }
    return games;
  }

  public GameList getImportableTables(int emulatorId) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/imports/" + emulatorId, GameList.class);
  }

  public JobDescriptor importTable(GameListItem item) throws Exception {
    try {
      return getRestClient().post(API + API_SEGMENT_FRONTEND + "/import", item, JobDescriptor.class);
    }
    catch (Exception e) {
      LOG.error("Failed importing tables: " + e.getMessage(), e);
      throw e;
    }
  }

  public FrontendControl getPinUPControlFor(VPinScreen screen) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/pincontrol/" + screen, FrontendControl.class);
  }

  public FrontendMediaRepresentation getFrontendMedia(int gameId) {
    FrontendMediaRepresentation media = frontendMediaCache.get(gameId);
    if (media == null) {
      media = getRestClient().get(API + API_SEGMENT_FRONTEND + "/media/" + gameId, FrontendMediaRepresentation.class);
      if (media != null) {
        frontendMediaCache.put(gameId, media);
      }
    }
    return media;
  }

  /**
   * Reads the media from the server and updates the cache: files may be added or deleted outside of the Studio, e.g. by
   * the media capture of VPX.
   */
  public FrontendMediaRepresentation reloadFrontendMedia(int gameId) {
    clearCache(gameId);
    return getFrontendMedia(gameId);
  }

  public void clearCache(int gameId) {
    frontendMediaCache.remove(gameId);
  }

  public FrontendMediaItemRepresentation getDefaultFrontendMediaItem(int gameId, VPinScreen screen) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/media/" + gameId + "/" + screen,
        FrontendMediaItemRepresentation.class);
  }

  public FrontendPlayerDisplay getScreenDisplay(VPinScreen screen) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/screen/" + screen, FrontendPlayerDisplay.class);
  }

  /**
   * The area of the screen while the given table is running, null if there is none.
   */
  public FrontendPlayerDisplay getScreenDisplay(VPinScreen screen, int gameId) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/screen/" + screen + "/" + gameId, FrontendPlayerDisplay.class);
  }

  public FrontendScreenSummary getScreenSummary(boolean forceReload) {
    if (forceReload) {
      getRestClient().clearCache(API + API_SEGMENT_FRONTEND + "/screens");
    }
    return getRestClient().getCached(API + API_SEGMENT_FRONTEND + "/screens", FrontendScreenSummary.class);
  }

  /**
   * Changes the size and position of a display of the screenres.txt, the VPinballX.ini or the frontend.
   *
   * @throws IllegalStateException with the message of the server, e.g. because VPX or the frontend is running
   */
  public void updateDisplay(DisplayUpdate update) {
    try {
      getRestClient().post(API + API_SEGMENT_FRONTEND + "/screens", update, Boolean.class);
      getRestClient().clearCache(API + API_SEGMENT_FRONTEND + "/screens");
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  public FrontendControls getPinUPControls() {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/pincontrols", FrontendControls.class);
  }

  public boolean isFrontendRunning() {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/running", Boolean.class);
  }

  public boolean launchGame(int gameId) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/launch/" + gameId, Boolean.class);
  }

  public boolean terminateFrontend() {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/terminate", Boolean.class);
  }

  public boolean restartFrontend() {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/restart", Boolean.class);
  }

  public TableDetails getTableDetails(int gameId) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/tabledetails/" + gameId, TableDetails.class);
  }

  public TableDetails saveTableDetails(TableDetails tableDetails, int gameId) throws Exception {
    try {
      return getRestClient().post(API + API_SEGMENT_FRONTEND + "/tabledetails/" + gameId, tableDetails, TableDetails.class);
    }
    catch (Exception e) {
      LOG.error("Failed save table details: " + e.getMessage(), e);
      throw e;
    }
  }

  public File getMediaDirectory(int gameId, VPinScreen screen) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/mediadir/" + gameId + "/" + screen, File.class);
  }

  public File getPlaylistMediaDirectory(int playlistId, VPinScreen screen) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/playlistmediadir/" + playlistId + "/" + screen, File.class);
  }

  public TableDetails autoFillTableDetails(int gameId) throws Exception {
    try {
      return getRestClient().put(API + API_SEGMENT_FRONTEND + "/tabledetails/autofill/" + gameId, Collections.emptyMap(), TableDetails.class);
    }
    catch (Exception e) {
      LOG.error("Failed autofilling table details: " + e.getMessage(), e);
      throw e;
    }
  }

  public TableDetails autoFillTableDetailsSimulated(int gameId, TableDetails tableDetails, String vpsTableId, String vpsVersionId) throws Exception {
    try {
      if (StringUtils.isEmpty(vpsTableId)) {
        vpsTableId = "-";
      }
      if (StringUtils.isEmpty(vpsVersionId)) {
        vpsVersionId = "-";
      }
      return getRestClient().post(API + API_SEGMENT_FRONTEND + "/tabledetails/autofillsimulate/" + vpsTableId + "/" + vpsVersionId + "/" + gameId, tableDetails, TableDetails.class);
    }
    catch (Exception e) {
      LOG.error("Failed simulating autofilling table details: " + e.getMessage(), e);
      throw e;
    }
  }

  public VpsMatch autoMatch(int gameId, boolean overwrite, boolean simulate) {
    return autoMatch(gameId, overwrite, simulate, false);
  }

  public VpsMatch autoMatch(int gameId, boolean overwrite, boolean simulate, boolean overwriteMetadata) {
    if (simulate) {
      return getRestClient().get(API + API_SEGMENT_FRONTEND + "/tabledetails/automatchsimulate/" + gameId + "/" + overwrite, VpsMatch.class);
    }
    else {
      return getRestClient().get(API + API_SEGMENT_FRONTEND + "/tabledetails/automatch/" + gameId + "/" + overwrite + "?overwriteMetadata=" + overwriteMetadata, VpsMatch.class);
    }
  }

  public void saveVpsMapping(int gameId, String extTableId, String extTableVersionId) throws Exception {
    VpsMatch vpsMatch = new VpsMatch();
    vpsMatch.setGameId(gameId);
    vpsMatch.setExtTableId(extTableId);
    vpsMatch.setExtTableVersionId(extTableVersionId);
    getRestClient().post(API + API_SEGMENT_FRONTEND + "/tabledetails/vpsLink/" + gameId, vpsMatch, Boolean.class);
  }

  /**
   * Removes the VPS link and the table data that has been filled from it.
   */
  public void resetVpsMapping(int gameId) throws Exception {
    getRestClient().put(API + API_SEGMENT_FRONTEND + "/tabledetails/vpsreset/" + gameId, Collections.emptyMap(), Boolean.class);
  }

  /**
   * @return the given table details without the data that has been filled from the VPS entry, nothing is saved
   */
  public TableDetails removeVpsDataSimulated(int gameId, TableDetails tableDetails, String vpsTableId, String vpsVersionId) throws Exception {
    if (StringUtils.isEmpty(vpsVersionId)) {
      vpsVersionId = "-";
    }
    return getRestClient().post(API + API_SEGMENT_FRONTEND + "/tabledetails/vpsresetsimulate/" + vpsTableId + "/" + vpsVersionId + "/" + gameId, tableDetails, TableDetails.class);
  }

  public void fixVersion(int gameId, String version) throws Exception {
    Map<String, Object> params = new HashMap<>();
    params.put("version", version);
    getRestClient().put(API + API_SEGMENT_FRONTEND + "/tabledetails/fixVersion/" + gameId, params, Boolean.class);
  }


  public boolean clearCache() {
    try {
      this.frontendMediaCache.clear();
      return getRestClient().get(API + API_SEGMENT_FRONTEND + "/clearcache", Boolean.class);
    }
    catch (Exception e) {
      LOG.error("Failed to clean frontend cache: {}", e.getMessage(), e);
    }
    return false;
  }

  //-----------------------------

  public void saveSettings(JsonSettings settings) throws Exception {
    try {
      getRestClient().post(API + API_SEGMENT_FRONTEND + "/settings", settings, Boolean.class);
    }
    catch (HttpClientErrorException e) {
      if (e.getStatusCode().is4xxClientError()) {
        throw new DatabaseLockException(e);
      }
      throw e;
    }
    catch (Exception e) {
      LOG.error("Failed save custom options: " + e.getMessage(), e);
      throw e;
    }
  }

  public <T> T getSettings(Class<T> clazz) {
    return getRestClient().get(API + API_SEGMENT_FRONTEND + "/settings", clazz);
  }

  public void reload() {
    getRestClient().clearCache("frontend/emulators");
    getRestClient().clearCache("frontend");
  }
}
