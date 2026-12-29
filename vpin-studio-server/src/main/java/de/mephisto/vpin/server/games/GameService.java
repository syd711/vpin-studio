package de.mephisto.vpin.server.games;

import de.mephisto.vpin.commons.utils.StringSimilarity;
import de.mephisto.vpin.connectors.vps.model.VPSChanges;
import de.mephisto.vpin.connectors.vps.model.VpsDiffTypes;
import de.mephisto.vpin.restclient.games.GamesLoadingProgress;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.GameList;
import de.mephisto.vpin.restclient.games.GameListItem;
import de.mephisto.vpin.restclient.games.GameScoreValidation;
import de.mephisto.vpin.restclient.highscores.HighscoreFiles;
import de.mephisto.vpin.restclient.highscores.logging.HighscoreEventLog;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.highscores.*;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.mame.MameService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VPXService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.*;


@Order(10)
@Service
public class GameService implements InitializingBean, ApplicationListener<ApplicationReadyEvent>, PreferenceChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(GameService.class);

  private static final double MATCHING_THRESHOLD = 0.1;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private GameDetailsRepositoryService gameDetailsRepositoryService;

  @Autowired
  private GameValidationService gameValidationService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private HighscoreBackupService highscoreBackupService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private VPinMameRomAliasService VPinMameRomAliasService;

  @Autowired
  private VpsService vpsService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private ScoreFilter scoreFilter;

  @Autowired
  private PlayerService playerService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private GameCachingService gameCachingService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private MameService mameService;

  private ServerSettings serverSettings;

  /**
   * Public API endpoint to fetch all games
   *
   * @return
   */
  public List<Game> getGames() {
    long start = System.currentTimeMillis();
    List<Game> games = getKnownGames(-1);
    LOG.info("Game details fetch took {}ms.", (System.currentTimeMillis() - start));
    return games;
  }

  public Game getGameByVpsTable(@NonNull String vpsTableId, @Nullable String vpsTableVersionId) {
    List<Game> knownGames = getKnownGames(-1);
    return getGameByVpsTable(knownGames, vpsTableId, vpsTableVersionId);
  }

  public List<Game> getGamesByVpsTableId(@NonNull String vpsTableId, @Nullable String vpsTableVersionId) {
    List<Game> knownGames = getKnownGames(-1);
    return getGamesByVpsTableId(knownGames, vpsTableId, vpsTableVersionId);
  }

  /**
   * Same as {@link #getGamesByVpsTableId(String, String)}, but includes Future Pinball tables.
   */
  public List<Game> getVpxAndFpGamesByVpsTableId(@NonNull String vpsTableId, @Nullable String vpsTableVersionId) {
    List<Game> knownGames = new ArrayList<>(getKnownGames(-1));
    knownGames.addAll(getKnownFpGames(-1));
    return getGamesByVpsTableId(knownGames, vpsTableId, vpsTableVersionId);
  }

  public List<Game> getGamesByVpsTableId(@NonNull List<Game> knownGames, @NonNull String vpsTableId, @Nullable String vpsTableVersionId) {
    List<Game> matches = new ArrayList<>();
    for (Game game : knownGames) {
      if (!StringUtils.isEmpty(game.getExtTableId()) && game.getExtTableId().equals(vpsTableId)) {
        if (vpsTableVersionId == null) {
          matches.add(game);
          continue;
        }

        if (!StringUtils.isEmpty(game.getExtTableVersionId()) && game.getExtTableVersionId().equals(vpsTableVersionId)) {
          matches.add(game);
          continue;
        }
      }
    }
    return matches;
  }

  public Game getGameByVpsTable(@NonNull List<Game> knownGames, @NonNull String vpsTableId, @Nullable String vpsTableVersionId) {
    Game hit = null;
    for (Game game : knownGames) {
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

  /**
   * Pre-reload triggered before an actual manual table reload (server service cache reset)
   */
  public boolean reload() {
    vpxService.clearCache();
    emulatorService.reloadEmulators();
    List<GameEmulator> emulators = emulatorService.getValidGameEmulators();
    VPinMameRomAliasService.clearCache(emulators);
    //cleared once the emulators and aliases are reloaded, so no read in between can cache games with the old ones
    gameCachingService.clearCache();
    getKnownGames(-1);
    return true;
  }

  /**
   * Should only be triggered manually. Only the games of the given emulator are reloaded.
   */
  public boolean reloadEmulator(int emulatorId) {
    emulatorService.reloadEmulators();
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator != null) {
      VPinMameRomAliasService.clearCache(List.of(emulator));
    }
    gameCachingService.clearCacheForEmulator(emulatorId);
    getKnownGames(emulatorId);
    return true;
  }

  /**
   * Pre-reload triggered before an actual manual table reload (server service cache reset)
   */
  public Game reload(int gameId) {
    return gameCachingService.invalidate(gameId);
  }

  @SuppressWarnings("unused")
  public List<Integer> getUnknownGames() {
    List<Integer> gameIds = new ArrayList<>(getGameIds());
    List<Integer> filtered = new ArrayList<>();
    for (Integer id : gameIds) {
      GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(id);
      if (gameDetails == null) {
        filtered.add(id);
      }
    }
    return filtered;
  }

  @SuppressWarnings("unused")
  public List<Game> getKnownGames(int emulatorId) {
    return gameCachingService.getKnownGames(emulatorId);
  }

  public GamesLoadingProgress getLoadingProgress() {
    return gameCachingService.getLoadingProgress();
  }

  /**
   * The games of all emulators, unlike {@link #getGames()} which only returns VPX tables.
   */
  public List<Game> getAllKnownGames() {
    return gameCachingService.getAllKnownGames();
  }

  @SuppressWarnings("unused")
  public List<Game> getKnownFpGames(int emulatorId) {
    return gameCachingService.getKnownFpGames(emulatorId);
  }

  public List<Game> getGamesByRom(int emulatorId, @NonNull String rom) {
    return gameCachingService.getGamesByRom(emulatorId, rom);
  }

  public List<Game> getGamesByEmulator(int emulatorId) {
    return frontendService.getGamesByEmulator(emulatorId);
  }

  public boolean resetGame(int gameId, long score) {
    Game game = this.getGame(gameId);
    if (game == null) {
      return false;
    }


    if (highscoreBackupService.backup(game) != null) {
      return highscoreService.resetHighscore(game, score);
    }

    return false;
  }

  public boolean isScoresOnlyResetSupported(int gameId) {
    Game game = this.getGame(gameId);
    return game != null && highscoreService.isScoresOnlyResetSupported(game);
  }

  /**
   * Resets the scores of an nvram based game, but keeps the settings of the ROM.
   */
  public boolean resetScoresOnly(int gameId) {
    Game game = this.getGame(gameId);
    if (game == null || !highscoreService.isScoresOnlyResetSupported(game)) {
      return false;
    }
    if (SystemService.isPinballEmulatorRunning()) {
      LOG.warn("Skipped score reset of {}, the emulator would overwrite the nvram file on exit.", game.getGameDisplayName());
      return false;
    }
    return highscoreBackupService.backup(game) != null && highscoreService.resetScoresOnly(game);
  }

  public List<Integer> getGameIds() {
    return this.frontendService.getGameIds();
  }

  @Nullable
  public Game getGame(int id) {
    return gameCachingService.getGame(id);
  }

  public List<Game> getGames(List<Integer> ids) {
    List<Game> result = new ArrayList<>();
    for (Integer id : ids) {
      Game game = gameCachingService.getGame(id);
      if (game != null) {
        result.add(game);
      }
    }
    return result;
  }

  /**
   * Returns the current highscore for the given game
   */
  @Nullable
  public ScoreSummary getScores(int gameId) {
    long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    Game game = getGame(gameId);
    if (game != null) {
      return highscoreService.getScoreSummary(serverId, game);
    }
    return null;
  }


  /**
   * Returns a complete list of highscore versions
   */
  public ScoreList getScoreHistory(int gameId) {
    Game game = getGame(gameId);
    return highscoreService.getScoreHistory(game);
  }

  public ScoreSummary getRecentHighscores(int count) {
    return getRecentHighscores(count, -1);
  }

  public ScoreSummary getRecentHighscores(int count, int gameId) {
    long start = System.currentTimeMillis();
    List<Score> scores = new ArrayList<>();
    ScoreSummary summary = new ScoreSummary(scores, null, null);

    boolean filterEnabled = (boolean) preferencesService.getPreferenceValue(PreferenceNames.HIGHSCORE_FILTER_ENABLED, false);
    List<Player> buildInPlayers = playerService.getBuildInPlayers();
    List<Score> allHighscoreVersions = new ArrayList<>();

    if (!filterEnabled || buildInPlayers.isEmpty()) {
      allHighscoreVersions.addAll(highscoreService.getAllHighscoreVersions(null));
    }
    else {

      for (Player buildInPlayer : buildInPlayers) {
        if (!StringUtils.isEmpty(buildInPlayer.getInitials())) {
          allHighscoreVersions.addAll(highscoreService.getAllHighscoreVersions(buildInPlayer.getInitials()));
        }
      }
      allHighscoreVersions.sort(Comparator.comparing(Score::getCreatedAt, Comparator.nullsFirst(Comparator.naturalOrder())).reversed());
    }

    //check if the actual game still exists
    for (Score version : allHighscoreVersions) {
      //filter by game
      if (gameId > 0 && version.getGameId() != gameId) {
        continue;
      }

      if (scoreFilter.isScoreFiltered(version)) {
        continue;
      }

      Game rawGame = frontendService.getOriginalGame(version.getGameId());
      if (rawGame != null && !scores.contains(version)) {
        scores.add(version);
      }

      if (count > 0 && scores.size() == count) {
        return summary;
      }
    }

    long duration = System.currentTimeMillis() - start;
    LOG.info("Recent score fetch took {}ms.", duration);
    return summary;
  }

  @Nullable
  public Game scanGame(int gameId, boolean forceScan) {
    return gameCachingService.scanGame(gameId, forceScan);
  }

  @Nullable
  public HighscoreMetadata scanScore(int gameId, EventOrigin eventOrigin) {
    Game game = getGame(gameId);
    if (game != null) {
      return highscoreService.scanScore(game, eventOrigin);
    }
    return null;
  }

  public Game getGameByBaseFilename(int emuId, String baseFilename) {
    Game game = this.frontendService.getGameByBaseFilename(emuId, baseFilename);
    if (game != null) {
      //this will ensure that a scanned table is fetched
      game = this.getGame(game.getId());
    }
    return game;
  }

  public Game getGameByFilename(int emuId, String filename) {
    Game game = this.frontendService.getGameByFilename(emuId, filename);
    if (game != null) {
      //this will ensure that a scanned table is fetched
      game = this.getGame(game.getId());
    }
    return game;
  }

  public Game getGameByName(int emuId, String name) {
    Game game = this.frontendService.getGameByName(emuId, name);
    if (game != null) {
      //this will ensure that a scanned table is fetched
      game = this.getGame(game.getId());
    }
    return game;
  }

  public Game getGameByDirectB2S(int emuId, String filename) {
    String basefileName = de.mephisto.vpin.restclient.util.FileUtils.baseUniqueFile(filename);
    Game game = getGameByBaseFilename(emuId, basefileName);
    if (game == null) {
      // VPX 10.8.1: backglass named after the folder of the table
      GameEmulator emulator = emulatorService.getGameEmulator(emuId);
      if (emulator != null && emulator.isVpxEmulator()) {
        List<String> gameFileNames = BackglassNamingHelper.findGameFileNames(emulator.getGamesDirectory(), basefileName, emulator.getGameExtensions());
        if (gameFileNames.size() == 1) {
          game = getGameByFilename(emuId, gameFileNames.getFirst());
        }
      }
    }
    return game;
  }

  public File getWheelImage(@NonNull Game game) {
    return frontendService.getWheelImage(game);
  }

  @Nullable
  public File getNotificationIcon(@NonNull Game game) {
    return frontendService.getNotificationIcon(game);
  }

  public GameList getImportableTables(int emuId) {
    GameEmulator emulator = emulatorService.getGameEmulator(emuId);
    if (emulator == null) {
      LOG.warn("No emulator found for id {}", emuId);
      return new GameList();
    }

    GameList list = new GameList();
    File gamesFolder = emulator.getGamesFolder();
    if (gamesFolder == null || !gamesFolder.isDirectory()) {
      return list;
    }

    List<File> files = new ArrayList<>();
    if (emulator.isVpxEmulator()) {
      files.addAll(FileUtils.listFiles(gamesFolder, new String[]{"vpx"}, true));
      files.addAll(FileUtils.listFiles(gamesFolder, new String[]{"vpt"}, true));
    }
    else if (emulator.isFpEmulator()) {
      files.addAll(FileUtils.listFiles(gamesFolder, new String[]{"fpt"}, true));
    }
    else if (!emulator.getGameExtensions().isEmpty()) {
      files.addAll(FileUtils.listFiles(gamesFolder, emulator.getGameExtensions().toArray(new String[0]), true));
    }

    List<Game> games = frontendService.getGamesByEmulator(emulator.getId());
    List<String> emulatorGameFileNames = games.stream().map(Game::getGameFileName).toList();
    for (File file : files) {
      String gameFileName = emulator.getGameFileName(file);
      if (emulator.isVpxEmulator() && isInVpxCompanionFolder(gameFileName)) {
        continue;
      }
      if (!emulatorGameFileNames.contains(gameFileName)) {
        GameListItem item = new GameListItem();
        item.setName(file.getName());
        item.setFileName(file.getAbsolutePath());
        item.setGameFileName(gameFileName);
        item.setFileSize(file.length());
        item.setEmuId(emulator.getId());

        File folder = file.getParentFile();
        if (folder != null && !folder.getAbsoluteFile().equals(gamesFolder.getAbsoluteFile())) {
          item.setFolder(emulator.getGameFileName(folder));
          item.setPerTableLayout(emulator.isVpxEmulator() && FolderLookupService.isPerTableFolder(folder, gamesFolder));
        }

        item.setMediaCount(frontendService.getImportableMedias(emulator, file).values().stream().mapToInt(List::size).sum());

        if (emulator.isMameEmulator()) {
          String fullName = mameService.resolveMAMENameFor(FilenameUtils.getBaseName(file.getName()));
          item.setName(fullName);
        }

        list.getItems().add(item);
      }
    }
    Collections.sort(list.getItems(), Comparator.comparing(o -> o.getName().toLowerCase()));
    return list;
  }

  /**
   * The folders VPX 10.8.1 and its plugins use next to a table, see VPX-10.8.1-FileLayout.md. Table files found in
   * them (e.g. a backup copy in the cache) are no tables of their own.
   */
  private static final Set<String> VPX_COMPANION_FOLDERS = Set.of("altsound", "cache", "medias", "music", FolderLookupService.PINMAME_FOLDER,
      "pupvideos", "scripts", "serum", "user", "vni");

  /**
   * @param gameFileName the path of a table file relative to the games folder
   */
  static boolean isInVpxCompanionFolder(@NonNull String gameFileName) {
    String[] segments = gameFileName.replace('\\', '/').split("/");
    // the first segment can't be a companion folder, it would belong to a table on the root level of the games folder
    // that has no folder of its own; the last segment is the file name
    for (int i = 1; i < segments.length - 1; i++) {
      if (VPX_COMPANION_FOLDERS.contains(segments[i].toLowerCase())) {
        return true;
      }
    }
    return false;
  }

  public Game getGameByTableAndEmuParameter(@NonNull String table, @Nullable String emuDirOrName) {
    File tableFile = new File(table.trim());

    // derive the emulator from the name or folder
    List<GameEmulator> matchingEmulators = new ArrayList<>();
    if (!StringUtils.isEmpty(emuDirOrName)) {
      for (GameEmulator emu : emulatorService.getValidGameEmulators()) {
        if (!emu.isEnabled()) {
          continue;
        }

        if (emu.getInstallationFolder().getAbsolutePath().equalsIgnoreCase(emuDirOrName)) {
          matchingEmulators.add(emu);
          continue;
        }

        if (emu.getName() != null && emu.getName().equalsIgnoreCase(emuDirOrName)) {
          matchingEmulators.add(emu);
        }
      }
    }

    if (!StringUtils.isEmpty(emuDirOrName) && matchingEmulators.isEmpty()) {
      LOG.warn("No matching emulator found for installation parameter \"{}\"", emuDirOrName);
    }

    if (matchingEmulators.isEmpty()) {
      // derive the emulator from the table folder
      for (GameEmulator emu : emulatorService.getValidGameEmulators()) {
        if (!emu.isEnabled()) {
          continue;
        }

        if (Strings.CI.startsWith(tableFile.getAbsolutePath(), emu.getGamesDirectory())) {
          matchingEmulators.add(emu);
          break;
        }
      }
    }

    Game game = null;
    int emuId = -1;
    for (GameEmulator matchingEmulator : matchingEmulators) {
      emuId = matchingEmulator.getId();
      game = getGameByFilename(emuId, tableFile.getName());
      if (game == null && tableFile.getParentFile() != null) {
        LOG.warn("No game found with name \"{}\" for emulator with id \"{}\" and games folder \"{}\"", table, emuId, matchingEmulator.getGamesDirectory());
        game = getGameByFilename(emuId, de.mephisto.vpin.restclient.util.FileUtils.joinGameFileName(tableFile.getParentFile().getName(), tableFile.getName()));
      }

      if (game != null) {
        break;
      }
    }


    LOG.info("Resource Game Event Handler resolved \"{}\" for table name \"{}\" from emulator {}", game, table, emuId);
    return game;
  }

  public List<ValidationState> validate(Game game) {
    return gameValidationService.validate(game, false);
  }

  public synchronized Game save(Game game) throws Exception {
    GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(game.getId());

    gameDetails.setTemplateId(game.getHighscoreCardTemplateId());
    gameDetails.setInstructionCardTemplateId(game.getInstructionCardTemplateId());
    gameDetails.setWheelTemplateId(game.getWheelTemplateId());

    gameDetails.setIgnoreUpdates(game.isIgnoreUpdates());
    gameDetails.setNotes(game.getComment());
    gameDetails.setCardsDisabled(game.isCardDisabled());
    gameDetails.setBackglassRandomized(game.isBackglassRandomized());
    gameDetails.setFpPinEvent(game.getFpPinEvent());
    gameDetails.setFpDmdExt(game.getFpDmdExt());
    gameDetails.setLcdTable(game.isLcdTable());
    gameDetails.setIgnoredValidations(ValidationState.toIdString(game.getIgnoredValidations()));
    if (game.getVpsUpdates() != null) {
      VPSChanges vpsUpdates = game.getVpsUpdates();
      String json = vpsUpdates.toJson();
      gameDetails.setUpdates(json);
    }
    gameDetailsRepositoryService.saveAndFlush(gameDetails);
    LOG.info("Saved \"{}\"/ID: {}", game.getGameDisplayName(), game.getId());
    gameLifecycleService.notifyGameUpdated(game.getId());
    return getGame(game.getId());
  }

  public synchronized void saveEventLog(HighscoreEventLog log) {
    try {
      GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(log.getGameId());
      if (gameDetails == null) {
        LOG.warn("Skipped saving event log, no game details found for game id {}", log.getGameId());
        return;
      }
      gameDetails.setEventLog(log.toJson());
      gameDetailsRepositoryService.saveAndFlush(gameDetails);
      gameLifecycleService.notifyGameUpdated(log.getGameId());
      LOG.info("Saved event log for {}", log.getGameId());
    }
    catch (Exception e) {
      LOG.error("Failed to save event log: {}", e.getMessage(), e);
    }
  }

  public boolean vpsLink(int gameId, String extTableId, String extTableVersionId) {
    GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(gameId);
    if (StringUtils.isEmpty(extTableId)) {
      //before the reset is saved, otherwise a concurrent build of the game could link it again
      resetTableInfoVpsId(gameId, gameDetails);
    }
    gameDetails.setExtTableId(extTableId);
    gameDetails.setExtTableVersionId(extTableVersionId);
    // the choice of the user, also a reset link, is not replaced by the automatic match of the Standalone mode
    gameDetails.setVpsAutoMatched(true);
    gameDetailsRepositoryService.saveAndFlush(gameDetails);
    LOG.info("Linked game {} to {}/{}", gameId, extTableId, extTableVersionId);
    // update the table in the frontend
    frontendService.vpsLink(gameId, extTableId, extTableVersionId);

    gameLifecycleService.notifyGameUpdated(gameId);
    return true;
  }

  /**
   * Tables are linked by the VPS id of their information file (in Standalone mode see {@link GameCachingService}, for
   * uploads see {@link GameMediaService#completePerTableInstallation(Game)}), so it has to be removed with the link.
   * An id that was never linked is kept, in Standalone mode only if it is unknown to the VPS database.
   */
  private void resetTableInfoVpsId(int gameId, @NonNull GameDetails gameDetails) {
    String infoVpsId = frontendService.getTableInfoVpsId(gameId);
    if (StringUtils.isEmpty(infoVpsId)) {
      return;
    }
    if (!StringUtils.isEmpty(gameDetails.getExtTableId())
        || (frontendService.getFrontendType() == FrontendType.Standalone && vpsService.getTableById(infoVpsId) != null)) {
      frontendService.removeTableInfoVpsId(gameId);
    }
  }

  public boolean fixVersion(int gameId, String version, boolean overwrite) {
    GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(gameId);
    if (overwrite || StringUtils.isEmpty(gameDetails.getTableVersion())) {
      gameDetails.setTableVersion(version);
      gameDetailsRepositoryService.saveAndFlush(gameDetails);
      LOG.info("Version saved for {} to {}", gameId, version);
      gameLifecycleService.notifyGameUpdated(gameId);
      return true;
    }
    return false;
  }

  public void resetUpdate(int gameId, VpsDiffTypes diffType) {
    try {
      GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(gameId);
      String updates = gameDetails.getUpdates();
      if (updates != null) {
        List<String> existingUpdates = new ArrayList<>(Arrays.asList(updates.split(",")));
        existingUpdates.remove(diffType.name());
        updates = String.join(",", existingUpdates);
        gameDetails.setUpdates(updates);
        gameDetailsRepositoryService.saveAndFlush(gameDetails);
        gameLifecycleService.notifyGameUpdated(gameId);
        LOG.info("Resetted updates for {} and removed \"{}\", new update list: \"{}\"", gameId, diffType, updates.trim());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to reset update flag for {}: {}", gameId, e.getMessage(), e);
    }
  }

  public void resetUpdate(String rom, VpsDiffTypes diffType) {
    try {
      if (!StringUtils.isEmpty(rom)) {
        List<GameDetails> byRomName = gameDetailsRepositoryService.findByRomName(rom);
        for (GameDetails gameDetails : byRomName) {
          String updates = gameDetails.getUpdates();
          if (updates != null) {
            List<String> existingUpdates = new ArrayList<>(Arrays.asList(updates.split(",")));
            existingUpdates.remove(diffType.name());
            updates = String.join(",", existingUpdates);
            gameDetails.setUpdates(updates);
            gameDetailsRepositoryService.saveAndFlush(gameDetails);
            LOG.info("Resetted updates for {} and removed \"{}\", new update list: \"{}\"", gameDetails.getPupId(), diffType, updates.trim());
            gameLifecycleService.notifyGameUpdated(gameDetails.getPupId());
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to reset update flag for rom '{}': {}", rom, e.getMessage(), e);
    }
  }

  public File getHighscoreFile(int id) {
    Game game = getGame(id);
    return game != null ? highscoreService.getHighscoreFile(game) : null;
  }

  public HighscoreFiles getHighscoreFiles(int id) {
    Game game = getGame(id);
    if (game.isVpxGame()) {
      return highscoreService.getHighscoreFiles(game);
    }
    return new HighscoreFiles();
  }

  public HighscoreEventLog getEventLog(int id) {
    try {
      Game game = getGame(id);
      GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(game.getId());
      String log = gameDetails.getEventLog();
      if (log != null) {
        return HighscoreEventLog.fromJson(HighscoreEventLog.class, log);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read event log: {}", e.getMessage(), e);
    }
    return null;
  }

  public GameScoreValidation getGameScoreValidation(int id) {
    TableDetails tableDetails = frontendService.getTableDetails(id);
    return getGameScoreValidation(id, tableDetails);
  }

  public GameScoreValidation getGameScoreValidation(int id, TableDetails tableDetails) {
    Game game = getGame(id);
    GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(game.getId());
    return gameValidationService.validateHighscoreStatus(game, gameDetails, tableDetails, frontendService.getFrontendType(), serverSettings);
  }

  public Game findMatch(String term) {
    List<Game> knownGames = getKnownGames(-1);
    double match = 1;
    Game tableMatch = null;
    for (Game knownGame : knownGames) {
      String displayName = knownGame.getGameDisplayName();
      double similarity = StringSimilarity.getSimilarity(displayName, term);
      if (similarity < match) {
        match = similarity;
        tableMatch = knownGame;
      }
    }

    if (tableMatch != null && match <= MATCHING_THRESHOLD) {
      LOG.info("Found matching table '{}' with matching value of '{}' for term '{}'", tableMatch.getGameDisplayName(), match, term);
      return tableMatch;
    }
    if (tableMatch != null) {
      LOG.info("Closed table match '{}' with value '{}' not sufficient for term '{}'", tableMatch.getGameDisplayName(), match, term);
    }
    else {
      LOG.info("No match for term '{}'", term);
    }
    return null;
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (propertyName.equals(PreferenceNames.SERVER_SETTINGS)) {
      serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    }
  }

  public boolean clearMameCaches() {
    VPinMameRomAliasService.clearCache(emulatorService.getVpxGameEmulators());
    List<Game> games = getKnownGames(-1);
    return vPinMameService.clearGamesCache(games);
  }

  public boolean clearMameCacheFor(String rom) {
    return vPinMameService.clearCacheFor(rom);
  }

  public boolean clearAliasCache() {
    List<GameEmulator> gameEmulators = emulatorService.getValidGameEmulators();
    return VPinMameRomAliasService.clearCache(gameEmulators);
  }

  @Override
  public void onApplicationEvent(ApplicationReadyEvent event) {
    initService();
  }

  @Override
  public void afterPropertiesSet() {
    try {
      preferencesService.addChangeListener(this);
      preferenceChanged(PreferenceNames.SERVER_SETTINGS, null, null);
      try {
        highscoreService.setGameService(this);
      }
      catch (Exception e) {
        LOG.error("Error initializing GameService: {}", e.getMessage(), e);
      }
      clearAliasCache();
      LOG.info("{} initialization finished.", this.getClass().getSimpleName());
    }
    catch (Exception e) {
      LOG.error("Failed to initialize GameService: {}", e.getMessage(), e);
    }
  }

  private void initService() {
    try {
      //ALWAYS AVOID CALLING GETKNOWNGAMES DURING THE INITILIZATION PHASE OF THE SERVER
      List<Integer> unknownGames = getUnknownGames();
      if (unknownGames.isEmpty()) {
        List<Game> games = getKnownGames(-1);
        vpsService.update(games);
        clearMameCaches();

        List<GameEmulator> gameEmulators = emulatorService.getValidGameEmulators();
        vPinMameService.clearValidationsCache(gameEmulators);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to initialize GameService: {}", e.getMessage(), e);
    }
  }
}
