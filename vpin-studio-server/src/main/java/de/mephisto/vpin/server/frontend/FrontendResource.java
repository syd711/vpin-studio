package de.mephisto.vpin.server.frontend;

import de.mephisto.vpin.connectors.vps.matcher.VpsMatch;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.frontend.*;
import de.mephisto.vpin.restclient.games.GameList;
import de.mephisto.vpin.restclient.games.GameListItem;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobDescriptorFactory;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameMediaService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.playlists.Playlist;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.util.Map;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;

/**
 *
 */
@RestController
@RequestMapping(API_SEGMENT + "frontend")
public class FrontendResource {
  private final static Logger LOG = LoggerFactory.getLogger(FrontendResource.class);

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private VPinScreenService vpinScreenService;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameMediaService gameMediaService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @GetMapping
  public Frontend getFrontend() {
    return frontendService.getFrontend();
  }

  @GetMapping("/clearcache")
  public boolean clearCache() {
    return frontendService.clearCache();
  }

  @GetMapping("/settings")
  public JsonSettings getSettings() {
    return frontendStatusService.getSettings();
  }

  @PostMapping("/settings")
  public boolean saveSettings(@RequestBody Map<String, Object> settings) {
    return frontendStatusService.saveSettings(settings);
  }

  @GetMapping("/media/{gameId}")
  public FrontendMedia getGameMedia(@PathVariable("gameId") int gameId) {
    return frontendService.getGameMedia(gameId);
  }

  @GetMapping("/media/{gameId}/{screen}")
  public FrontendMediaItem getDefaultMediaItem(@PathVariable("gameId") int gameId, @PathVariable("screen") VPinScreen screen) {
    FrontendMedia media = frontendService.getGameMedia(gameId);
    return media.getDefaultMediaItem(screen);
  }

  @GetMapping("/version")
  public int getVersion() {
    return frontendStatusService.getVersion();
  }

  @GetMapping("/imports/{emuId}")
  public GameList getImportTables(@PathVariable("emuId") int emuId) {
    return gameService.getImportableTables(emuId);
  }

  @GetMapping("/launch/{gameId}")
  public boolean launchGame(@PathVariable("gameId") int gameId) {
    Game game = gameService.getGame(gameId);
    return frontendService.launchGame(game);
  }

  @PostMapping("/import")
  public JobDescriptor importTable(@RequestBody GameListItem item) {
    gameMediaService.importTableFile(new File(item.getFileName()), item.getEmuId(), item.isImportMedias());
    return JobDescriptorFactory.ok(-1);
  }

  @GetMapping("/pincontrol/{screen}")
  public FrontendControl getPinUPControlFor(@PathVariable("screen") VPinScreen screen) {
    return frontendStatusService.getPinUPControlFor(screen);
  }

  @GetMapping("/pincontrols")
  public FrontendControls getPinUPControls() {
    return frontendStatusService.getPinUPControls();
  }


  @GetMapping("/running")
  public boolean isRunning() {
    return frontendService.isFrontendRunning();
  }

  @GetMapping("/terminate")
  public boolean terminate() {
    return frontendStatusService.terminate();
  }

  @GetMapping("/restart")
  public boolean restart() {
    return frontendStatusService.restart();
  }

  @GetMapping("/tabledetails/{gameId}")
  public TableDetails getTableDetails(@PathVariable("gameId") int gameId) {
    return gameMediaService.getTableDetails(gameId);
  }

  @GetMapping("/screen/{screen}")
  public FrontendPlayerDisplay getScreen(@PathVariable("screen") VPinScreen screen) {
    return vpinScreenService.getScreenDisplay(screen);
  }

  @GetMapping("/screen/{screen}/{gameId}")
  public FrontendPlayerDisplay getScreen(@PathVariable("screen") VPinScreen screen, @PathVariable("gameId") int gameId) {
    return vpinScreenService.getRunningGameDisplay(screen, gameService.getGame(gameId));
  }

  @GetMapping("/screens")
  public FrontendScreenSummary getScreenSummary() {
    return vpinScreenService.getScreenSummary();
  }

  @PostMapping("/screens")
  public boolean updateDisplay(@RequestBody DisplayUpdate update) {
    try {
      vpinScreenService.updateDisplay(update);
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to update display {}: {}", update, e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, e.getMessage(), e);
    }
  }

  @GetMapping("/mediadir/{gameId}/{screen}")
  public File getMediaDirectory(@PathVariable("gameId") int gameId, @PathVariable("screen") VPinScreen screen) {
    if (gameId < 0) {
      return frontendService.getDefaultMediaFolder(screen);
    }
    else {
      Game game = frontendService.getOriginalGame(gameId);
      return frontendService.getMediaFolder(game, screen, null, false);
    }
  }

  @GetMapping("/playlistmediadir/{playlistId}/{screen}")
  public File getPlaylistMediaDirectory(@PathVariable("playlistId") int playlistId, @PathVariable("screen") VPinScreen screen) {
    Playlist playList = frontendService.getPlayList(playlistId);
    return frontendService.getPlaylistMediaFolder(playList, screen, false);
  }


  @PostMapping("/tabledetails/vpsLink/{gameId}")
  public boolean vpsLink(@PathVariable("gameId") int gameId, @RequestBody VpsMatch vpsmatch) throws Exception {
    gameService.vpsLink(gameId, vpsmatch.getExtTableId(), vpsmatch.getExtTableVersionId());
    gameLifecycleService.notifyGameEdited(gameId);
    return true;
  }

  @PutMapping("/tabledetails/vpsreset/{gameId}")
  public boolean vpsReset(@PathVariable("gameId") int gameId) {
    gameMediaService.resetVpsLink(gameId);
    gameLifecycleService.notifyGameEdited(gameId);
    return true;
  }

  @PostMapping("/tabledetails/vpsresetsimulate/{vpsTableId}/{vpsVersionId}/{gameId}")
  public TableDetails vpsResetSimulate(@PathVariable("gameId") int gameId,
                                       @PathVariable("vpsTableId") String vpsTableId,
                                       @PathVariable("vpsVersionId") String vpsVersionId,
                                       @RequestBody TableDetails tableDetails) {
    return frontendService.removeVpsData(gameService.getGame(gameId), tableDetails, vpsTableId, vpsVersionId.equals("-") ? null : vpsVersionId);
  }

  @PutMapping("/tabledetails/fixVersion/{gameId}")
  public boolean fixVersion(@PathVariable("gameId") int gameId, @RequestBody Map<String, String> data) throws Exception {
    gameMediaService.fixGameVersion(gameId, data.get("version"), true);
    gameLifecycleService.notifyGameEdited(gameId);
    return true;
  }

  @PutMapping("/tabledetails/autofill/{gameId}")
  public TableDetails autofill(@PathVariable("gameId") int gameId) {
    TableDetails tableDetails = gameMediaService.getTableDetails(gameId);
    return frontendService.autoFill(gameService.getGame(gameId), tableDetails, false);
  }

  @PostMapping("/tabledetails/autofillsimulate/{vpsTableId}/{vpsVersionId}/{gameId}")
  public TableDetails autofill(@PathVariable("gameId") int gameId,
                               @PathVariable("vpsTableId") String vpsTableId,
                               @PathVariable("vpsVersionId") String vpsVersionId,
                               @RequestBody TableDetails tableDetails) {
    if (vpsTableId.equals("-")) {
      vpsTableId = null;
    }
    if (vpsVersionId.equals("-")) {
      vpsVersionId = null;
    }
    return frontendService.autoFill(gameService.getGame(gameId), tableDetails, vpsTableId, vpsVersionId, true);
  }

  @PostMapping("/tabledetails/{gameId}")
  public TableDetails save(@PathVariable("gameId") int gameId, @RequestBody TableDetails tableDetails) {
    TableDetails saved = gameMediaService.saveTableDetails(tableDetails, gameId, true);
    gameLifecycleService.notifyGameEdited(gameId);
    return saved;
  }

  @GetMapping("/tabledetails/automatch/{gameId}/{overwrite}")
  public VpsMatch autoMatch(@PathVariable("gameId") int gameId, @PathVariable("overwrite") boolean overwrite,
                            @RequestParam(value = "overwriteMetadata", defaultValue = "false") boolean overwriteMetadata) {
    return gameMediaService.autoMatch(gameService.getGame(gameId), overwrite, false, overwriteMetadata);
  }

  @GetMapping("/tabledetails/automatchsimulate/{gameId}/{overwrite}")
  public VpsMatch autoMatchSimulate(@PathVariable("gameId") int gameId, @PathVariable("overwrite") boolean overwrite) {
    return gameMediaService.autoMatch(gameService.getGame(gameId), overwrite, true);
  }

}
