package de.mephisto.vpin.server.games;

import de.mephisto.vpin.connectors.vps.matcher.VpsMatch;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.connectors.vps.model.VPSChanges;
import de.mephisto.vpin.restclient.games.GamesLoadingProgress;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.restclient.dmd.DMDPackageTypes;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.FilterSettings;
import de.mephisto.vpin.restclient.games.GameScoreValidation;
import de.mephisto.vpin.restclient.games.ValidationStateFactory;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionChangeListener;
import de.mephisto.vpin.server.competitions.CompetitionLifecycleService;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.emulators.EmulatorChangeListener;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreChangeEvent;
import de.mephisto.vpin.server.highscores.HighscoreChangeListener;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPack;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.roms.RomService;
import de.mephisto.vpin.server.roms.ScanResult;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.VPXFileScanner;
import de.mephisto.vpin.server.vps.VpsService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Caches the fully resolved {@link Game} instances, grouped by emulator.
 * <p>
 * Threading rules:
 * <ul>
 *   <li>Full emulator fetches are serialized per emulator ({@link #loadLocks}), concurrent callers wait for the
 *   running fetch instead of starting their own.</li>
 *   <li>Invalidations never wait for that lock: they may come from a thread holding the {@link HighscoreService}
 *   monitor while the fetching thread needs it. Invalidations that happen during a fetch are recorded and replayed
 *   after the fetched cache has been stored, so they are not overwritten by older data.</li>
 *   <li>Highscore scans of new games are done outside of the lock for the same reason.</li>
 * </ul>
 */
@Service
public class GameCachingService implements InitializingBean, PreferenceChangedListener, GameLifecycleListener, GameDataChangedListener, CompetitionChangeListener, HighscoreChangeListener, EmulatorChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(GameCachingService.class);

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private GameDetailsRepositoryService gameDetailsRepositoryService;

  @Autowired
  private VPinMameRomAliasService VPinMameRomAliasService;

  @Autowired
  private BackglassService backglassService;

  @Autowired
  private VpsService vpsService;

  @Autowired
  private GameValidationService gameValidationService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private AltColorService altColorService;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private RomService romService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private CompetitionLifecycleService competitionLifecycleService;

  @Autowired
  private SystemService systemService;

  private ServerSettings serverSettings;

  private final Map<Integer, GameEmulatorCache> allGamesByEmulatorId = new ConcurrentHashMap<>();

  /**
   * One lock per emulator, held while the complete game list of the emulator is fetched.
   */
  private final Map<Integer, Object> loadLocks = new ConcurrentHashMap<>();

  /**
   * The full fetches that are running right now, they collect the invalidations that happen in the meantime.
   */
  private final List<FetchTracker> runningFetches = new CopyOnWriteArrayList<>();

  /**
   * Ids of the games that are being built right now. A highscore change fired while a game is built comes from that
   * build itself (the forced score scan), which reads the new highscore anyway.
   */
  private final Set<Integer> gamesInBuild = ConcurrentHashMap.newKeySet();

  /**
   * New games found by a full fetch, the "created" event fired for them must not rebuild them again.
   */
  private final Set<Integer> createdEventsToSkip = ConcurrentHashMap.newKeySet();

  private final Object saveLock = new Object();

  /**
   * Running fetchEmulatorGames() calls by emulator id: [steps done, steps total], every game takes two steps
   * (details + validation)
   */
  private final Map<Integer, AtomicInteger[]> loadingProgress = new ConcurrentHashMap<>();

  /**
   * Sum of all game lists that are being built right now, total is 0 when nothing is loading.
   */
  public GamesLoadingProgress getLoadingProgress() {
    int done = 0;
    int total = 0;
    for (AtomicInteger[] counters : loadingProgress.values()) {
      done += counters[0].get();
      total += counters[1].get();
    }
    return new GamesLoadingProgress(done / 2, total / 2);
  }

  public void clearCache() {
    for (FetchTracker tracker : runningFetches) {
      tracker.cleared = true;
    }
    allGamesByEmulatorId.clear();
  }

  public void clearCacheForEmulator(int emulatorId) {
    for (FetchTracker tracker : runningFetches) {
      if (tracker.emulatorId == emulatorId) {
        tracker.cleared = true;
      }
    }
    allGamesByEmulatorId.remove(emulatorId);
  }

  /**
   * Rebuilds the given game and returns the fresh instance. A game that is not cached yet is loaded.
   */
  @Nullable
  public Game invalidate(int gameId) {
    trackInvalidation(gameId);
    if (getGameCached(gameId) == null) {
      return getGame(gameId);
    }
    return refresh(gameId);
  }

  /**
   * Rebuilds the given game only if it is cached, a game that is not cached is loaded fresh on the next read anyway.
   * Used by the change listeners.
   */
  private void evict(int gameId) {
    trackInvalidation(gameId);
    if (getGameCached(gameId) != null) {
      refresh(gameId);
    }
  }

  public void invalidateByRom(int emulatorId, @NonNull String rom) {
    GameEmulatorCache emulatorCache = allGamesByEmulatorId.get(emulatorId);
    if (emulatorCache == null) {
      return;
    }
    for (Game game : emulatorCache.findGames(g -> matchesRom(g, rom))) {
      evict(game.getId());
    }
  }

  @Nullable
  public Game scanGame(int gameId, boolean forceScan) {
    Game game = null;
    try {
      game = frontendService.getOriginalGame(gameId);
      if (game != null) {
        GameDetailsInfo gameDetailsInfo;
        gamesInBuild.add(gameId);
        try {
          gameDetailsInfo = applyGameDetails(game, forceScan, true, null, null);
        }
        finally {
          gamesInBuild.remove(gameId);
        }

        vPinMameService.clearCacheFor(game.getRom());
        if (game.isVpxGame() || (gameDetailsInfo.newGame && game.isFpGame())) {
          highscoreService.scanScore(game, EventOrigin.USER_INITIATED);
        }
        return invalidate(gameId);
      }
      else {
        LOG.error("No game found to be scanned with ID '{}'", gameId);
      }
    }
    catch (Exception e) {
      if (game != null) {
        LOG.error("Game scan for \"{}\" ({}) failed: {}", game.getGameDisplayName(), gameId, e.getMessage(), e);
      }
      else {
        LOG.error("Game scan for game {} failed: {}", gameId, e.getMessage(), e);
      }
    }
    return game;
  }

  @Nullable
  public Game getGame(int id) {
    Game game = getGameCached(id);
    if (game != null) {
      return game;
    }

    GameDetailsInfo info = buildGame(id, true);
    //ignore unlinked games
    if (info == null) {
      return null;
    }
    game = info.game;
    allGamesByEmulatorId.computeIfAbsent(game.getEmulatorId(), emulatorId -> new GameEmulatorCache()).put(game);

    if (info.newGame) {
      //the game is cached already, so the highscore change of the initial scan refreshes the cached instance
      scanNewGameScore(game);
      Game refreshed = getGameCached(id);
      if (refreshed != null) {
        return refreshed;
      }
    }
    return game;
  }

  @Nullable
  private Game getGameCached(int id) {
    for (GameEmulatorCache cache : allGamesByEmulatorId.values()) {
      Game game = cache.get(id);
      if (game != null) {
        return game;
      }
    }
    return null;
  }

  /**
   * All games that are cached right now, nothing is loaded.
   */
  private List<Game> getCachedGames() {
    List<Game> games = new ArrayList<>();
    for (GameEmulatorCache cache : allGamesByEmulatorId.values()) {
      games.addAll(cache.getGames());
    }
    return games;
  }

  /**
   * Returns the games of the emulator that use the given ROM, alias or table name (case-insensitive).
   */
  public List<Game> getGamesByRom(int emulatorId, @NonNull String rom) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null) {
      return new ArrayList<>();
    }
    GameEmulatorCache emulatorCache = getOrFetchEmulatorCache(emulator, Collections.emptyMap());
    return new ArrayList<>(emulatorCache.findGames(g -> matchesRom(g, rom)));
  }

  /**
   * The matching used for all ROM based lookups and invalidations: ROM, ROM alias and table name (the alternative
   * ROM name), for Zen games the game name, always trimmed and case-insensitive.
   */
  static boolean matchesRom(@NonNull Game game, @Nullable String rom) {
    if (StringUtils.isBlank(rom)) {
      return false;
    }
    String value = rom.trim();
    return equalsTrimmedIgnoreCase(game.getRom(), value)
        || equalsTrimmedIgnoreCase(game.getRomAlias(), value)
        || equalsTrimmedIgnoreCase(game.getTableName(), value)
        || (game.isZenGame() && equalsTrimmedIgnoreCase(game.getGameName(), value));
  }

  private static boolean equalsTrimmedIgnoreCase(@Nullable String a, @NonNull String trimmed) {
    return a != null && a.trim().equalsIgnoreCase(trimmed);
  }

  /**
   * Returns the games of the given emulator, or with -1 the games of all enabled <b>VPX</b> emulators.
   * Use {@link #getKnownFpGames(int)} for Future Pinball, other emulator types are only returned for an explicit id.
   */
  @SuppressWarnings("unused")
  public List<Game> getKnownGames(int emulatorId) {
    List<Game> games = new ArrayList<>();
    if (emulatorId == -1) {
      games.addAll(getGamesOfEmulators(emulatorService.getVpxGameEmulators()));
    }
    else {
      games.addAll(getGamesOfEmulator(emulatorId));
    }
    games.sort(Comparator.comparing(o -> o.getGameDisplayName().toLowerCase()));
    return games;
  }

  /**
   * Returns the games of all enabled and valid emulators, regardless of their type (VPX, Future Pinball, ...).
   */
  public List<Game> getAllKnownGames() {
    List<Game> games = new ArrayList<>(getGamesOfEmulators(emulatorService.getValidGameEmulators()));
    games.sort(Comparator.comparing(o -> o.getGameDisplayName().toLowerCase()));
    return games;
  }

  /**
   * Returns the games of the given emulator, or with -1 the games of all enabled Future Pinball emulators.
   */
  @SuppressWarnings("unused")
  public List<Game> getKnownFpGames(int emulatorId) {
    List<Game> games = new ArrayList<>();
    if (emulatorId == -1) {
      games.addAll(getGamesOfEmulators(emulatorService.getFpGameEmulators()));
    }
    else {
      games.addAll(getGamesOfEmulator(emulatorId));
    }
    games.sort(Comparator.comparing(o -> o.getGameDisplayName().toLowerCase()));
    return games;
  }

  /**
   * The games of an explicitly requested emulator, also when it is disabled in the frontend: Studio lists them as
   * disabled tables (e.g. a VPX 10.9 installation that is only started by hand). The "all emulators" lists of
   * {@link #getGamesOfEmulators(List)} skip disabled emulators.
   */
  private List<Game> getGamesOfEmulator(int emulatorId) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator != null) {
      return getOrFetchEmulatorCache(emulator, Collections.emptyMap()).getGames();
    }
    return Collections.emptyList();
  }

  private List<Game> getGamesOfEmulators(@NonNull List<GameEmulator> gameEmulators) {
    List<Game> games = new ArrayList<>();
    Map<Integer, GameDetails> mappedGameDetails = null;
    for (GameEmulator gameEmulator : gameEmulators) {
      if (gameEmulator.isEnabled()) {
        GameEmulatorCache cache = allGamesByEmulatorId.get(gameEmulator.getId());
        if ((cache == null || !cache.isFullyLoaded()) && mappedGameDetails == null) {
          //load the details once for all emulators that have to be fetched
          mappedGameDetails = loadAllGameDetails();
        }
        GameEmulatorCache emulatorCache = getOrFetchEmulatorCache(gameEmulator, mappedGameDetails != null ? mappedGameDetails : Collections.emptyMap());
        games.addAll(emulatorCache.getGames());
      }
    }
    return games;
  }

  private Map<Integer, GameDetails> loadAllGameDetails() {
    Map<Integer, GameDetails> mappedGameDetails = new LinkedHashMap<>();
    for (GameDetails gameDetails : gameDetailsRepositoryService.findAll()) {
      mappedGameDetails.putIfAbsent(gameDetails.getPupId(), gameDetails);
    }
    return mappedGameDetails;
  }

  /**
   * Returns the fully loaded cache of the emulator, fetches it if needed. New games found by the fetch get their
   * initial highscore scan and the "game created" event here, after the load lock has been released.
   */
  private GameEmulatorCache getOrFetchEmulatorCache(@NonNull GameEmulator emulator, @NonNull Map<Integer, GameDetails> mappedGameDetails) {
    LoadResult result = loadEmulatorCache(emulator, mappedGameDetails);
    GameEmulatorCache cache = result.cache;

    //replay the invalidations that happened during the fetch, the fetched data may be older
    for (Integer gameId : result.invalidatedDuringFetch) {
      refresh(gameId);
    }

    List<Integer> newGameIds = cache.drainPendingNewGameIds();
    for (Integer newGameId : newGameIds) {
      Game game = cache.get(newGameId);
      if (game != null) {
        scanNewGameScore(game);
      }
    }
    for (Integer newGameId : newGameIds) {
      createdEventsToSkip.add(newGameId);
      try {
        gameLifecycleService.notifyGameCreated(newGameId);
      }
      finally {
        createdEventsToSkip.remove(newGameId);
      }
    }
    return cache;
  }

  /**
   * Nothing in here may wait for the {@link HighscoreService} monitor (see class comment), so the replay of the
   * invalidations and the score scans of new games are left to the caller.
   */
  private LoadResult loadEmulatorCache(@NonNull GameEmulator emulator, @NonNull Map<Integer, GameDetails> mappedGameDetails) {
    int emulatorId = emulator.getId();
    GameEmulatorCache existing = allGamesByEmulatorId.get(emulatorId);
    if (existing != null && existing.isFullyLoaded()) {
      return new LoadResult(existing, Collections.emptySet());
    }

    Object lock = loadLocks.computeIfAbsent(emulatorId, id -> new Object());
    synchronized (lock) {
      existing = allGamesByEmulatorId.get(emulatorId);
      if (existing != null && existing.isFullyLoaded()) {
        return new LoadResult(existing, Collections.emptySet());
      }

      // Either absent or a partial stub created by individual getGame() calls — do a full fetch.
      FetchTracker tracker = new FetchTracker(emulatorId);
      runningFetches.add(tracker);
      try {
        GameEmulatorCache freshCache = fetchEmulatorGames(emulator, mappedGameDetails);
        if (tracker.cleared) {
          //the cache has been cleared while it was fetched, so the result is not stored, the next read fetches again
          LOG.info("Game cache of emulator {} has been cleared during the fetch, the result is not cached.", emulator.getName());
          return new LoadResult(freshCache, Collections.emptySet());
        }
        allGamesByEmulatorId.put(emulatorId, freshCache);
        //from now on invalidations hit the stored cache directly
        runningFetches.remove(tracker);
        return new LoadResult(freshCache, new HashSet<>(tracker.invalidatedGameIds));
      }
      finally {
        runningFetches.remove(tracker);
      }
    }
  }

  private GameEmulatorCache fetchEmulatorGames(@NonNull GameEmulator emulator, @NonNull Map<Integer, GameDetails> mappedGameDetails) {
    long start = System.currentTimeMillis();
    List<Game> gamesByEmulator = frontendService.getGamesByEmulator(emulator.getId()).stream()
        .filter(g -> g.getEmulator() != null)
        .collect(Collectors.toList());
    FilterSettings filterSettings = preferencesService.getJsonPreference(PreferenceNames.FILTER_SETTINGS, FilterSettings.class);
    boolean findFirstIssueOnly = filterSettings.getIssueType() == -1;

    Map<Integer, GameDetails> gameDetailsMap = mappedGameDetails;
    if (mappedGameDetails.isEmpty() && !gamesByEmulator.isEmpty()) {
      gameDetailsMap = loadAllGameDetails();
    }

    AtomicInteger[] progress = {new AtomicInteger(), new AtomicInteger(gamesByEmulator.size() * 2)};
    loadingProgress.put(emulator.getId(), progress);
    try {
      return fetchEmulatorGames(emulator, gamesByEmulator, gameDetailsMap, findFirstIssueOnly, progress[0], start);
    }
    finally {
      loadingProgress.remove(emulator.getId());
    }
  }

  private GameEmulatorCache fetchEmulatorGames(@NonNull GameEmulator emulator, @NonNull List<Game> gamesByEmulator,
                                               @NonNull Map<Integer, GameDetails> resolvedMap, boolean findFirstIssueOnly,
                                               @NonNull AtomicInteger progress, long start) {
    //the table files of new games are scanned in parallel up front, everything that touches a database stays sequential
    Map<Integer, ScanResult> preScanned = preScanNewGames(gamesByEmulator, resolvedMap, progress);
    List<GameDetailsInfo> infos = gamesByEmulator.stream()
        .map(game -> {
          ScanResult scanResult = preScanned.get(game.getId());
          GameDetailsInfo info = applyGameDetails(game, false, false, resolvedMap.get(game.getId()), scanResult);
          if (scanResult == null) {
            //pre-scanned games have been counted by the scan already
            progress.incrementAndGet();
          }
          return info;
        })
        .toList();

    boolean hasNewGames = infos.stream().anyMatch(info -> info.newGame);
    if (hasNewGames) {
      if (SystemService.isPinballEmulatorRunning()) {
        LOG.info("New games have been found, the frontend is not killed because a table is played.");
      }
      else {
        LOG.info("New games have been found, automatically killing frontend to release locks.");
        frontendService.killFrontend();
      }
    }

    infos.forEach(info -> {
      applyGameValidation(info, findFirstIssueOnly);
      progress.incrementAndGet();
    });

    GameEmulatorCache cache = new GameEmulatorCache(gamesByEmulator);
    for (GameDetailsInfo info : infos) {
      if (info.newGame) {
        //the initial highscore scan and the "created" event follow once the load lock has been released
        cache.addPendingNewGameId(info.game.getId());
      }
    }
    long duration = System.currentTimeMillis() - start;
    long avg = 0;
    if (!gamesByEmulator.isEmpty()) {
      avg = duration / gamesByEmulator.size();
    }
    LOG.info("Game fetch for emulator {} took {}ms / {} games / {}ms avg.", emulator.getName(), duration, gamesByEmulator.size(), avg);
    return cache;
  }

  /**
   * The modification date and size of the files the scan result depends on: the table file and the .vbs file VPX runs
   * instead of its script.
   *
   * @return null if the game is no VPX table or the file does not exist, e.g. because the drive is not available
   */
  @Nullable
  static String getScannedFiles(@NonNull Game game) {
    File gameFile = game.isVpxGame() ? game.getGameFile() : null;
    if (gameFile == null || !gameFile.isFile()) {
      return null;
    }
    String state = gameFile.lastModified() + ":" + gameFile.length();
    File vbsFile = game.getEffectiveVBSFile();
    if (vbsFile != null && vbsFile.isFile()) {
      state += "|" + vbsFile.lastModified() + ":" + vbsFile.length();
    }
    return state;
  }

  /**
   * True if the script may have been changed outside the Studio since the last scan, e.g. with the editor of VPX.
   */
  static boolean isScriptChanged(@NonNull Game game, @NonNull GameDetails gameDetails) {
    String current = getScannedFiles(game);
    if (current == null) {
      return false;
    }
    boolean changed;
    if (gameDetails.getScannedFiles() != null) {
      changed = !current.equals(gameDetails.getScannedFiles());
    }
    else {
      //scanned by an older version: every save of the details sets the date, so an outdated NVOffset is not found by it
      changed = gameDetails.getNvOffset() > 0
          || (gameDetails.getUpdatedAt() != null && game.getGameFile().lastModified() > gameDetails.getUpdatedAt().toEpochMilli());
    }
    if (!changed) {
      return false;
    }

    //the scan of a locked file has no result and would overwrite the ROM
    try (InputStream in = new FileInputStream(game.getGameFile())) {
      in.read();
    }
    catch (IOException e) {
      LOG.info("\"{}\" has been changed, but can not be scanned yet: {}", game.getGameDisplayName(), e.getMessage());
      return false;
    }
    LOG.info("The script of \"{}\" may have been changed since the last scan, scanning it again.", game.getGameDisplayName());
    return true;
  }

  /**
   * Scans the table files of the games that have no {@link GameDetails} yet or whose script has been changed, in parallel. The file scan is the
   * expensive part of the initial table scan and does not use any database, so it is safe to run concurrently.
   * A game that is missing in the result (e.g. a failed scan) is scanned again by {@link #applyGameDetails}.
   */
  private Map<Integer, ScanResult> preScanNewGames(@NonNull List<Game> games, @NonNull Map<Integer, GameDetails> resolvedMap,
                                                   @NonNull AtomicInteger progress) {
    List<Game> newGames = games.stream()
        .filter(game -> game.isVpxGame() || game.isFpGame())
        .filter(game -> !resolvedMap.containsKey(game.getId()) || isScriptChanged(game, resolvedMap.get(game.getId())))
        .toList();
    if (newGames.size() < 2 || VPXFileScanner.MAX_PARALLEL_SCANS < 2) {
      return Collections.emptyMap();
    }

    long start = System.currentTimeMillis();
    Map<Integer, ScanResult> results = new ConcurrentHashMap<>();
    AtomicInteger threadCounter = new AtomicInteger();
    try (ExecutorService executor = Executors.newFixedThreadPool(VPXFileScanner.MAX_PARALLEL_SCANS, r -> {
      Thread thread = new Thread(r, "game-pre-scan-" + threadCounter.incrementAndGet());
      thread.setDaemon(true);
      return thread;
    })) {
      for (Game game : newGames) {
        executor.submit(() -> {
          try {
            results.put(game.getId(), romService.scanGameFile(game));
            progress.incrementAndGet();
          }
          catch (Exception e) {
            LOG.error("Pre-scan of \"{}\" failed: {}", game.getGameDisplayName(), e.getMessage(), e);
          }
        });
      }
    } //close() waits for all scans
    LOG.info("Pre-scan of {} new or changed games took {}ms ({} threads).", newGames.size(), System.currentTimeMillis() - start, VPXFileScanner.MAX_PARALLEL_SCANS);
    return results;
  }

  /**
   * Builds the game with the given id from the frontend data, or null if it does not exist or has no emulator.
   */
  @Nullable
  private GameDetailsInfo buildGame(int gameId, boolean forceScoreScan) {
    Game game = frontendService.getOriginalGame(gameId);
    if (game == null || game.getEmulator() == null) {
      return null;
    }
    gamesInBuild.add(gameId);
    try {
      GameDetailsInfo info = applyGameDetails(game, false, forceScoreScan, null, null);
      applyGameValidation(info, true);
      return info;
    }
    finally {
      gamesInBuild.remove(gameId);
    }
  }

  /**
   * Rebuilds the game and replaces the cached instance in place, so it never disappears from a game list.
   * A game that does not exist anymore is removed from the cache.
   */
  @Nullable
  private Game refresh(int gameId) {
    GameDetailsInfo info = buildGame(gameId, false);
    if (info == null) {
      for (GameEmulatorCache cache : allGamesByEmulatorId.values()) {
        cache.delete(gameId);
      }
      return null;
    }

    Game game = info.game;
    for (Map.Entry<Integer, GameEmulatorCache> entry : allGamesByEmulatorId.entrySet()) {
      if (entry.getKey() != game.getEmulatorId()) {
        //the game has been moved to another emulator
        entry.getValue().delete(gameId);
      }
    }
    allGamesByEmulatorId.computeIfAbsent(game.getEmulatorId(), emulatorId -> new GameEmulatorCache()).put(game);
    if (info.newGame) {
      scanNewGameScore(game);
    }
    return game;
  }

  /**
   * The initial highscore scan of a game that has just got its GameDetails, the same for every path a new game is
   * found by. The resulting highscore change refreshes the cached instance.
   */
  private void scanNewGameScore(@NonNull Game game) {
    if (game.isVpxGame() || game.isFpGame()) {
      try {
        highscoreService.scanScore(game, EventOrigin.INITIAL_SCAN);
      }
      catch (Exception e) {
        LOG.error("Initial highscore scan for \"{}\" failed: {}", game.getGameDisplayName(), e.getMessage(), e);
      }
    }
  }

  private void trackInvalidation(int gameId) {
    for (FetchTracker tracker : runningFetches) {
      tracker.invalidatedGameIds.add(gameId);
    }
  }

  private GameDetailsInfo applyGameDetails(@NonNull Game game, boolean forceScan, boolean forceScoreScan, @Nullable GameDetails gameDetails,
                                           @Nullable ScanResult preScanned) {
    if (gameDetails == null) {
      gameDetails = gameDetailsRepositoryService.findByPupId(game.getId());
    }
    boolean newGame = (gameDetails == null);

    TableDetails tableDetails = null;
    if (gameDetails == null || forceScan || isScriptChanged(game, gameDetails)) {
      if (gameDetails == null) {
        gameDetails = new GameDetails();
        gameDetails.setCreatedAt(Instant.now());
        // a new game that is scanned explicitly is an upload, import or copy, which has its own VPS match option
        gameDetails.setVpsAutoMatched(forceScan);
      }

      tableDetails = frontendService.getTableDetails(game.getId());

      if (game.isVpxGame() || game.isFpGame()) {
        //read before the scan, so a change during the scan is noticed the next time
        gameDetails.setScannedFiles(getScannedFiles(game));
        ScanResult scanResult = preScanned != null ? preScanned : romService.scanGameFile(game);
        String scannedRomName = scanResult.getRom();
        String scannedTableName = scanResult.getTableName();

        //always prefer PinUP Popper ROM name over the scanned value
        if (tableDetails != null && StringUtils.isEmpty(scannedRomName) && !StringUtils.isEmpty(tableDetails.getRomName())) {
          scannedRomName = tableDetails.getRomName();
        }

        if (tableDetails != null && StringUtils.isEmpty(scannedTableName) && !StringUtils.isEmpty(tableDetails.getRomAlt())) {
          scannedTableName = tableDetails.getRomAlt();
        }
        gameDetails.setFoundControllerStop(scanResult.isFoundControllerStop());
        gameDetails.setFoundTableExit(scanResult.isFoundTableExit());
        gameDetails.setVpinSpa(scanResult.isVpinSpa());
        gameDetails.setRomName(scannedRomName);
        gameDetails.setTableName(scannedTableName);
        gameDetails.setNvOffset(scanResult.getNvOffset());
        gameDetails.setHsFileName(scanResult.getHsFileName());
        gameDetails.setVrRoomEnabled(!scanResult.isVrRoomDisabled());
        gameDetails.setVrRoomSupport(scanResult.isVrRoomSupport());

        gameDetails.setDMDType(scanResult.getDMDType() != null ? DMDPackageTypes.valueOf(scanResult.getDMDType()) : DMDPackageTypes.Standard);
        gameDetails.setDMDGameName(scanResult.getDMDGameName());
        gameDetails.setDMDProjectFolder(scanResult.getDMDProjectFolder());

        gameDetails.setPupPack(scanResult.getPupPackName());
        gameDetails.setAssets(StringUtils.join(scanResult.getAssets(), "|"));
        gameDetails.setScripts(StringUtils.join(scanResult.getScripts(), ","));
        gameDetails.setScriptHints(scanResult.getScriptHints() != null ? scanResult.getScriptHints().serialize() : null);
      }
      else {
        if (tableDetails != null) {
          gameDetails.setRomName(tableDetails.getRomName());
          gameDetails.setTableName(tableDetails.getRomAlt());
        }
      }

      gameDetails.setPupId(game.getId());
      gameDetails.setUpdatedAt(Instant.now());

      boolean saved = true;
      synchronized (saveLock) {
        if (newGame) {
          //check-then-insert must be atomic, otherwise concurrent builds of the same new game create duplicate rows
          GameDetails concurrentlyCreated = gameDetailsRepositoryService.findByPupId(game.getId());
          if (concurrentlyCreated != null) {
            gameDetails = concurrentlyCreated;
            newGame = false;
            saved = false;
          }
          else {
            gameDetailsRepositoryService.saveAndFlush(gameDetails);
          }
        }
        else {
          gameDetailsRepositoryService.saveAndFlush(gameDetails);
        }
      }
      if (saved) {
        LOG.info("Created GameDetails for {}, was forced: {}", game.getGameDisplayName(), forceScan);
      }
    }

    GameEmulator emulator = game.getEmulator();
    if (emulator != null && emulator.isVpxEmulator() && emulator.getExe() != null && emulator.getExe().exists()) {
      game.setLauncher(emulator.getExe().getName());
    }

    //apply the alt launcher exe as actually used one
    if (!StringUtils.isEmpty(game.getAltLauncherExe()) && game.getAltLauncherExe().contains(".exe")) {
      game.setLauncher(game.getAltLauncherExe());
    }

    //only apply legacy table name if the frontend fields are empty
    if (StringUtils.isEmpty(game.getTableName())) {
      game.setTableName(gameDetails.getTableName());
    }

    if (StringUtils.isEmpty(game.getRom())) {
      game.setRom(gameDetails.getRomName());
    }

    if (game.isZenGame()) {
      game.setRom(game.getGameDisplayName());
    }

    if (game.getDateAdded() == null) {
      game.setDateAdded(OffsetDateTime.ofInstant(gameDetails.getCreatedAt(), ZoneId.systemDefault()));
    }
    if (game.getDateUpdated() == null) {
      game.setDateUpdated(OffsetDateTime.ofInstant(gameDetails.getUpdatedAt(), ZoneId.systemDefault()));
    }

    //check alias
    if (game.getEmulator() != null && !game.isZenGame()) {
      String originalRom = VPinMameRomAliasService.getRomForAlias(game.getEmulator(), game.getGameFile() != null ? game.getGameFile().getParentFile() : null, game.getRom());
      if (!StringUtils.isEmpty(originalRom)) {
        String aliasName = game.getRom();
        game.setRom(originalRom);
        game.setRomAlias(aliasName);
      }
    }

    // fill scanned values
    game.setAssets(gameDetails.getAssets());
    game.setMusicScripted(gameDetails.getAssets() != null && (gameDetails.getAssets().contains(".mp3") || gameDetails.getAssets().contains(".wav") || gameDetails.getAssets().contains(".ogg")));
    game.setScannedRom(gameDetails.getRomName());
    game.setScannedHsFileName(gameDetails.getHsFileName());
    game.setScannedAltRom(gameDetails.getTableName());
    game.setIgnoreUpdates(gameDetails.getIgnoreUpdates() != null ? gameDetails.getIgnoreUpdates() : false);
    game.setVrRoomEnabled(gameDetails.getVrRoomEnabled() != null ? gameDetails.getVrRoomEnabled() : false);
    game.setVrRoomSupport(gameDetails.getVrRoomSupport() != null ? gameDetails.getVrRoomSupport() : false);
    game.setFoundControllerStop(gameDetails.getFoundControllerStop() != null ? gameDetails.getFoundControllerStop() : true);
    game.setFoundTableExit(gameDetails.getFoundTableExit() != null ? gameDetails.getFoundTableExit() : true);
    game.setVpinSpa(Boolean.TRUE.equals(gameDetails.getVpinSpa()));

    game.setDMDType(gameDetails.getDMDType());
    game.setDMDGameName(gameDetails.getDMDGameName());
    game.setDMDProjectFolder(gameDetails.getDMDProjectFolder());

    game.setScripts(StringUtils.split(gameDetails.getScripts(), ","));

    game.setNvOffset(gameDetails.getNvOffset());
    game.setCardDisabled(gameDetails.isCardsDisabled() != null && gameDetails.isCardsDisabled());
    game.setBackglassRandomized(Boolean.TRUE.equals(gameDetails.getBackglassRandomized()));
    game.setFpPinEvent(gameDetails.getFpPinEvent());
    game.setFpDmdExt(gameDetails.getFpDmdExt());
    game.setLcdTable(Boolean.TRUE.equals(gameDetails.getLcdTable()));

    game.setEventLogAvailable(gameDetails.getEventLog() != null);

    //only apply legacy highscore name if the Popper fields are empty
    if (StringUtils.isEmpty(game.getHsFileName())) {
      game.setHsFileName(gameDetails.getHsFileName());
    }
    else {
      //TODO this smells. The TableDetails are only loaded in case the game has no highscore filename, because this one is mapped to a custom field
      if (tableDetails == null) {
        tableDetails = frontendService.getTableDetails(game.getId());
      }
    }

    gameDetails = linkStandaloneGame(game, gameDetails);

    // Only apply VPS data if the frontend does not provide them
    if (StringUtils.isEmpty(game.getExtTableId())) {
      game.setExtTableId(gameDetails.getExtTableId());
    }
    if (StringUtils.isEmpty(game.getExtTableVersionId())) {
      game.setExtTableVersionId(gameDetails.getExtTableVersionId());
    }
    if (StringUtils.isEmpty(game.getVersion())) {
      game.setVersion(gameDetails.getTableVersion());
    }

    game.setHighscoreCardTemplateId(gameDetails.getTemplateId());
    game.setInstructionCardTemplateId(gameDetails.getInstructionCardTemplateId());
    game.setWheelTemplateId(gameDetails.getWheelTemplateId());

    game.setComment(gameDetails.getNotes());

    //PUP pack assignment: the scanned name is what the script references, the PUP pack name is the installed one (if any).
    game.setScannedPupPackName(gameDetails.getPupPack());
    resolvePupPackName(game);

    game.setIgnoredValidations(ValidationState.toIds(gameDetails.getIgnoredValidations()));
    game.setAltSoundAvailable(altSoundService.isAltSoundAvailable(game));
    game.setAltColorType(altColorService.getAltColorType(game));

    DirectB2S b2s = backglassService.getCacheDirectB2SAndVersions(game);
    game.setDirectB2SVersions(b2s != null ? b2s.getVersions() : Collections.emptyList());

    String updates = gameDetails.getUpdates();
    game.setVpsUpdates(VPSChanges.fromJson(updates));
    vpsService.applyVersionInfo(game);

    //do not parse highscore and generate highscore cards for new games here, the initial scan follows separately
    if (game.isVpxGame()) {
      if (!newGame) {
        Optional<Highscore> highscore = this.highscoreService.getHighscore(game, forceScoreScan, EventOrigin.USER_INITIATED);
        if (highscore.isPresent()) {
          Highscore hscr = highscore.get();
          game.setHighscoreType(hscr.getType() != null ? HighscoreType.valueOf(hscr.getType()) : null);
        }

        if (game.getHighscoreType() == null && systemService.getScoringDatabase().isNvRam(game.getRom())) {
          game.setHighscoreType(HighscoreType.NVRam);
        }
      }
    }
    else if (game.isFpGame()) {
      game.setHighscoreType(HighscoreType.FPRam);
    }

    return new GameDetailsInfo(game, gameDetails, tableDetails, newGame);
  }

  /**
   * Standalone mode has no database with VPS links and no import that matches the tables, but e.g. competitions need
   * them: a table that is not linked yet is linked with the VPS table of its information file (see
   * {@link de.mephisto.vpin.server.vpx.VpxTableInfoFile}). The version of the file is used if it belongs to this VPS table,
   * otherwise it is searched by the auto-match. A table without such an id is auto-matched. This runs once per table, as the result is
   * stored. No information file is written here, that would create one for every table.
   * <p>
   * The link is saved without {@link GameService#vpsLink}, its events would build the game again.
   *
   * @return the current game details, the given ones may be outdated when the complete game list is fetched
   */
  @NonNull
  private GameDetails linkStandaloneGame(@NonNull Game game, @NonNull GameDetails gameDetails) {
    EmulatorType type = game.getEmulator() != null ? game.getEmulator().getType() : null;
    boolean listedTable = type != null && type.isPupGameImportSupported();
    if (!StringUtils.isEmpty(gameDetails.getExtTableId()) || !(game.isVpxGame() || game.isFpGame() || listedTable)
        || frontendService.getFrontendType() != FrontendType.Standalone) {
      return gameDetails;
    }
    if (listedTable && gameDetails.isVpsAutoMatched()) {
      // the id of the bundled table list can't be removed, a reset link must stay reset
      return gameDetails;
    }

    try {
      String vpsId = frontendService.getTableInfoVpsId(game.getId());
      if (StringUtils.isEmpty(vpsId)) {
        return autoMatchStandaloneGame(game, gameDetails);
      }
      VpsTable vpsTable = vpsService.getTableById(vpsId);
      if (vpsTable == null) {
        //probably newer than the local VPS database
        return gameDetails;
      }

      VpsTableVersion infoVersion = vpsTable.getTableVersionById(frontendService.getTableInfoVpsVersionId(game.getId()));
      //also with a known VPS version, for the version of the table itself
      VpsMatch match = findTableVersion(game, vpsId);
      String matchedVersionId = match != null ? match.getExtTableVersionId() : null;
      if (!vpsId.equals(frontendService.getTableInfoVpsId(game.getId()))) {
        //reset or changed by the user during the auto-match
        return gameDetails;
      }

      GameDetails linked = gameDetailsRepositoryService.linkVpsTableIfUnlinked(game.getId(), vpsId,
          infoVersion != null ? infoVersion.getId() : matchedVersionId, match != null ? match.getVersion() : null);
      if (linked == null) {
        return gameDetails;
      }
      LOG.info("\"{}\" is linked with VPS table {}/{}, its information file has VPS table {}.", game.getGameDisplayName(),
          linked.getExtTableId(), linked.getExtTableVersionId(), vpsId);
      return linked;
    }
    catch (Exception e) {
      LOG.error("Failed to link \"{}\" with the VPS table of its information file: {}", game.getGameDisplayName(), e.getMessage(), e);
      return gameDetails;
    }
  }

  @NonNull
  private GameDetails autoMatchStandaloneGame(@NonNull Game game, @NonNull GameDetails gameDetails) {
    if (gameDetails.isVpsAutoMatched() || !vpsService.isLoaded()) {
      return gameDetails;
    }

    VpsMatch match = null;
    try {
      match = vpsService.autoMatch(game, false);
    }
    catch (Exception e) {
      LOG.error("VPS auto-match of \"{}\" failed: {}", game.getGameDisplayName(), e.getMessage(), e);
    }

    boolean matched = match != null && !StringUtils.isEmpty(match.getExtTableId());
    GameDetails result = gameDetailsRepositoryService.saveVpsAutoMatch(game.getId(),
        matched ? match.getExtTableId() : null, matched ? match.getExtTableVersionId() : null, matched ? match.getVersion() : null);
    if (result == null) {
      return gameDetails;
    }
    LOG.info("Auto-matched \"{}\" with VPS table {}/{}.", game.getGameDisplayName(), result.getExtTableId(), result.getExtTableVersionId());
    return result;
  }

  /**
   * An auto-match without overwrite keeps the VPS table of the game and only searches the table version.
   */
  @Nullable
  private VpsMatch findTableVersion(@NonNull Game game, @NonNull String vpsId) {
    String extTableId = game.getExtTableId();
    game.setExtTableId(vpsId);
    try {
      return vpsService.autoMatch(game, false);
    }
    catch (Exception e) {
      LOG.error("Failed to find the VPS table version of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      return null;
    }
    finally {
      game.setExtTableId(extTableId);
    }
  }

  private void applyGameValidation(@NonNull GameDetailsInfo gameDetailsInfo, boolean findFirstIssueOnly) {
    //run validations at the end!!!
    Game game = gameDetailsInfo.game;
    List<ValidationState> validationStates = gameValidationService.validate(gameDetailsInfo.game, findFirstIssueOnly);
    boolean hasMissingAssets = gameValidationService.hasMissingAssets(validationStates);
    if (!hasMissingAssets && findFirstIssueOnly && !validationStates.isEmpty()) {
      // the validation stopped at a non-media issue, the screen assets have not been checked yet
      hasMissingAssets = gameValidationService.hasMissingScreenAssets(game);
    }
    game.setHasMissingAssets(hasMissingAssets);
    game.setIssueTypes(validationStates.stream().map(ValidationState::getCode).collect(Collectors.toList()));

    if (validationStates.isEmpty()) {
      validationStates.add(ValidationStateFactory.empty());
    }
    game.setUnusedAssets(gameValidationService.getUnusedAssets(game));
    game.setValidationState(validationStates.get(0)); //Note: .getFirst() will not return an empty value, so don't use it here.

    GameScoreValidation scoreValidation = gameValidationService.validateHighscoreStatus(game, gameDetailsInfo.gameDetails, gameDetailsInfo.tableDetails, frontendService.getFrontendType(), serverSettings);
    game.setValidScoreConfiguration(scoreValidation.isValidScoreConfiguration());
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (PreferenceNames.SERVER_SETTINGS.equals(propertyName)) {
      serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    }
  }

  //---------- Game Lifecycle Listener ---------------------

  @Override
  public void gameCreated(int gameId) {
    if (createdEventsToSkip.contains(gameId)) {
      //fired by this service for a game that has just been built
      return;
    }
    //loads the game, a fully loaded emulator cache would not contain it otherwise
    invalidate(gameId);
  }

  @Override
  public void gameUpdated(int gameId) {
    invalidate(gameId);
  }

  @Override
  public void gameDeleted(int gameId) {
    trackInvalidation(gameId);
    for (GameEmulatorCache cache : allGamesByEmulatorId.values()) {
      cache.delete(gameId);
    }
  }

  //---------- GameDataChange Listener ---------------------

  @Override
  public void gameDataChanged(@NonNull GameDataChangedEvent changedEvent) {
    evict(changedEvent.getGameId());
  }

  /**
   * Only cached games are invalidated, a game that is not cached is built fresh on the next read anyway.
   * This also keeps the listener from triggering a full fetch. All emulators are covered, not only VPX.
   */
  @Override
  public void gameAssetChanged(@NonNull GameAssetChangedEvent changedEvent) {
    evict(changedEvent.getGameId());

    switch (changedEvent.getAssetType()) {
      case ROM:
      case ALT_COLOR:
      case PUP_PACK:
      case ALT_SOUND: {
        Object asset = changedEvent.getAsset();
        if (asset instanceof String) {
          String rom = String.valueOf(asset);
          for (Game game : getCachedGames()) {
            if (game.getId() != changedEvent.getGameId() && matchesRom(game, rom)) {
              evict(game.getId());
            }
          }
        }
        return;
      }
      case INI:
      case POV:
      case RES:
      case DIRECTB2S: {
        Object asset = changedEvent.getAsset();
        if (asset instanceof String) {
          String filename = String.valueOf(asset);
          // a backglass version "Table (2).directb2s" belongs to the table "Table"
          String fileAssetBaseName = de.mephisto.vpin.restclient.util.FileUtils.baseUniqueFile(FilenameUtils.getName(filename));
          for (Game game : getCachedGames()) {
            String gameBaseName = FilenameUtils.getBaseName(game.getGameFileName());
            if (game.getId() != changedEvent.getGameId() && StringUtils.equalsIgnoreCase(gameBaseName, fileAssetBaseName)) {
              evict(game.getId());
            }
          }
        }
        break;
      }
      default: {
//        LOG.warn("Unhandled asset change event found: {}", changedEvent.getAsset());
      }
    }
  }
  //---------- Competition Change Listener ---------------------

  @Override
  public void competitionStarted(@NonNull Competition competition) {
    evict(competition.getGameId());
  }

  @Override
  public void competitionCreated(@NonNull Competition competition) {
    evict(competition.getGameId());
  }

  @Override
  public void competitionChanged(@NonNull Competition competition) {
    evict(competition.getGameId());
  }

  @Override
  public void competitionFinished(@NonNull Competition competition, @Nullable Player winner, @NonNull ScoreSummary scoreSummary) {
    evict(competition.getGameId());
  }

  @Override
  public void competitionDeleted(@NonNull Competition competition) {
    evict(competition.getGameId());
  }

  //---------- Highscore Change Listener ---------------------

  @Override
  public void highscoreChanged(@NonNull HighscoreChangeEvent event) {
    onHighscoreChanged(event.getGame().getId());
  }

  @Override
  public void highscoreUpdated(@NonNull Game game, @NonNull Highscore highscore) {
    onHighscoreChanged(game.getId());
  }

  private void onHighscoreChanged(int gameId) {
    if (gamesInBuild.contains(gameId)) {
      //fired by the forced score scan of the build itself, which reads the new highscore anyway
      return;
    }
    evict(gameId);
  }

  //---------- Emulator Change Listener ---------------------

  @Override
  public void emulatorChanged(int emulatorId) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator != null) {
      VPinMameRomAliasService.clearCache(List.of(emulator));
    }
    clearCacheForEmulator(emulatorId);
  }

  /**
   * Sets the name of the installed PUP pack, or null when none is installed, even if the script references one.
   */
  private void resolvePupPackName(@NonNull Game game) {
    PupPack pupPack = pupPacksService.getPupPackCached(game);
    game.setPupPackName(pupPack != null ? pupPack.getName() : null);
  }

  /**
   * The PUP pack scan runs in the background, so games cached before it finished are resolved again.
   */
  private void refreshPupPackNames() {
    for (Game game : getCachedGames()) {
      resolvePupPackName(game);
      game.setUnusedAssets(gameValidationService.getUnusedAssets(game));
    }
  }

  //---------- InitializingBean----------------------------------

  @Override
  public void afterPropertiesSet() throws Exception {
    VPinMameRomAliasService.setGameCachingService(this);
    pupPacksService.addRefreshListener(this::refreshPupPackNames);

    serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);

    preferencesService.addChangeListener(this);
    gameLifecycleService.addGameLifecycleListener(this);
    gameLifecycleService.addGameDataChangedListener(this);
    competitionLifecycleService.addCompetitionChangeListener(this);
    emulatorService.addEmulatorChangeListener(this);
    highscoreService.addHighscoreChangeListener(this);
  }

  private record LoadResult(GameEmulatorCache cache, Set<Integer> invalidatedDuringFetch) {
  }

  /**
   * A full fetch that is running right now.
   */
  private static class FetchTracker {
    private final int emulatorId;
    private final Set<Integer> invalidatedGameIds = ConcurrentHashMap.newKeySet();
    private volatile boolean cleared = false;

    private FetchTracker(int emulatorId) {
      this.emulatorId = emulatorId;
    }
  }

  static class GameDetailsInfo {
    private final Game game;
    private final GameDetails gameDetails;
    private final TableDetails tableDetails;
    private final boolean newGame;

    public GameDetailsInfo(Game game, GameDetails gameDetails, TableDetails tableDetails, boolean newGame) {
      this.game = game;
      this.gameDetails = gameDetails;
      this.tableDetails = tableDetails;
      this.newGame = newGame;
    }
  }
}
