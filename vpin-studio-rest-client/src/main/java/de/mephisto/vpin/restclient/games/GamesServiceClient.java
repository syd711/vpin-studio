package de.mephisto.vpin.restclient.games;

import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.descriptors.DeleteCheck;
import de.mephisto.vpin.restclient.games.descriptors.DeleteDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.DeleteResult;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheckDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.restclient.games.descriptors.TableFolderRenameDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.TableFolderRenameResult;
import de.mephisto.vpin.restclient.games.descriptors.TableUpdateResult;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadTargets;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.highscores.HighscoreFiles;
import de.mephisto.vpin.restclient.highscores.HighscoreMetadataRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreListRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreSummaryRepresentation;
import de.mephisto.vpin.restclient.highscores.logging.HighscoreEventLog;
import de.mephisto.vpin.restclient.system.FileInfo;
import de.mephisto.vpin.restclient.util.FileUploadProgressListener;
import de.mephisto.vpin.restclient.util.InstallProgressListener;
import de.mephisto.vpin.restclient.util.UnpackProgressPoller;
import de.mephisto.vpin.restclient.validation.ValidationState;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;


/*********************************************************************************************************************
 * Games
 ********************************************************************************************************************/
public class GamesServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * The cached games by emulator id. The lists are read and updated by several threads, so they are never modified:
   * an update replaces the list by a changed copy, see {@link #updateCachedGame(GameRepresentation)}.
   */
  private final Map<Integer, List<GameRepresentation>> allGames = new ConcurrentHashMap<>();
  /**
   * The running loads by emulator id, to avoid multiple loads in parallel, see {@link #loadGames(int)}.
   * Guarded by {@link #loadLock}.
   */
  private final Map<Integer, CompletableFuture<List<GameRepresentation>>> runningLoads = new HashMap<>();
  private final Object loadLock = new Object();
  private List<Integer> ignoredEmulatorIds = new ArrayList<>();

  public GamesServiceClient(VPinStudioClient client) {
    super(client);
  }

  public void setIgnoredEmulatorIds(List<Integer> ignoredEmulatorIds) {
    this.ignoredEmulatorIds = ignoredEmulatorIds;
  }

  public void clearCache() {
    synchronized (loadLock) {
      this.allGames.clear();
      this.runningLoads.clear();
    }
  }

  public void clearCache(int emulatorId) {
    synchronized (loadLock) {
      this.allGames.remove(emulatorId);
      this.runningLoads.remove(emulatorId);
    }
  }

  public void reload() {
    getRestClient().get(API + "games/reload", Boolean.class);
  }

  public GameRepresentation reload(int gameId) {
    return getRestClient().get(API + "games/reload/" + gameId, GameRepresentation.class);
  }

  public boolean reloadEmulator(int emulatorId) {
    return getRestClient().get(API + "games/reloadEmulator/" + emulatorId, Boolean.class);
  }

  /**
   * @return null if the game was launched, the error message otherwise
   */
  @Nullable
  public String playGame(int id, String altExe, String option) {
    try {
      Map<String, Object> params = new HashMap<>();
      params.put("altExe", altExe);
      params.put("option", option);
      getRestClient().put(API + "games/play/" + id, params);
      return null;
    }
    catch (RestClientResponseException e) {
      LOG.error("Failed to start game " + id + ": " + e.getMessage(), e);
      try {
        Map<?, ?> body = e.getResponseBodyAs(Map.class);
        Object message = body != null ? body.get("message") : null;
        if (message != null && !StringUtils.isEmpty(message.toString())) {
          return message.toString();
        }
      }
      catch (Exception ex) {
        //ignore, the body is not a Spring error response
      }
      return e.getStatusText() + " (" + e.getStatusCode().value() + ")";
    }
    catch (Exception e) {
      LOG.error("Failed to start game " + id + ": " + e.getMessage(), e);
      return e.getMessage();
    }
  }

  /**
   * The folders the uploaded assets of the table are installed into.
   */
  public UploadTargets getUploadTargets(int gameId) {
    return getRestClient().get(API + "games/upload/targets/" + gameId, UploadTargets.class);
  }

  public UploadDescriptor uploadTable(File file, UploadType uploadType, int gameId, int emuId, FileUploadProgressListener listener) {
    try {
      String url = getRestClient().getBaseUrl() + API + "games/upload";
      LinkedMultiValueMap<String, Object> map = new LinkedMultiValueMap<>();
      map.add("mode", uploadType.name());
      map.add("gameId", gameId);
      map.add("emuId", emuId);
      HttpEntity<MultiValueMap<String, Object>> upload = createUpload(map, file, -1, null, AssetType.TABLE, listener);
      ResponseEntity<UploadDescriptor> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("Table upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  public UploadDescriptor proccessTableUpload(UploadDescriptor uploadDescriptor, InstallProgressListener listener) throws Exception {
    try (UnpackProgressPoller poller = new UnpackProgressPoller(getRestClient().getBaseUrl(), listener)) {
      HttpHeaders headers = new HttpHeaders();
      headers.setContentType(MediaType.APPLICATION_JSON);
      headers.set(UnpackProgressPoller.HEADER, poller.getId());
      poller.start();
      return getRestClient().exchange(API + "games/process", HttpMethod.POST, new HttpEntity<>(uploadDescriptor, headers), UploadDescriptor.class);
    }
    catch (Exception e) {
      LOG.error("Failed to process table: " + e.getMessage(), e);
      throw e;
    }
  }

  /**
   * @return the locked options and the options in shared folders for the deletion of the given tables
   */
  @Nullable
  public DeleteCheck getDeleteCheck(@NonNull List<Integer> gameIds) {
    try {
      return getRestClient().post(API + "games/delete/check", gameIds, DeleteCheck.class);
    }
    catch (Exception e) {
      LOG.error("Failed to check the deletion of games " + gameIds + ": " + e.getMessage(), e);
      return null;
    }
  }

  /**
   * @return the parts of the table that could not be deleted
   */
  @NonNull
  public DeleteResult deleteGame(@NonNull DeleteDescriptor descriptor, @NonNull GameRepresentation game) {
    try {
      DeleteResult result = getRestClient().post(API + "games/delete", descriptor, DeleteResult.class);
      //the game is gone once its frontend entry has been removed, otherwise it stays in the list (e.g. without table file)
      if (descriptor.isDeleteFromFrontend()) {
        this.allGames.computeIfPresent(game.getEmulatorId(), (emulatorId, games) -> {
          List<GameRepresentation> updated = new ArrayList<>(games);
          updated.removeIf(g -> g.getId() == game.getId());
          return updated;
        });
      }
      else if (descriptor.isDeleteTable()) {
        clearCache(game.getEmulatorId());
      }
      if (result != null) {
        return result;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to delete games " + descriptor.getGameIds() + ": " + e.getMessage(), e);
    }
    DeleteResult failed = new DeleteResult();
    failed.addFailure(null, List.of());
    return failed;
  }

  /**
   * Moves or copies a VPX table to a different VPX emulator. Clears the local caches for the
   * source and target emulator so subsequent getGamesByEmulator() calls reload from the server.
   */
  public GameRepresentation moveOrCopyGame(int gameId, int targetEmulatorId, boolean move) throws Exception {
    return moveOrCopyGame(gameId, targetEmulatorId, move, false, SubfolderNaming.TABLE_NAME);
  }

  /**
   * Moves or copies a VPX table to a different VPX emulator, optionally placing it into a new
   * subfolder named after the table. Clears the local caches for the source and target emulator
   * so subsequent getGamesByEmulator() calls reload from the server.
   */
  public GameRepresentation moveOrCopyGame(int gameId, int targetEmulatorId, boolean move, boolean createSubfolder, SubfolderNaming subfolderNaming) throws Exception {
    return moveOrCopyGame(gameId, targetEmulatorId, move, createSubfolder, subfolderNaming, false);
  }

  /**
   * Moves or copies a VPX table to a different VPX emulator. With {@code skipVPinMAMEFiles}, the VPinMAME related
   * files (ROM, NVRAM, .cfg, ALT sound, ALT color) are not copied when the target uses the VPX 10.8.1 file layout.
   */
  public GameRepresentation moveOrCopyGame(int gameId, int targetEmulatorId, boolean move, boolean createSubfolder, SubfolderNaming subfolderNaming,
                                           boolean skipVPinMAMEFiles) throws Exception {
    MoveCopyDescriptor descriptor = new MoveCopyDescriptor();
    descriptor.setGameId(gameId);
    descriptor.setTargetEmulatorId(targetEmulatorId);
    descriptor.setMove(move);
    descriptor.setCreateSubfolder(createSubfolder);
    descriptor.setSubfolderNaming(subfolderNaming);
    descriptor.setSkipVPinMAMEFiles(skipVPinMAMEFiles);
    return moveOrCopyGame(descriptor);
  }

  /**
   * Moves or copies a VPX table to a different VPX emulator with all options of the descriptor.
   */
  public GameRepresentation moveOrCopyGame(MoveCopyDescriptor descriptor) throws Exception {
    try {
      GameRepresentation sourceGame = getGameCached(descriptor.getGameId());
      GameRepresentation result = getRestClient().post(API + "games/moveOrCopy", descriptor, GameRepresentation.class);
      if (sourceGame != null) {
        clearCache(sourceGame.getEmulatorId());
      }
      clearCache(descriptor.getTargetEmulatorId());
      return result;
    }
    catch (Exception e) {
      LOG.error("Failed to " + (descriptor.isMove() ? "move" : "copy") + " game " + descriptor.getGameId() + ": " + e.getMessage(), e);
      throw e;
    }
  }

  /**
   * Renames the folder of the given VPX table, the game file names of all tables in this folder are updated.
   */
  public TableFolderRenameResult renameTableFolder(int gameId, @NonNull String name) {
    TableFolderRenameDescriptor descriptor = new TableFolderRenameDescriptor();
    descriptor.setGameId(gameId);
    descriptor.setName(name);
    try {
      return getRestClient().post(API + "games/renameTableFolder", descriptor, TableFolderRenameResult.class);
    }
    finally {
      clearCache();
    }
  }

  /**
   * Checks the given tables before they are moved or copied to the given VPX emulator, see {@link MoveCopyCheck}.
   */
  public MoveCopyCheck checkMoveOrCopy(List<Integer> gameIds, int targetEmulatorId) {
    return checkMoveOrCopy(gameIds, targetEmulatorId, SubfolderNaming.TABLE_NAME);
  }

  /**
   * See {@link #checkMoveOrCopy(List, int)}, the table folders that already exist at the target are looked up with
   * the given naming.
   */
  public MoveCopyCheck checkMoveOrCopy(List<Integer> gameIds, int targetEmulatorId, SubfolderNaming subfolderNaming) {
    MoveCopyCheckDescriptor descriptor = new MoveCopyCheckDescriptor();
    descriptor.setGameIds(gameIds);
    descriptor.setTargetEmulatorId(targetEmulatorId);
    descriptor.setSubfolderNaming(subfolderNaming);
    return checkMoveOrCopy(descriptor);
  }

  public MoveCopyCheck checkMoveOrCopy(MoveCopyCheckDescriptor descriptor) {
    try {
      return getRestClient().post(API + "games/moveOrCopy/check", descriptor, MoveCopyCheck.class);
    }
    catch (Exception e) {
      LOG.error("Failed to check the move/copy of games " + descriptor.getGameIds() + ": " + e.getMessage(), e);
      return new MoveCopyCheck();
    }
  }

  /**
   * Copies only the files that are newer than the ones of the existing copy of the table, see {@link MoveCopyCheck#getUpdatableGameIds()}.
   */
  public TableUpdateResult updateCopy(MoveCopyDescriptor descriptor) throws Exception {
    try {
      return getRestClient().post(API + "games/moveOrCopy/update", descriptor, TableUpdateResult.class);
    }
    finally {
      clearCache();
    }
  }

  /**
   * The files of the VPX 10.8 installation that are missing for the given VPX 10.9 table.
   */
  public List<LegacyAsset> getLegacyAssets(int gameId) {
    return Arrays.asList(getRestClient().get(API + "games/legacyassets/" + gameId, LegacyAsset[].class));
  }

  /**
   * Copies one of the {@link #getLegacyAssets(int)} to the table, returns once all files are copied.
   */
  public void copyLegacyAsset(int gameId, @NonNull String assetId) throws Exception {
    Map<String, Object> data = new HashMap<>();
    data.put("assetId", assetId);
    getRestClient().post(API + "games/legacyassets/" + gameId, data, Boolean.class);
  }

  public void deleteGameFile(int emulatorId, @NonNull String name) {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("emulatorId", emulatorId);
      data.put("fileName", name);
      getRestClient().post(API + "games/deleteGameFile", data, Boolean.class);
    }
    catch (Exception e) {
      LOG.error("Failed to delete game file " + name + ": " + e.getMessage(), e);
    }
  }

  public List<GameRepresentation> getGamesByRom(String rom) {
    List<GameRepresentation> gameList = this.getVpxGamesCached();
    List<GameRepresentation> result = new ArrayList<>();
    for (GameRepresentation gameRepresentation : gameList) {
      String gameRom = gameRepresentation.getRom();
      String gameTableName = gameRepresentation.getTableName();
      if ((!StringUtils.isEmpty(gameRom) && gameRepresentation.getRom().equalsIgnoreCase(rom)) ||
          (!StringUtils.isEmpty(gameTableName) && gameRepresentation.getTableName().equalsIgnoreCase(rom))) {
        result.add(gameRepresentation);
      }
    }
    return result;
  }

  public GameRepresentation getFirstGameByRom(String rom) {
    List<GameRepresentation> gamesCached = this.getVpxGamesCached();
    for (GameRepresentation gameRepresentation : gamesCached) {
      String pupPackName = gameRepresentation.getPupPackName();
      if (!StringUtils.isEmpty(pupPackName) && pupPackName.equalsIgnoreCase(rom)) {
        return gameRepresentation;
      }
      String gameRom = gameRepresentation.getRom();
      if (!StringUtils.isEmpty(gameRom) && gameRom.equalsIgnoreCase(rom)) {
        return gameRepresentation;
      }
      String gameTableName = gameRepresentation.getTableName();
      if (!StringUtils.isEmpty(gameTableName) && gameTableName.equalsIgnoreCase(rom)) {
        return gameRepresentation;
      }
    }
    return null;
  }


  public List<GameRepresentation> getGamesByFileName(int emuId, String gameFileName) {
    List<GameRepresentation> gameList = this.getGamesCached(emuId);
    List<GameRepresentation> result = new ArrayList<>();
    for (GameRepresentation gameRepresentation : gameList) {
      if (gameRepresentation.getGameFileName().trim().equalsIgnoreCase(gameFileName)) {
        result.add(gameRepresentation);
      }
    }
    return result;
  }

  /**
   * Return the list of games matching the given game name.
   * Note that we do not need to load games from emulators that have not been loaded yet.
   *
   * @param gameName the gameName which identifies the media assets base name.
   */
  public List<GameRepresentation> getGamesByGameName(String gameName) {
    Collection<List<GameRepresentation>> values = allGames.values();
    List<GameRepresentation> result = new ArrayList<>();
    for (List<GameRepresentation> value : values) {
      for (GameRepresentation gameRepresentation : value) {
        if (gameRepresentation.getGameName() != null && gameRepresentation.getGameName().equals(gameName)) {
          result.add(gameRepresentation);
        }
      }
    }
    return result;
  }

  public List<ValidationState> getValidations(int gameId) {
    return Arrays.asList(getRestClient().get(API + "games/validations/" + gameId, ValidationState[].class));
  }

  public HighscoreEventLog getEventLog(int gameId) {
    return getRestClient().get(API + "games/eventlog/" + gameId, HighscoreEventLog.class);
  }

  public GameRepresentation getGameCached(int id) {
    Collection<List<GameRepresentation>> values = allGames.values();
    for (List<GameRepresentation> value : values) {
      for (GameRepresentation gameRepresentation : value) {
        if (gameRepresentation.getId() == id) {
          return gameRepresentation;
        }
      }
    }
    return getGame(id);
  }

  public GameRepresentation getGame(int id) {
    try {
      GameRepresentation gameRepresentation = getRestClient().get(API + "games/" + id, GameRepresentation.class);
      if (gameRepresentation != null) {
        updateCachedGame(gameRepresentation);
      }
      return gameRepresentation;
    }
    catch (Exception e) {
      LOG.error("Failed to retrieve game {}: {}", id, e.getMessage());
    }
    return null;
  }

  /**
   * Updates or adds the game if the games of its emulator are already cached.
   */
  private void updateCachedGame(@NonNull GameRepresentation game) {
    this.allGames.computeIfPresent(game.getEmulatorId(), (emulatorId, games) -> {
      List<GameRepresentation> updated = new ArrayList<>(games);
      int index = updated.indexOf(game);
      if (index != -1) {
        updated.set(index, game);
      }
      else {
        updated.add(game);
        updated.sort(Comparator.comparing(GameRepresentation::getGameDisplayName));
      }
      return updated;
    });
  }

  public List<Integer> getUnknownGameIds() {
    try {
      List<Integer> unknowns = Arrays.asList(getRestClient().get(API + "games/unknowns", Integer[].class));
      if (!unknowns.isEmpty()) {
        this.clearCache();
      }
      return unknowns;
    }
    catch (Exception e) {
      LOG.error("Failed to read unknowns game ids: " + e.getMessage(), e);
    }
    return Collections.emptyList();
  }

  /**
   * How far the server is with building game lists that were not cached yet, null when the call failed.
   */
  public GamesLoadingProgress getLoadingProgress() {
    try {
      return getRestClient().get(API + "games/loadingprogress", GamesLoadingProgress.class);
    }
    catch (Exception e) {
      LOG.debug("Failed to read games loading progress: " + e.getMessage());
    }
    return null;
  }

  // private as getGamesCached() should be called instead
  private List<GameRepresentation> getKnownGames(int emulatorId) {
    try {
      List<GameRepresentation> emulatorGames = new ArrayList<>(Arrays.asList(getRestClient().get(API + "games/knowns/" + emulatorId, GameRepresentation[].class)));
      return emulatorGames;
    }
    catch (Exception e) {
      LOG.error("Failed to read known games (" + API + "games/knowns/" + emulatorId + "): " + e.getMessage(), e);
    }
    return Collections.emptyList();
  }

  public List<VpsTable> getInstalledVpsTables() {
    List<VpsTable> vpsTables = new ArrayList<>();
    Set<String> addedVpsIds = new HashSet<>();
    List<GameRepresentation> gamesCached = new ArrayList<>(getVpxGamesCached());
    gamesCached.addAll(getFPGamesCached());
    for (GameRepresentation game : gamesCached) {
      if (game.isDisabled()) {
        continue;
      }
      if (!StringUtils.isEmpty(game.getExtTableId()) && addedVpsIds.add(game.getExtTableId())) {
        VpsTable tableById = client.getVpsService().getTableById(game.getExtTableId());
        if (tableById != null) {
          vpsTables.add(tableById);
        }
      }
    }
    return vpsTables;
  }

  @Nullable
  public GameRepresentation getGameByVpsTable(@NonNull VpsTable vpsTable, @Nullable VpsTableVersion vpsTableVersion) {
    return getGameByVpsTable(vpsTable.getId(), vpsTableVersion != null ? vpsTableVersion.getId() : null);
  }

  @Nullable
  public GameRepresentation getGameByVpsTable(int emulatorId, @NonNull VpsTable vpsTable, @Nullable VpsTableVersion vpsTableVersion) {
    List<GameRepresentation> gamesCached = getGamesCached(emulatorId);
    return getGameByVpsTableId(gamesCached, vpsTable.getId(), vpsTableVersion != null ? vpsTableVersion.getId() : null);
  }

  @Nullable
  public GameRepresentation getGameByVpsTable(@NonNull String vpsTableId, @Nullable String vpsTableVersionId) {
    List<GameRepresentation> gamesCached = getVpxGamesCached();
    gamesCached.addAll(getFPGamesCached());
    return getGameByVpsTableId(gamesCached, vpsTableId, vpsTableVersionId);
  }

  private GameRepresentation getGameByVpsTableId(List<GameRepresentation> gamesCached, @NonNull String vpsTableId, @Nullable String vpsTableVersionId) {
    GameRepresentation hit = null;
    for (GameRepresentation game : gamesCached) {
      if (!StringUtils.isEmpty(game.getExtTableId()) && game.getExtTableId().equals(vpsTableId)) {
        if (vpsTableVersionId == null) {
          hit = game;
          break;
        }

        if (!StringUtils.isEmpty(game.getExtTableVersionId()) && game.getExtTableVersionId().equals(vpsTableVersionId)) {
          hit = game;
          break;
        }
      }
    }
    return hit;
  }

  @NonNull
  public List<GameRepresentation> getGamesByVpsTable(@NonNull String vpsTableId, @Nullable String vpsTableVersionId) {
    List<GameRepresentation> gamesCached = new ArrayList<>(getVpxGamesCached());
    gamesCached.addAll(getFPGamesCached());
    List<GameRepresentation> hits = new ArrayList<>();
    for (GameRepresentation game : gamesCached) {
      if (game == null) {
        continue;
      }
      if (!StringUtils.isEmpty(game.getExtTableId()) && game.getExtTableId().equals(vpsTableId)) {
        if (vpsTableVersionId == null) {
          hits.add(game);
          continue;
        }

        if (!StringUtils.isEmpty(game.getExtTableVersionId()) && game.getExtTableVersionId().equals(vpsTableVersionId)) {
          hits.add(game);
        }
      }
    }
    return hits;
  }

  public List<Integer> getGameIds() {
    try {
      final RestTemplate restTemplate = new RestTemplate();
      return Arrays.asList(restTemplate.getForObject(getRestClient().getBaseUrl() + API + "games/ids", Integer[].class));
    }
    catch (Exception e) {
      LOG.error("Failed to read game ids: " + e.getMessage(), e);
    }
    return Collections.emptyList();
  }

  /**
   * Returns only the ids of the games matching the given filter criteria.
   * Use getGamesByIds() to lazily fetch full game data for exactly those ids.
   */
  public List<Integer> filterGameIds(GameFilterRequest request) {
    try {
      Integer[] ids = getRestClient().post(API + "games/filter", request, Integer[].class);
      return Arrays.asList(ids);
    }
    catch (Exception e) {
      LOG.error("Failed to filter game ids: " + e.getMessage(), e);
    }
    return Collections.emptyList();
  }

  /**
   * Batch-fetches full game data for exactly the given ids (no full-emulator load).
   */
  public List<GameRepresentation> getGamesByIds(List<Integer> ids) {
    if (ids.isEmpty()) {
      return Collections.emptyList();
    }
    try {
      GameRepresentation[] games = getRestClient().post(API + "games/batch", ids, GameRepresentation[].class);
      return new ArrayList<>(Arrays.asList(games));
    }
    catch (Exception e) {
      LOG.error("Failed to batch-fetch games " + ids + ": " + e.getMessage(), e);
    }
    return Collections.emptyList();
  }

  public List<Integer> getGameIdsCached(int emuId) {
    return getGamesCached(emuId).stream().map(g -> g.getId()).collect(Collectors.toList());
  }

  public ScoreSummaryRepresentation getGameScores(int id) {
    try {
      return getRestClient().get(API + "games/scores/" + id, ScoreSummaryRepresentation.class);
    }
    catch (Exception e) {
      LOG.error("Failed to read game scores " + id + ": " + e.getMessage(), e);
    }
    return null;
  }

  public ScoreListRepresentation getScoreHistory(int gameId) {
    return getRestClient().get(API + "games/scorehistory/" + gameId, ScoreListRepresentation.class);
  }

  public HighscoreMetadataRepresentation scanGameScore(int id) {
    try {
      return getRestClient().get(API + "games/scanscore/" + id, HighscoreMetadataRepresentation.class);
    }
    catch (Exception e) {
      LOG.error("Failed to read game scores " + id + ": " + e.getMessage(), e);
    }
    return null;
  }

  public GameRepresentation scanGame(int gameId) {
    return getRestClient().get(API + "games/scan/" + gameId, GameRepresentation.class);
  }

  public FileInfo getHighscoreFileInfo(int gameId) {
    return getRestClient().get(API + "games/highscorefile/" + gameId + "/fileinfo", FileInfo.class);
  }

  /**
   * The file or folder of the given type of the table, resolved by the server for the file layout of the table.
   */
  public FileInfo getFileInfo(int gameId, GameFileType type) {
    return getRestClient().get(API + "games/" + gameId + "/fileinfo/" + type.name(), FileInfo.class);
  }

  public HighscoreFiles getHighscoreFiles(int gameId) {
    return getRestClient().get(API + "games/highscorefiles/" + gameId, HighscoreFiles.class);
  }

  public GameRepresentation saveGame(GameRepresentation game) {
    try {
      return getRestClient().post(API + "games/save", game, GameRepresentation.class);
    }
    catch (Exception e) {
      LOG.error("Failed to save game: " + e.getMessage(), e);
      throw e;
    }
  }

  public GameRepresentation findMatch(String term) throws Exception {
    try {
      Map<String, String> params = new HashMap<>();
      params.put("term", term);
      return getRestClient().post(API + "games/match", params, GameRepresentation.class);
    }
    catch (Exception e) {
      LOG.error("Failed to save game: " + e.getMessage(), e);
      throw e;
    }
  }

  /**
   * Returns the cached games of the emulator, or waits until they are loaded. Parallel calls share one load.
   * The callers get the result of the load itself, so they return even if the cache is cleared in the meantime.
   */
  private List<GameRepresentation> loadGames(int emulatorId) {
    CompletableFuture<List<GameRepresentation>> load;
    synchronized (loadLock) {
      List<GameRepresentation> cachedGames = this.allGames.get(emulatorId);
      if (cachedGames != null) {
        return cachedGames;
      }

      load = runningLoads.get(emulatorId);
      if (load == null) {
        CompletableFuture<List<GameRepresentation>> newLoad = new CompletableFuture<>();
        runningLoads.put(emulatorId, newLoad);
        new Thread(() -> runLoad(emulatorId, newLoad), "LoadingThreadFor_" + emulatorId).start();
        load = newLoad;
      }
    }

    try {
      return load.get();
    }
    catch (InterruptedException e) {
      LOG.error("The loading of known games for emulator {} has been interrupted, games may be in an inconsistent state, "
          + "consider reloading the games", emulatorId, e);
      Thread.currentThread().interrupt();
    }
    catch (ExecutionException e) {
      LOG.error("Failed to load the known games for emulator {}: {}", emulatorId, e.getMessage(), e);
    }
    return Collections.emptyList();
  }

  private void runLoad(int emulatorId, @NonNull CompletableFuture<List<GameRepresentation>> load) {
    try {
      List<GameRepresentation> emulatorGames = this.getKnownGames(emulatorId);
      LOG.info("Loaded {} known games for emulator {}", emulatorGames.size(), emulatorId);
      synchronized (loadLock) {
        //if the cache has been cleared during the load, the result may be outdated and is not cached
        if (runningLoads.remove(emulatorId, load)) {
          this.allGames.put(emulatorId, emulatorGames);
        }
      }
      load.complete(emulatorGames);
    }
    catch (Throwable e) {
      synchronized (loadLock) {
        runningLoads.remove(emulatorId, load);
      }
      load.completeExceptionally(e);
    }
  }

  public List<GameRepresentation> getGamesByEmulator(int emulatorId) {
    return getGamesCached(emulatorId);
  }

  private List<GameRepresentation> getGamesCached(int emulatorId) {
    //TRY TO AVOID THIS! WE SHOULD NEVER FETCH GAMES FOR ALL EMULATORS AT ONCE!!!
    if (emulatorId == -1) {
//      LOG.warn("******************************** Bulk Game Refresh Call *********************************************");
      List<GameRepresentation> games = new ArrayList<>();
      List<GameEmulatorRepresentation> gameEmulators = client.getEmulatorService().getValidatedGameEmulators();
      for (GameEmulatorRepresentation gameEmulator : gameEmulators) {
        if (ignoredEmulatorIds.contains(gameEmulator.getId())) {
          continue;
        }

        List<GameRepresentation> gamesCached = getGamesCached(gameEmulator.getId());
        games.addAll(gamesCached);
      }
      return games;
    }

    // defensive copy: callers may sort or filter the list, the cached one must not be modified
    return new ArrayList<>(loadGames(emulatorId));
  }

  public List<GameRepresentation> getVpxGamesCached() {
    List<GameRepresentation> games = new ArrayList<>();
    List<GameEmulatorRepresentation> gameEmulators = client.getEmulatorService().getValidatedGameEmulators();
    for (GameEmulatorRepresentation gameEmulator : gameEmulators) {
      if (gameEmulator.isVpxEmulator()) {
        int emulatorId = gameEmulator.getId();
        List<GameRepresentation> gamesCached = getGamesCached(emulatorId);
        games.addAll(gamesCached);
      }
    }
    return games;
  }

  public List<GameRepresentation> getFPGamesCached() {
    List<GameRepresentation> games = new ArrayList<>();
    List<GameEmulatorRepresentation> gameEmulators = client.getEmulatorService().getValidatedGameEmulators();
    for (GameEmulatorRepresentation gameEmulator : gameEmulators) {
      if (gameEmulator.isFpEmulator()) {
        int emulatorId = gameEmulator.getId();
        List<GameRepresentation> gamesCached = getGamesCached(emulatorId);
        games.addAll(gamesCached);
      }
    }
    return games;
  }

  public GameRepresentation getVpxGameCached(int gameId) {
    List<GameRepresentation> games = this.getVpxGamesCached();
    Optional<GameRepresentation> first = games.stream().filter(g -> g.getId() == gameId).findFirst();
    if (first.isEmpty()) {
      return getGame(gameId);
    }
    return first.orElse(null);
  }

  public ScoreSummaryRepresentation getRecentScores(int count) {
    return getRestClient().get(API + "games/recent/" + count, ScoreSummaryRepresentation.class);
  }

  public ScoreSummaryRepresentation getRecentScoresByGame(int count, int gameId) {
    return getRestClient().get(API + "games/recent/" + count + "/" + gameId, ScoreSummaryRepresentation.class);
  }

  public boolean resetHighscore(int gameId, long value) {
    Map<String, Long> values = new HashMap<>();
    values.put("gameId", (long) gameId);
    values.put("scoreValue", value);
    return getRestClient().post(API + "games/reset", values, Boolean.class);
  }

  /**
   * Whether the scores of the game can be reset without changing the settings of the ROM.
   */
  public boolean isScoresOnlyResetSupported(int gameId) {
    return Boolean.TRUE.equals(getRestClient().get(API + "games/resetscoresonly/" + gameId, Boolean.class));
  }

  public boolean resetScoresOnly(int gameId) {
    return Boolean.TRUE.equals(getRestClient().post(API + "games/resetscoresonly/" + gameId, new HashMap<>(), Boolean.class));
  }

  public GameScoreValidation getGameScoreValidation(int gameId) {
    return getRestClient().get(API + "games/scorevalidation/" + gameId, GameScoreValidation.class);
  }

  public GameScoreValidation getGameScoreValidation(int gameId, TableDetails tableDetails) {
    if (tableDetails != null) {
      return getRestClient().post(API + "games/scorevalidation/" + gameId, tableDetails, GameScoreValidation.class);
    }
    //else 
    return getRestClient().get(API + "games/scorevalidation/" + gameId, GameScoreValidation.class);
  }
}
