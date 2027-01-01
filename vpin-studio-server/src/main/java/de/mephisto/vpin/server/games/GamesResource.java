package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.games.GamesLoadingProgress;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.GameFileType;
import de.mephisto.vpin.restclient.games.GameFilterRequest;
import de.mephisto.vpin.restclient.games.GameScoreValidation;
import de.mephisto.vpin.restclient.games.LegacyAsset;
import de.mephisto.vpin.restclient.games.descriptors.DeleteCheck;
import de.mephisto.vpin.restclient.games.descriptors.DeleteDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.DeleteResult;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheckDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.TableFolderRenameDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.TableFolderRenameResult;
import de.mephisto.vpin.restclient.games.descriptors.TableUpdateResult;
import de.mephisto.vpin.restclient.highscores.HighscoreFiles;
import de.mephisto.vpin.restclient.highscores.logging.HighscoreEventLog;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.restclient.system.FileInfo;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.fp.FuturePinballService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.highscores.HighscoreMetadata;
import de.mephisto.vpin.server.highscores.ScoreList;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.mame.MameService;
import de.mephisto.vpin.server.steam.SteamService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.WindowsUtil;
import de.mephisto.vpin.server.vpx.VPXService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import de.mephisto.vpin.server.vr.VRService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
@RequestMapping(API_SEGMENT + "games")
public class GamesResource {
  private final static Logger LOG = LoggerFactory.getLogger(GamesResource.class);

  @Autowired
  private GameService gameService;

  @Autowired
  private GameFilterService gameFilterService;

  @Autowired
  private GameMediaService gameMediaService;

  @Autowired
  private GameCopyUpdateService gameCopyUpdateService;

  @Autowired
  private GameMoveCopyService gameMoveCopyService;

  @Autowired
  private LegacyAssetsService legacyAssetsService;

  @Autowired
  private TableFolderRenameService tableFolderRenameService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private FuturePinballService futurePinballService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private GameStatusService gameStatusService;

  @Autowired
  private MameService mameService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private SteamService steamService;

  @Autowired
  private GameFileInfoService gameFileInfoService;

  @Autowired
  private VRService vrService;

  @GetMapping
  public List<Game> getGames() {
    return gameService.getGames();
  }

  @GetMapping("/ids")
  public List<Integer> getGameIds() {
    return gameService.getGameIds();
  }

  /**
   * Returns only the ids of the games matching the given filter criteria, so the client
   * can lazily fetch full game data (see /batch) only for the tables it needs to display.
   */
  @PostMapping("/filter")
  public List<Integer> filterGameIds(@RequestBody GameFilterRequest request) {
    return gameFilterService.filterGameIds(request);
  }

  @PostMapping("/batch")
  public List<Game> getGames(@RequestBody List<Integer> ids) {
    return gameService.getGames(ids);
  }

  @GetMapping("/reload")
  public boolean reload() {
    return gameService.reload();
  }

  @GetMapping("/reload/{id}")
  public Game reloadGame(@PathVariable("id") int gameId) {
    return gameService.reload(gameId);
  }

  @GetMapping("/reloadEmulator/{emulatorId}")
  public boolean reloadEmulator(@PathVariable("emulatorId") int emulatorId) {
    return gameService.reloadEmulator(emulatorId);
  }

  @GetMapping("/unknowns")
  public List<Integer> getUnknownGameIds() {
    return gameService.getUnknownGames();
  }

  @GetMapping("/loadingprogress")
  public GamesLoadingProgress getLoadingProgress() {
    return gameService.getLoadingProgress();
  }

  @GetMapping("/knowns/{emulatorId}")
  public List<Game> getKnownGames(@PathVariable("emulatorId") int emulatorId) {
    return gameService.getKnownGames(emulatorId);
  }

  @PutMapping("/play/{id}")
  public boolean play(@PathVariable("id") int id, @RequestBody Map<String, Object> values) {
    Game game = gameService.getGame(id);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "No game found for id " + id);
    }
    try {
      systemService.setMaintenanceMode(false);
      String altExe = (String) values.get("altExe");
      String option = (String) values.get("option");

      GameEmulator gameEmulator = emulatorService.getGameEmulator(game.getEmulatorId());
      if (gameEmulator == null) {
        throw new ResponseStatusException(BAD_REQUEST, "No emulator found for \"" + game.getGameDisplayName() + "\".");
      }

      if (game.isVpxGame()) {
        //check before the frontend is killed, the launch can not succeed anyway
        if (vpxService.getLaunchExe(game, altExe) == null) {
          String exe = altExe != null ? altExe : (gameEmulator.getExe() != null ? gameEmulator.getExe().getName() : gameEmulator.getExeName());
          throw new ResponseStatusException(BAD_REQUEST, "Cannot launch \"" + game.getGameDisplayName() + "\": the VPX executable \""
              + exe + "\" was not found in \"" + gameEmulator.getInstallationDirectory() + "\". Please check the emulator settings.");
        }

        frontendService.killFrontend();
        SLOG.initLog(game.getId());
        //the frontend is not involved in this launch, so let the listeners prepare the table directly
        frontendStatusService.notifyTableLaunching(game);
        if (vrService.isVRModeActive()) {
          //the executable and the settings options of the VR launch script are used, but not its other commands
          LOG.info("VR mode is active: \"{}\" is started directly with the VPX executable of the VR launch script.", game.getGameDisplayName());
        }
        if (vpxService.play(game, altExe, option)) {
          gameStatusService.setActiveStatus(id);
          //the camera mode is no actual play
          if (!"cameraMode".equals(option)) {
            frontendStatusService.notifyStudioLaunch(game);
          }
          WindowsUtil.focusVpxPlayerAsync();
          return true;
        }
      }
      else if (game.isFpGame()) {
        frontendService.killFrontend();
        SLOG.initLog(game.getId());
        frontendStatusService.notifyTableLaunching(game);
        if (futurePinballService.play(game, altExe)) {
          gameStatusService.setActiveStatus(id);
          frontendStatusService.notifyStudioLaunch(game);
          return true;
        }
      }
      else if (game.isZenGame() || game.isZaccariaGame()) {
        frontendService.killFrontend();
        SLOG.initLog(game.getId());
        frontendStatusService.notifyTableLaunching(game);
        if (steamService.play(game)) {
          gameStatusService.setActiveStatus(id);
          frontendStatusService.notifyStudioLaunch(game);
          return true;
        }
      }
      else if (game.isMameGame()) {
        frontendService.killFrontend();
        SLOG.initLog(game.getId());
        frontendStatusService.notifyTableLaunching(game);
        if (mameService.play(game)) {
          gameStatusService.setActiveStatus(id);
          frontendStatusService.notifyStudioLaunch(game);
          return true;
        }
      }
      else {
        throw new ResponseStatusException(BAD_REQUEST, "Unsupported emulator: " + game.getEmulator());
      }
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to launch \"" + game.getGameDisplayName() + "\", see the server log for details.");
    }
    catch (ResponseStatusException e) {
      LOG.error("Failed to launch game {}: {}", id, e.getReason());
      throw e;
    }
    finally {
      gameLifecycleService.notifyGameUpdated(game.getId());
    }
  }

  @GetMapping("/recent/{count}")
  public ScoreSummary getRecentHighscores(@PathVariable("count") int count) {
    return gameService.getRecentHighscores(count);
  }

  @GetMapping("/recent/{count}/{gameId}")
  public ScoreSummary getRecentHighscoresForGame(@PathVariable("count") int count, @PathVariable("gameId") int gameId) {
    return gameService.getRecentHighscores(count, gameId);
  }

  @GetMapping("/{id}")
  public Game getGame(@PathVariable("id") int id) {
    Game game = gameService.getGame(id);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "Not game found for id " + id);
    }
    return game;
  }

  @GetMapping("/validations/{id}")
  public List<ValidationState> getAllValidations(@PathVariable("id") int id) {
    Game game = gameService.getGame(id);
    if (game == null) {
      return Collections.emptyList();
    }
    return gameService.validate(game);
  }

  @GetMapping("/legacyassets/{id}")
  public List<LegacyAsset> getLegacyAssets(@PathVariable("id") int id) {
    Game game = gameService.getGame(id);
    return game != null ? legacyAssetsService.getMissingAssets(game) : Collections.emptyList();
  }

  @PostMapping("/legacyassets/{id}")
  public boolean copyLegacyAsset(@PathVariable("id") int id, @RequestBody Map<String, Object> data) throws Exception {
    Game game = gameService.getGame(id);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "No game found for id " + id);
    }
    legacyAssetsService.copyAsset(game, String.valueOf(data.get("assetId")));
    return true;
  }

  @GetMapping("/eventlog/{id}")
  public HighscoreEventLog getEventLog(@PathVariable("id") int id) {
    return gameService.getEventLog(id);
  }

  @GetMapping("/scorevalidation/{id}")
  public GameScoreValidation getGameScoreValidation(@PathVariable("id") int id) {
    return gameService.getGameScoreValidation(id);
  }

  /**
   * Checks if the scoring settings of the table details match with the files found for these settings.
   */
  @PostMapping("/scorevalidation/{id}")
  public GameScoreValidation getGameScoreValidation(@PathVariable("id") int id, @RequestBody TableDetails tableDetails) {
    return gameService.getGameScoreValidation(id, tableDetails);
  }

  @GetMapping("/scores/{id}")
  public ScoreSummary getScores(@PathVariable("id") int gameId) {
    return gameService.getScores(gameId);
  }

  @GetMapping("/highscorefiles/{id}")
  public HighscoreFiles getHighscoreFiles(@PathVariable("id") int id) {
    return gameService.getHighscoreFiles(id);
  }

  @GetMapping("/highscorefile/{id}/fileinfo")
  public FileInfo getHighscoreFileInfo(@PathVariable("id") int gameId) {
    return getFileInfo(gameId, GameFileType.HIGHSCORE);
  }

  @GetMapping("/{id}/fileinfo/{type}")
  public FileInfo getFileInfo(@PathVariable("id") int gameId, @PathVariable("type") GameFileType type) {
    Game game = gameService.getGame(gameId);
    return game != null ? gameFileInfoService.getFileInfo(game, type) : null;
  }

  @GetMapping("/scorehistory/{id}")
  public ScoreList getScoreHistory(@PathVariable("id") int id) {
    return gameService.getScoreHistory(id);
  }

  /**
   * This scan is only triggered through the initial installation.
   * We skip the highscore scan for the initial GameDetails creation and execute the score parsing afterwards.
   */
  @GetMapping("/scan/{id}")
  public Game scanGame(@PathVariable("id") int pupId) {
    LOG.info("Client initiated game scan for {}", pupId);
    Game game = gameService.scanGame(pupId, true);
    if (game != null) {
      gameService.scanScore(game.getId(), EventOrigin.INITIAL_SCAN);
    }
    return game;
  }

  @GetMapping("/scanscore/{id}")
  public HighscoreMetadata scanGameScore(@PathVariable("id") int pupId) {
    return gameService.scanScore(pupId, EventOrigin.USER_INITIATED);
  }

  @PostMapping("/delete")
  public DeleteResult delete(@RequestBody DeleteDescriptor descriptor) {
    return gameMediaService.deleteGames(descriptor);
  }

  @PostMapping("/delete/check")
  public DeleteCheck deleteCheck(@RequestBody List<Integer> gameIds) {
    return gameMediaService.getDeleteCheck(gameIds);
  }

  @PostMapping("/deleteGameFile")
  public boolean deleteGameFile(@RequestBody Map<String, Object> data) {
    int emulatorId = (int) data.get("emulatorId");
    String fileName = (String) data.get("fileName");
    return gameMediaService.deleteGameFile(emulatorId, fileName);
  }

  @PostMapping("/reset")
  public boolean reset(@RequestBody Map<String, Long> values) {
    long gameId = values.get("gameId");
    long score = values.get("scoreValue");
    return gameService.resetGame((int) gameId, score);
  }

  @GetMapping("/resetscoresonly/{id}")
  public boolean isScoresOnlyResetSupported(@PathVariable("id") int id) {
    return gameService.isScoresOnlyResetSupported(id);
  }

  @PostMapping("/resetscoresonly/{id}")
  public boolean resetScoresOnly(@PathVariable("id") int id) {
    return gameService.resetScoresOnly(id);
  }

  @PostMapping("/save")
  public Game save(@RequestBody Game game) throws Exception {
    Game saved = gameService.save(game);
    gameLifecycleService.notifyGameEdited(game.getId());
    return saved;
  }

  @PostMapping("/match")
  public Game findMatch(@RequestBody Map<String, String> params) throws Exception {
    String term = params.get("term");
    return gameService.findMatch(term);
  }

  @PostMapping("/moveOrCopy")
  public Game moveOrCopy(@RequestBody MoveCopyDescriptor descriptor) throws Exception {
    return gameMoveCopyService.moveOrCopyGame(descriptor);
  }

  @PostMapping("/renameTableFolder")
  public TableFolderRenameResult renameTableFolder(@RequestBody TableFolderRenameDescriptor descriptor) {
    return tableFolderRenameService.rename(descriptor.getGameId(), descriptor.getName());
  }

  @PostMapping("/moveOrCopy/check")
  public MoveCopyCheck checkMoveOrCopy(@RequestBody MoveCopyCheckDescriptor descriptor) {
    return gameMoveCopyService.check(descriptor);
  }

  @PostMapping("/moveOrCopy/update")
  public TableUpdateResult updateCopy(@RequestBody MoveCopyDescriptor descriptor) throws Exception {
    return gameCopyUpdateService.update(descriptor);
  }
}
