package de.mephisto.vpin.server.frontend;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.mephisto.vpin.commons.utils.NirCmd;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.assets.TableAssetsAdapter;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.*;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.tagging.TaggingUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.competitions.CompetitionIdFactory;
import de.mephisto.vpin.server.fp.FuturePinballService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.playlists.Playlist;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.VPXService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.apache.commons.collections4.ListUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public abstract class BaseConnector implements FrontendConnector {
  private final static Logger LOG = LoggerFactory.getLogger(BaseConnector.class);

  @Autowired
  private VPXService vpxService;

  @Autowired
  private FuturePinballService futurePinballService;

  @Autowired
  protected GameEntryRepository gameEntryRepository;

  @Autowired
  protected PreferencesService preferencesService;

  @Autowired
  protected SystemService systemService;

  /**
   * the loaded and cached emulators
   */
  protected Map<Integer, GameEmulator> emulators = new HashMap<>();
  /**
   * Map by emulator of GameEntry
   */
  protected Map<Integer, List<GameEntry>> gamesByEmu = new HashMap<>();
  /**
   * Map id <-> GameEntry
   */
  private final Map<Integer, GameEntry> mapFilenames = new HashMap<>();

  /**
   * set of favorite gameId
   */
  private Set<Integer> gameFavs = new HashSet<>();

  /**
   * A cache of Playlists indexed by their id
   */
  private final Map<Integer, Playlist> playlists = new HashMap<>();

  /**
   * map between gameId and stat
   */
  private Map<Integer, TableAlxEntry> gameStats = new HashMap<>();

  private MediaAccessStrategy mediaAccessStrategy;

  private TableAssetsAdapter tableAssetsAdapter;


  /**
   * reload all each time it is called, ie once at server startup
   */
  @Override
  public void reloadCache() {
    this.emulators.clear();
    this.gamesByEmu.clear();
    this.mapFilenames.clear();
    this.playlists.clear();
    this.gameFavs.clear();

    // load all existing entries from database
    List<GameEntry> entries = gameEntryRepository.findAll();

    List<GameEmulator> loaded = loadEmulators();
    for (GameEmulator emu : loaded) {
      cacheEmulator(emu, entries);
    }

    // remaining entries in the List are orphaned, delete them
    entries.stream().filter(this::isOrphaned).forEach(e -> gameEntryRepository.delete(e));

    // force initialisation of cache for statistics
    getAlxData();

    reloadPlaylists();

    // load and cache favorites
    gameFavs = loadFavorites();
  }

  protected void reloadPlaylists() {
    // load and cache playlists
    playlists.clear();
    List<Playlist> loadedPlaylists = loadPlayLists();
    if (loadedPlaylists != null) {
      for (Playlist playlist : loadedPlaylists) {
        playlists.put(playlist.getId(), playlist);
        // get color if set
        JsonObject playlistConf = getPlaylistConf(playlist);
        if (playlistConf.has("menuColor")) {
          JsonElement menuColor = playlistConf.get("menuColor");
          if (!menuColor.isJsonNull()) {
            playlist.setMenuColor(menuColor.getAsInt());
          }
        }
      }
    }
  }

  /**
   * Caches the emulator and its games.
   *
   * @param entries the existing entries, those of the games of the emulator are removed from the list
   */
  private void cacheEmulator(GameEmulator emu, List<GameEntry> entries) {
    emulators.put(emu.getId(), emu);

    List<String> filenames = loadGames(emu);

    List<GameEntry> games = new ArrayList<>(filenames.size());
    for (String filename : filenames) {
      GameEntry e = popGameEntry(entries, emu.getId(), filename);
      games.add(e);
      mapFilenames.put(e.getId(), e);
    }
    gamesByEmu.put(emu.getId(), games);

    LOG.info("Parsed games for emulator {}, {}: {} games", emu.getId(), emu.getName(), filenames.size());
  }

  /**
   * Updates the cache for a single new or changed emulator, the others are not touched.
   */
  protected void updateCachedEmulator(GameEmulator emu) {
    mapFilenames.values().removeIf(e -> e.getEmuId() == emu.getId());
    List<GameEntry> entries = getStoredEntries(emu.getId());
    cacheEmulator(emu, entries);
    // the remaining ones are orphaned
    gameEntryRepository.deleteAll(entries.stream().filter(this::isOrphaned).toList());
  }

  /**
   * @param entry the entry of a game that has not been found
   * @return false to keep it, for connectors that store data with their entries
   */
  protected boolean isOrphaned(@NonNull GameEntry entry) {
    return true;
  }

  protected void removeCachedEmulator(int emulatorId) {
    emulators.remove(emulatorId);
    gamesByEmu.remove(emulatorId);
    mapFilenames.values().removeIf(e -> e.getEmuId() == emulatorId);
    gameEntryRepository.deleteAll(getStoredEntries(emulatorId));
  }

  private List<GameEntry> getStoredEntries(int emulatorId) {
    return gameEntryRepository.findAll().stream().filter(e -> e.getEmuId() == emulatorId).collect(Collectors.toCollection(ArrayList::new));
  }

  private GameEntry popGameEntry(List<GameEntry> entries, int emuId, String filename) {
    GameEntry entry = entries.stream()
        .filter(e -> e.getEmuId() == emuId && Strings.CI.equals(e.getFilename(), filename))
        .findFirst().orElse(null);

    // new discovered entry, create id
    if (entry == null) {
      int id = filenameToId(emuId, filename);
      entry = new GameEntry(emuId, filename, id);
      gameEntryRepository.save(entry);
    }
    else {
      entries.remove(entry);
    }
    return entry;
  }

  private int filenameToId(int emuId, String filename) {
    return (emuId + "@" + filename).hashCode() & Integer.MAX_VALUE;
  }

  protected GameEntry findEntryFromFilename(int emuId, String filename) {
    for (Map.Entry<Integer, GameEntry> entry : mapFilenames.entrySet()) {
      GameEntry e = entry.getValue();
      if (e.getEmuId() == emuId && Strings.CI.equals(e.getFilename(), filename)) {
        return e;
      }
    }
    return null;
  }

  protected int findIdFromFilename(int emuId, String filename) {
    GameEntry entry = findEntryFromFilename(emuId, filename);
    return entry != null ? entry.getId() : -1;
  }


  /**
   * To be implemented by parent, to load a list of Emulators
   */
  protected abstract List<GameEmulator> loadEmulators();

  /**
   * To be implemented by parent, to list games for an Emulators
   */
  protected abstract List<String> loadGames(GameEmulator emu);

  /**
   * Get from the connector a game from DB
   */
  protected abstract TableDetails getGameFromDb(int emuId, String filename);

  /**
   * For connectors that store data with the entry of the game.
   */
  protected TableDetails getGameFromDb(@NonNull GameEntry entry) {
    return getGameFromDb(entry.getEmuId(), entry.getFilename());
  }

  protected void updateGameInDb(@NonNull GameEntry entry, TableDetails details) {
    updateGameInDb(entry.getEmuId(), entry.getFilename(), details);
  }

  /**
   * Notify the connector a game has been updated and the change should be reflected in DB
   */
  protected abstract void updateGameInDb(int emuId, String filename, TableDetails details);

  /**
   * To be implemented to drop the database
   */
  protected abstract void dropGameFromDb(int emuId, String filename);

  /**
   * To be implemented to persist modification in database
   */
  protected abstract void commitDb(GameEmulator emu);

  //-------------------------------------------------

  @Override
  public final List<GameEmulator> getEmulators() {
    return new ArrayList<>(emulators.values());
  }

  @Override
  public GameEmulator getEmulator(int emulatorId) {
    return emulators.get(emulatorId);
  }

  private Game getGame(GameEntry e) {
    if (e == null) {
      return null;
    }

    String filename = e.getFilename();
    GameEmulator emu = emulators.get(e.getEmuId());

    TableDetails details = getGameFromDb(e);
    String gameName = FilenameUtils.getBaseName(filename);

    Game game = new Game();
    game.setEmulatorId(e.getEmuId());
    game.setId(e.getId());
    game.setGameName(details != null ? details.getGameName() : gameName);
    game.setGameFileName(details != null ? details.getGameFileName() : filename);
    game.setGameDisplayName(details != null ? details.getGameDisplayName() : gameName);
    game.setGameStatus(details != null ? details.getStatus() : 1);
    game.setDisabled(details != null && details.getStatus() == 0);
    game.setVersion(details != null ? details.getGameVersion() : null);
    game.setRating(details != null && details.getGameRating() != null ? details.getGameRating() : 0);
    game.setRom(details != null && details.getRomName() != null ? details.getRomName() : null);
    if (emu.isZenEmulator()) {
      game.setRom(game.getGameDisplayName());
    }

    game.setTags(TaggingUtil.getTags(details != null ? details.getTags() : null));
    game.setCompetitionTypes(CompetitionIdFactory.getCompetitionTypes(e.getTourneyId()));

    File table = new File(emu.getGamesDirectory(), filename);
    game.setGameFile(table);

    game.setDateAdded(details != null ? details.getDateAdded() : null);
    game.setDateUpdated(details != null ? details.getDateModified() : null);

    TableAlxEntry stat = getGameStat(e.getId());
    if (stat != null) {
      game.setNumberPlayed(stat.getNumberOfPlays());
    }

    return game;
  }

  @NonNull
  @Override
  public List<Game> getGames() {
    List<Game> games = new ArrayList<>();
    for (Integer emuId : emulators.keySet()) {
      List<Game> gamesForEmu = getGamesByEmulator(emuId);
      games.addAll(gamesForEmu);
    }
    return games;
  }

  public GameEntry getGameEntry(int id) {
    return mapFilenames.get(id);
  }

  public String getGameFilename(int id) {
    GameEntry e = mapFilenames.get(id);
    return (e != null ? e.getFilename() : null);
  }

  @Override
  public Game getGame(int id) {
    GameEntry entry = mapFilenames.get(id);
    return getGame(entry);
  }

  @Override
  public Game getGameByFilename(int emuId, String filename) {
    GameEntry entry = findEntryFromFilename(emuId, filename);
    return getGame(entry);
  }

  @NonNull
  @Override
  public List<Game> getGamesByEmulator(int emuId) {
    List<GameEntry> entries = gamesByEmu.get(emuId);
    if (entries != null) {
      return entries.stream().map(e -> getGame(e)).collect(Collectors.toList());
    }
    return new ArrayList<>();
  }

  @NonNull
  @Override
  public List<Game> getGamesByFilename(String filename) {
    String gameFileName = filename.replaceAll("'", "''");
    return getGames().stream().filter(g -> Strings.CI.contains(g.getGameFileName(), gameFileName)).collect(Collectors.toList());
  }

  @NonNull
  @Override
  public List<Integer> getCompetedGamesIds(@NonNull CompetitionType competitionType) {
    //same semantics as the PinUP Popper query: the TourneyID contains the competition type (case-insensitive)
    List<Game> games = getGames();
    List<Integer> result = new ArrayList<>();
    for (Game game : games) {
      TableDetails details = getTableDetails(game.getId());
      if (details != null && Strings.CI.contains(details.getTourneyId(), competitionType.name())) {
        result.add(game.getId());
      }
    }
    return result;
  }

  @Override
  public Game getGameByName(int emuId, String gameName) {
    return getGameEntries(emuId).stream()
        .map(e -> getGame(e))
        .filter(g -> Strings.CI.contains(g.getGameName(), gameName))
        .findFirst().orElse(null);
  }

  @Override
  public Game getGameByDisplayName(int emuId, String gameName) {
    return getGameEntries(emuId).stream()
        .map(e -> getGame(e))
        .filter(g -> Strings.CI.contains(g.getGameDisplayName(), gameName))
        .findFirst().orElse(null);
  }

  @Override
  public int getGameCount(int emuId) {
    return gamesByEmu.get(emuId).size();
  }

  public List<GameEntry> getGameEntries(int emuId) {
    return gamesByEmu.get(emuId);
  }

  @Override
  public List<Integer> getGameIds(int emuId) {
    return getGameEntries(emuId).stream().map(e -> e.getId()).collect(Collectors.toList());
  }

  //------------------------------------------------------------

  @Override
  public TableDetails getTableDetails(int id) {
    GameEntry e = mapFilenames.get(id);
    TableDetails details = e != null ? getGameFromDb(e) : null;
    if (details != null) {
      details.setTourneyId(e.getTourneyId());
    }
    return details;
  }

  @Override
  public TableDetails saveTableDetails(int id, TableDetails tableDetails) {
    GameEntry e = mapFilenames.get(id);
    if (e == null) {
      return tableDetails;
    }

    // detection of file renamed
    if (!Objects.equals(e.getFilename(), tableDetails.getGameFileName())) {
      deleteGame(id, false);

      // update filename, but do not change the id 
      e.setFilename(tableDetails.getGameFileName());
      mapFilenames.put(id, e);
      gamesByEmu.get(tableDetails.getEmulatorId()).add(e);
      // otherwise the table is not found by its new filename after a restart and gets a new id
      gameEntryRepository.save(e);
    }
    if (!Objects.equals(e.getTourneyId(), tableDetails.getTourneyId())) {
      e.setTourneyId(tableDetails.getTourneyId());
      gameEntryRepository.save(e);
    }
    updateGameInDb(e, tableDetails);
    commitDb(emulators.get(tableDetails.getEmulatorId()));

    return getTableDetails(id);
  }

  @Override
  public void vpsLink(int gameId, String extTableId, String extTableVersionId) {
    TableDetails details = getTableDetails(gameId);
    if (details != null) {
      details.setWebGameId(extTableId);
      saveTableDetails(gameId, details);
    }
  }

  //------------------------------------------------------------

  @Override
  public boolean deleteGame(int gameId) {
    return deleteGame(gameId, true);
  }

  private boolean deleteGame(int gameId, boolean commit) {
    GameEntry e = mapFilenames.remove(gameId);
    if (e != null) {
      List<GameEntry> games = getGameEntries(e.getEmuId());
      games.remove(e);

      dropGameFromDb(e.getEmuId(), e.getFilename());
      if (commit) {
        commitDb(emulators.get(e.getEmuId()));
      }
      return true;
    }
    return false;
  }

  @Override
  public void deleteGames(int emuId) {
    List<GameEntry> entries = gamesByEmu.remove(emuId);
    if (entries != null) {
      for (GameEntry entry : entries) {
        mapFilenames.remove(entry.getId());
        dropGameFromDb(emuId, entry.getFilename());
      }
    }
    gamesByEmu.put(emuId, new ArrayList<>());
    commitDb(emulators.get(emuId));
  }

  @Override
  public int importGame(@NonNull TableDetails tableDetails) {
    String gameFileName = tableDetails.getGameFileName();
    int emulatorId = tableDetails.getEmulatorId();

    updateGameInDb(emulatorId, gameFileName, tableDetails);

    int id = filenameToId(emulatorId, gameFileName);
    GameEntry e = new GameEntry(emulatorId, gameFileName, id);
    gameEntryRepository.save(e);

    mapFilenames.put(id, e);
    gamesByEmu.get(emulatorId).add(e);

    // time to persist the file
    commitDb(emulators.get(emulatorId));

    return id;
  }

  //------------------------------------------------------------

  public int getVersion() {
    return -1;
  }

  //---------------------------

  @Override
  public JsonSettings getSettings() {
    return null;
  }

  @Override
  public void saveSettings(@NonNull Map<String, Object> data) {
  }


  @Override
  public void updateTableFileUpdated(int id) {
    //String stmt = "UPDATE Games SET DateFileUpdated=? WHERE GameID=?";
  }

  @Override
  public void setPupPackEnabled(@NonNull Game game, boolean enable) {
  }

  //----------------------------

  protected List<Playlist> loadPlayLists() {
    return null;
  }

  @Override
  public void savePlaylistOrder(PlaylistOrder playlistOrder) {
    //not used
  }

  @Override
  public Playlist savePlaylist(Playlist playlist) {
    if (playlist.getId() < -1) {
      UISettings uiSettings = preferencesService.getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
      if (playlist.getId() == PlaylistRepresentation.PLAYLIST_MOSTPLAYED_ID) {
        uiSettings.setMostPlayedColor(WidgetFactory.hexColor(playlist.getMenuColor()));
      }
      else if (playlist.getId() == PlaylistRepresentation.PLAYLIST_FAVORITE_ID) {
        uiSettings.setLocalFavsColor(WidgetFactory.hexColor(playlist.getMenuColor()));
      }
      else if (playlist.getId() == PlaylistRepresentation.PLAYLIST_GLOBALFAV_ID) {
        uiSettings.setGlobalFavsColor(WidgetFactory.hexColor(playlist.getMenuColor()));
      }
      else if (playlist.getId() == PlaylistRepresentation.PLAYLIST_JUSTADDED_ID) {
        uiSettings.setJustAddedColor(WidgetFactory.hexColor(playlist.getMenuColor()));
      }
      try {
        preferencesService.savePreference(uiSettings);
      }
      catch (Exception e) {
        LOG.error("Failed to save playlist colors: {}", e.getMessage(), e);
      }
    }
    else {
      if (playlist.getId() == -1) {
        // newly created playlist, generate a dummy id and add to memory
        int newid = playlists.isEmpty() ? 1 : Collections.max(playlists.keySet()) + 1;
        playlist.setId(newid);
      }
      // update cache
      playlists.put(playlist.getId(), playlist);

      savePlaylistConf(playlist);
    }
    return playlist;
  }

  @Override
  public boolean deletePlaylist(int playlistId) {
    Playlist playlist = playlists.remove(playlistId);
    if (playlist == null) {
      return false;
    }
    deletePlaylistConf(playlist);
    return true;
  }

  protected void savePlaylistGame(int gameId, Playlist playlist) {

  }

  public Set<Integer> loadFavorites() {
    return new HashSet<>();
  }

  /**
   * For connectors whose favorites are also changed by other programs.
   */
  protected void reloadFavorites() {
    gameFavs = loadFavorites();
  }

  protected void saveFavorite(int gameId, boolean favorite) {
  }

  private Playlist getFavPlaylist(UISettings uiSettings) {
    Playlist favs = new Playlist();
    favs.setId(PlaylistRepresentation.PLAYLIST_FAVORITE_ID);
    favs.setName("Favorites");
    favs.setMediaName("Favorites");
    int intValue = toColorCode(uiSettings.getLocalFavsColor());
    favs.setMenuColor(intValue);
    List<PlaylistGame> favspg = gameFavs.stream().map(id -> toPlaylistGame(id)).collect(Collectors.toList());
    favs.setGames(favspg);
    return favs;
  }

  private int toColorCode(String color) {
    if (color.startsWith("#")) {
      color = color.substring(1);
    }
    return Integer.valueOf(color, 16);
  }

  private Playlist getJustAddedPlaylist(UISettings uiSettings) {
    Playlist pl = new Playlist();
    pl.setId(PlaylistRepresentation.PLAYLIST_JUSTADDED_ID);
    pl.setName("Just Added");
    pl.setMediaName("JustAdded");
    int intValue = toColorCode(uiSettings.getJustAddedColor());
    pl.setMenuColor(intValue);
    pl.setSqlPlayList(true);
    OffsetDateTime dayMinus7 = OffsetDateTime.now().minus(7, ChronoUnit.DAYS);
    List<PlaylistGame> games = getGames().stream().filter(g -> {
      return g.getDateAdded() != null && g.getDateAdded().isAfter(dayMinus7);
    }).map(g -> toPlaylistGame(g.getId())).collect(Collectors.toList());
    pl.setGames(games);
    return pl;
  }

  private Playlist getMostPlayedPlaylist(UISettings uiSettings) {
    Playlist pl = new Playlist();
    pl.setId(PlaylistRepresentation.PLAYLIST_MOSTPLAYED_ID);
    pl.setName("Most Played");
    pl.setMediaName("MostPlayed");
    int intValue = toColorCode(uiSettings.getMostPlayedColor());
    pl.setMenuColor(intValue);
    pl.setSqlPlayList(true);

    // extract stats, sort by number of plays, take first 10 and return PLaylistGames
    Comparator<TableAlxEntry> c = (s1, s2) -> s1.getNumberOfPlays() == s2.getNumberOfPlays() ?
        s2.getTimePlayedSecs() - s1.getTimePlayedSecs() :
        s2.getNumberOfPlays() - s1.getNumberOfPlays();

    List<TableAlxEntry> games = getAlxData().stream().sorted(c).limit(10)
        .toList();

    List<PlaylistGame> plgames = games.stream().map(s -> toPlaylistGame(s.getGameId()))
        .collect(Collectors.toList());

    pl.setGames(plgames);
    return pl;
  }

  @NonNull
  @Override
  public Playlist getPlaylist(int id) {
    UISettings uiSettings = preferencesService.getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    return id == PlaylistRepresentation.PLAYLIST_FAVORITE_ID ? getFavPlaylist(uiSettings) :
        id == PlaylistRepresentation.PLAYLIST_JUSTADDED_ID ? getJustAddedPlaylist(uiSettings) :
            id == PlaylistRepresentation.PLAYLIST_MOSTPLAYED_ID ? getMostPlayedPlaylist(uiSettings) :
                playlists.get(id);
  }

  @NonNull
  @Override
  public Playlist clearPlaylist(int id) {
    Playlist playlist = getPlaylist(id);
    // a copy, the games are removed from the original list
    List<PlaylistGame> games = List.copyOf(playlist.getGames());
    for (PlaylistGame game : games) {
      deleteFromPlaylist(id, game.getId());
    }
    return getPlaylist(id);
  }

  @NonNull
  @Override
  public Playlist getPlaylistTree() {
    Playlist artificialRoot = new Playlist();
    artificialRoot.setId(0);
    artificialRoot.setName("--");
    artificialRoot.setChildren(getPlaylists());
    return artificialRoot;
  }

  @Override
  public List<Playlist> getPlaylists() {
    List<Playlist> result = new ArrayList<>();

    UISettings uiSettings = preferencesService.getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    result.add(getFavPlaylist(uiSettings));
    result.add(getJustAddedPlaylist(uiSettings));
    result.add(getMostPlayedPlaylist(uiSettings));

    for (Map.Entry<Integer, Playlist> playlist : playlists.entrySet()) {
      result.add(playlist.getValue());
    }

    return result;
  }

  protected PlaylistGame toPlaylistGame(int gameId) {
    PlaylistGame pg = new PlaylistGame();
    pg.setId(gameId);

    pg.setFav(gameFavs.contains(gameId));
    TableAlxEntry gamestat = gameStats.get(gameId);
    if (gamestat != null) {
      pg.setPlayed(gamestat.getNumberOfPlays() > 0);
      pg.setGlobalFav(false);
    }
    else {
      pg.setPlayed(false);
    }

    return pg;
  }


  @Override
  public void addToPlaylist(int playlistId, int gameId, int favMode) {
    if (playlistId >= 0) {
      Playlist pl = playlists.get(playlistId);
      if (!pl.containsGame(gameId)) {
        pl.getGames().add(toPlaylistGame(gameId));
      }
      savePlaylistGame(gameId, pl);
    }
    else {
      gameFavs.add(gameId);
      saveFavorite(gameId, true);
    }
  }

  @Override
  public void updatePlaylistGame(int playlistId, int gameId, int favMode) {
    // not used
  }

  @Override
  public void deleteFromPlaylists(int gameId) {
    for (Integer playlistId : playlists.keySet()) {
      deleteFromPlaylist(playlistId, gameId);
    }
  }

  @Override
  public void deleteFromPlaylist(int playlistId, int gameId) {
    if (playlistId >= 0) {
      Playlist pl = playlists.get(playlistId);
      if (pl.removeGame(gameId)) {
        savePlaylistGame(gameId, pl);
      }
    }
    else {
      if (gameFavs.remove(gameId)) {
        saveFavorite(gameId, false);
      }
    }
  }

  private File getPlaylistConfFile() {
    File installFolder = getInstallationFolder();
    return new File(installFolder, "/Databases/playlists.json");
  }

  private JsonObject getPlaylistConf() {
    File playlistConfFile = getPlaylistConfFile();
    if (playlistConfFile != null && playlistConfFile.exists()) {
      try {
        String content = Files.readString(playlistConfFile.toPath(), Charset.forName("UTF-8"));
        JsonElement e = JsonParser.parseString(content);
        if (e.isJsonObject()) {
          return (JsonObject) e;
        }
      }
      catch (IOException ioe) {
        LOG.error("Ignored error, cannot read file {}", playlistConfFile.getAbsolutePath(), ioe);
      }
    }
    return new JsonObject();
  }

  protected JsonObject getPlaylistConf(Playlist playlist) {
    JsonObject conf = getPlaylistConf();
    JsonObject playlistConf = conf.getAsJsonObject(playlist.getName());
    if (playlistConf == null) {
      return new JsonObject();
    }
    return playlistConf;
  }

  protected void savePlaylistConf(Playlist playlist) {
    JsonObject o = getPlaylistConf();
    JsonObject playlistConf = getPlaylistConf(playlist);
    o.add(playlist.getName(), playlistConf);
    playlistConf.addProperty("menuColor", playlist.getMenuColor());
    File playlistConfFile = getPlaylistConfFile();
    if (playlistConfFile != null) {
      try {
        String content = o.toString();
        Files.writeString(playlistConfFile.toPath(), content);
      }
      catch (IOException ioe) {
        LOG.error("Ignored error, cannot write file {}", playlistConfFile.getAbsolutePath(), ioe);
      }
    }
  }

  protected void deletePlaylistConf(Playlist playlist) {
    JsonObject o = getPlaylistConf();
    o.remove(playlist.getName());
    File playlistConfFile = getPlaylistConfFile();
    if (playlistConfFile != null) {
      try {
        String content = o.toString();
        Files.write(playlistConfFile.toPath(), content.getBytes(StandardCharsets.UTF_8));
      }
      catch (IOException ioe) {
        LOG.error("Ignored error, cannot write file {}", playlistConfFile.getAbsolutePath(), ioe);
      }
    }
  }

  //------------------------- STATISTICS --------------

  /**
   * To be implemented by parent to complete load
   */
  protected List<TableAlxEntry> loadStats() {
    return null;
  }

  protected TableAlxEntry getGameStat(int gameId) {
    return gameStats.get(gameId);
  }

  @Override
  public TableAlxEntry getGameStats(int gameId) {
    return getGameStat(gameId);
  }

  @Override
  public boolean isFavorite(int gameId) {
    return gameFavs.contains(gameId);
  }

  @Override
  public OffsetDateTime getStartDate() {
    return null;
  }

  @Override
  public final List<TableAlxEntry> getAlxData() {
    List<TableAlxEntry> stats = loadStats();
    if (stats != null) {
      // refresh cache of stats
      gameStats = new HashMap<>();
      for (TableAlxEntry stat : stats) {
        gameStats.put(stat.getGameId(), stat);
      }
      return stats;
    }
    return Collections.emptyList();
  }

  @Override
  public final List<TableAlxEntry> getAlxData(int gameId) {
    // force reload of stats and update of cache
    List<TableAlxEntry> stats = getAlxData();
    return stats.stream().filter(stat -> stat.getGameId() == gameId).collect(Collectors.toList());
  }

  @Override
  public void transferGameData(int sourceGameId, int targetGameId) {
    Game target = getGame(targetGameId);
    for (Playlist playlist : playlists.values()) {
      if (playlist.containsGame(sourceGameId) && !playlist.containsGame(targetGameId) && target != null && isPlaylistSupported(playlist, target)) {
        addToPlaylist(playlist.getId(), targetGameId, 0);
      }
    }
    //the frontend may have changed them since they have been loaded
    reloadFavorites();
    if (isFavorite(sourceGameId)) {
      addToPlaylist(PlaylistRepresentation.PLAYLIST_FAVORITE_ID, targetGameId, 1);
      deleteFromPlaylist(PlaylistRepresentation.PLAYLIST_FAVORITE_ID, sourceGameId);
    }

    //refreshes the cached statistics
    getAlxData();
    TableAlxEntry source = getGameStat(sourceGameId);
    if (source == null) {
      return;
    }
    TableAlxEntry existing = getGameStat(targetGameId);
    TableAlxEntry stat = new TableAlxEntry();
    stat.setGameId(targetGameId);
    stat.setUniqueId(targetGameId);
    stat.setDisplayName(source.getDisplayName());
    stat.setNumberOfPlays(mergeStat(source.getNumberOfPlays(), existing != null ? existing.getNumberOfPlays() : 0));
    stat.setTimePlayedSecs(mergeStat(source.getTimePlayedSecs(), existing != null ? existing.getTimePlayedSecs() : 0));
    OffsetDateTime lastPlayed = source.getLastPlayed();
    if (existing != null && existing.getLastPlayed() != null && (lastPlayed == null || existing.getLastPlayed().isAfter(lastPlayed))) {
      lastPlayed = existing.getLastPlayed();
    }
    stat.setLastPlayed(lastPlayed);
    if (writeStats(stat)) {
      gameStats.put(targetGameId, stat);
      LOG.info("Transferred the play statistics of game {} to game {}", sourceGameId, targetGameId);
    }
  }

  /**
   * The sum: the target may be an existing entry that has been played already.
   */
  protected int mergeStat(int source, int target) {
    return source + target;
  }

  /**
   * @return false if the playlist can not have the game, e.g. because it belongs to another emulator
   */
  protected boolean isPlaylistSupported(@NonNull Playlist playlist, @NonNull Game game) {
    return true;
  }

  /**
   * Writes the play statistics of a game into the files of the frontend.
   */
  protected boolean writeStats(@NonNull TableAlxEntry stat) {
    return false;
  }

  @Override
  public boolean updateNumberOfPlaysForGame(int gameId, long value) {
    // update internal cache
    TableAlxEntry stat = gameStats.get(gameId);
    if (stat != null) {
      stat.setNumberOfPlays((int) value);
    }
    return true;
  }

  @Override
  public boolean updateSecondsPlayedForGame(int gameId, long seconds) {
    // update internal cache
    TableAlxEntry stat = gameStats.get(gameId);
    if (stat != null) {
      stat.setTimePlayedSecs((int) seconds);
    }
    return true;
  }

  //-------------------------

  @Override
  public MediaAccessStrategy getMediaAccessStrategy() {
    return mediaAccessStrategy;
  }

  public void setMediaAccessStrategy(MediaAccessStrategy mediaAccessStrategy) {
    this.mediaAccessStrategy = mediaAccessStrategy;
  }

  @Override
  public TableAssetsAdapter getTableAssetAdapter() {
    return tableAssetsAdapter;
  }

  public void setTableAssetAdapter(TableAssetsAdapter tableAssetsAdapter) {
    this.tableAssetsAdapter = tableAssetsAdapter;
  }

  @Override
  public FrontendControl getFrontendControl(@NonNull String description) {
    FrontendControl f = null;
    return f;
  }

  @NonNull
  @Override
  public FrontendControls getControls() {
    FrontendControls controls = new FrontendControls();
    return controls;
  }

  @Override
  public FrontendControl getFrontendControlFor(VPinScreen screen) {
    return null;
  }

  @Override
  public String toString() {
    return getClass().getName();
  }

  //----------------------------
  // UI Management

  protected abstract String getFrontendExe();

  /**
   * @return true if the given command of a running process is the one of the frontend
   */
  protected boolean isFrontendCommand(String command) {
    return command.contains(getFrontendExe());
  }

  protected File resolveExe(EmulatorType type) {
    switch (type) {
      case VisualPinball: {
        File f = systemService.resolveVpx64Exe();
        if (f == null) {
          f = systemService.resolveVpxExe();
        }
        return f;
      }
      case VisualPinball9:
        return systemService.resolveVptExe();
      case FuturePinball:
        return systemService.resolveFpExe();
      default:
        return null;
    }
  }

  @Override
  public boolean killFrontend() {
    NirCmd.setTaskBarVisible(true);
    //elsewhere the emulator is terminated gracefully, see #terminate
    if (OSUtil.isWindows() && systemService.isPinballEmulatorRunning()) {
      systemService.sendKey(KeyEvent.VK_Q);
    }
    return killEmulators(true);
  }

  private boolean killEmulators(boolean withFrontend) {
    List<ProcessHandle> processes = ProcessHandle
        .allProcesses()
        .filter(p -> p.info().command().isPresent() &&
            (
                withFrontend && isFrontendCommand(p.info().command().get()) ||
                    p.info().command().get().contains("PinUpDisplay") ||
                    p.info().command().get().contains("PinUpPlayer") ||
                    p.info().command().get().contains("VPXStarter") ||
                    p.info().command().get().contains("VPinballX") ||
                    p.info().command().get().contains("Future Pinball") ||
                    p.info().command().get().contains("PinballFX") ||
                    p.info().command().get().contains("Pinball FX") ||
                    p.info().command().get().contains("PinballM") ||
                    p.info().command().get().contains("Zaccaria") ||
                    p.info().command().get().startsWith("VPinball") ||
                    p.info().command().get().startsWith("MAME") ||
                    p.info().command().get().contains("B2SBackglassServerEXE") ||
                    p.info().command().get().contains("DOF")))
        .toList();

    if (processes.isEmpty()) {
      LOG.info("No vpin processes found, termination canceled.");
      return false;
    }

    for (ProcessHandle process : processes) {
      String cmd = process.info().command().get();
      boolean b = OSUtil.isWindows() ? process.destroyForcibly() : terminate(process);
      LOG.info("Destroyed process '{}', result: {}", cmd, b);
    }
    return true;
  }

  /**
   * On Windows destroy() is a forced kill anyway. Elsewhere it sends SIGTERM, which lets VPX write
   * its nvram and VPReg.stg; SIGKILL follows if the process does not exit in time.
   */
  private static boolean terminate(ProcessHandle process) {
    if (!process.destroy()) {
      return process.destroyForcibly();
    }
    try {
      process.onExit().get(5, TimeUnit.SECONDS);
      return true;
    }
    catch (Exception e) {
      LOG.info("Process {} did not exit after SIGTERM, killing it.", process.pid());
      return process.destroyForcibly();
    }
  }

  @Override
  public boolean isFrontendRunning() {
    Optional<ProcessHandle> process = ProcessHandle
        .allProcesses()
        .filter(p -> p.info().command().isPresent() &&
            isFrontendCommand(p.info().command().get()))
        .findFirst();
    return process.isPresent();
  }

  @Override
  public boolean restartFrontend() {
    killFrontend();

    String exe = getFrontendExe();
    try {
      List<String> params = Arrays.asList("cmd", "/c", "start", exe);
      SystemCommandExecutor executor = new SystemCommandExecutor(params, false);
      executor.setDir(getInstallationFolder());
      executor.executeCommandAsync();

      //StringBuilder standardOutputFromCommand = executor.getStandardOutputFromCommand();
      StringBuilder standardErrorFromCommand = executor.getStandardErrorFromCommand();
      if (!StringUtils.isEmpty(standardErrorFromCommand.toString())) {
        LOG.error("{} restart failed: {}", exe, standardErrorFromCommand);
        return false;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to start {} again: {}", exe, e.getMessage(), e);
      return false;
    }
    return true;
  }

  @Override
  public boolean launchGame(Game game) {
    return launchGame(game, false);
  }

  private boolean launchGame(Game game, boolean wait) {
    if (game.isVpxGame()) {
      if (vpxService.play(game, null, null)) {
        return !wait || vpxService.waitForPlayer();
      }
      return false;
    }
    else if (game.isFpGame()) {
      return futurePinballService.play(game, null);
    }
    else {
      LOG.error("Emulator {} for Game \"{}\" cannot be started", game.getEmulator(), game.getGameFileName());
      return false;
    }
  }

  //--------------------------------------
  // Recording

  @Override
  public boolean startFrontendRecording() {
    return true;
  }

  @Override
  public boolean startGameRecording(Game game) {
    return launchGame(game, true);
  }

  @Override
  public void endGameRecording(Game game) {
    killEmulators(false);
  }

  @Override
  public void endFrontendRecording() {
  }
}
