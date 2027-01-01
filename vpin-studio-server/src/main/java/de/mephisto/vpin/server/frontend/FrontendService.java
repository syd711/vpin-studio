package de.mephisto.vpin.server.frontend;

import de.mephisto.vpin.connectors.assets.TableAssetsAdapter;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.*;
import de.mephisto.vpin.restclient.preferences.AutoFillSettings;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.tagging.TaggingUtil;
import de.mephisto.vpin.restclient.vpx.TableInfo;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.*;
import de.mephisto.vpin.server.mame.MameService;
import de.mephisto.vpin.server.vpx.VpxMediasFolder;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import de.mephisto.vpin.server.frontend.standalone.StandaloneConnector;
import de.mephisto.vpin.server.frontend.standalone.StandaloneMediaAccessStrategy;
import de.mephisto.vpin.server.playlists.Playlist;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vps.VpsTableDataUtil;
import de.mephisto.vpin.server.vpx.VPXService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.awt.*;
import java.io.File;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.List;

@Service
public class FrontendService implements InitializingBean, PreferenceChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(FrontendService.class);

  @Autowired
  private SystemService systemService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private VpsService vpsService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private MameService mameService;

  @Autowired
  private Map<String, FrontendConnector> frontendsMap; // autowiring of Frontends

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private GameDetailsRepositoryService gameDetailsRepositoryService;

  private FrontendStatusService frontendStatusService;

  private List<FrontendPlayerDisplay> frontendPlayerDisplays;

  public void setFrontendStatusService(FrontendStatusService frontendStatusService) {
    this.frontendStatusService = frontendStatusService;
  }

  public FrontendService(Map<String, FrontendConnector> frontends) {
    this.frontendsMap = frontends;
  }


  public FrontendConnector getFrontendConnector() {
    return getFrontendConnector(getFrontendType());
  }

  public FrontendConnector getFrontendConnector(FrontendType frontendType) {
    return frontendsMap.get(frontendType.name());
  }

  public FrontendType getFrontendType() {
    return systemService.getFrontendType();
  }

  public Frontend getFrontend() {
    return getFrontendConnector().getFrontend();
  }

  public String getFrontendName() {
    return getFrontend().getName();
  }

  public File getFrontendInstallationFolder() {
    return getFrontendConnector().getInstallationFolder();
  }

  //----------------------------------------
  // Access to cached emulators

  //-----------------------------------

  public TableDetails getTableDetails(int id) {
    FrontendConnector frontend = getFrontendConnector();
    TableDetails tableDetails = frontend.getTableDetails(id);
    if (tableDetails != null) {
      GameEmulator emu = emulatorService.getGameEmulator(tableDetails.getEmulatorId());
      if (emu != null) {
        tableDetails.setLauncherList(new ArrayList<>(emulatorService.getAltExeNames(emu)));
      }
    }
    return tableDetails;

  }

  public void saveTableDetails(int id, TableDetails tableDetails) {
    //tags and ratings are only removed from the information file if they have been removed here
    TableDetails oldTableDetails = isTableInfoFileSupported(id) ? getFrontendConnector().getTableDetails(id) : null;
    List<String> oldTags = oldTableDetails != null ? TaggingUtil.getTags(oldTableDetails.getTags()) : List.of();
    boolean wasRated = oldTableDetails != null && oldTableDetails.getGameRating() != null && oldTableDetails.getGameRating() > 0;

    TableDetails newTableDetails = getFrontendConnector().saveTableDetails(id, tableDetails);
    gameLifecycleService.notifyGameDataChanged(id, tableDetails, newTableDetails);
    writeTableInfoFile(id, newTableDetails != null ? newTableDetails : tableDetails, new InfoFileChanges(false, oldTags, wasRated, false, id));
  }

  public void updateTableFileUpdated(int id) {
    getFrontendConnector().updateTableFileUpdated(id);
  }

  public void vpsLink(int gameId, String extTableId, String extTableVersionId) {
    getFrontendConnector().vpsLink(gameId, extTableId, extTableVersionId);
    writeTableInfoFile(gameId, null, new InfoFileChanges(true, List.of(), false, false, gameId));
  }

  /**
   * @return the VPS id of the information file of the table, see {@link FrontendConnector#getTableInfoVpsId(int)}
   */
  @Nullable
  public String getTableInfoVpsId(int gameId) {
    if (getFrontendType() == FrontendType.Standalone) {
      return getFrontendConnector().getTableInfoVpsId(gameId);
    }
    File tableFile = getVpxTableFile(gameId);
    VpxTableInfoFile info = tableFile != null ? VpxTableInfoFile.read(tableFile) : null;
    return info != null ? info.getVpsId() : null;
  }

  /**
   * @return the VPS version id of the information file of the table, see {@link FrontendConnector#getTableInfoVpsVersionId(int)}.
   * It has to be checked if the version belongs to the VPS table.
   */
  @Nullable
  public String getTableInfoVpsVersionId(int gameId) {
    if (getFrontendType() == FrontendType.Standalone) {
      return getFrontendConnector().getTableInfoVpsVersionId(gameId);
    }
    File tableFile = getVpxTableFile(gameId);
    VpxTableInfoFile info = tableFile != null ? VpxTableInfoFile.read(tableFile) : null;
    return info != null && info.getVpsVersionId() != null && !VpxTableInfoFile.isShared(tableFile) ? info.getVpsVersionId() : null;
  }

  /**
   * Removes the VPS ids from the information file of the table, see {@link FrontendConnector#removeTableInfoVpsId(int)}
   */
  public void removeTableInfoVpsId(int gameId) {
    if (getFrontendType() == FrontendType.Standalone) {
      getFrontendConnector().removeTableInfoVpsId(gameId);
      return;
    }
    File tableFile = getVpxTableFile(gameId);
    if (tableFile == null) {
      return;
    }
    try {
      VpxTableInfoFile.removeVpsId(tableFile);
    }
    catch (Exception e) {
      LOG.error("Failed to remove the VPS id from the table information file of \"{}\": {}", tableFile.getAbsolutePath(), e.getMessage(), e);
    }
  }

  @Nullable
  private File getVpxTableFile(int gameId) {
    Game game = getOriginalGame(gameId);
    return game != null && game.isVpxGame() ? game.getGameFile() : null;
  }

  /**
   * Creates or updates the information file (see {@link VpxTableInfoFile}) of a table of a VPX 10.8.1+ emulator from
   * its table details and VPS id, so that it is in sync with the frontend entry.
   *
   * @param tableDetails the current table details, null to read them from the frontend
   */
  public void writeTableInfoFile(int gameId, @Nullable TableDetails tableDetails) {
    writeTableInfoFile(gameId, tableDetails, new InfoFileChanges(false, List.of(), false, false, gameId));
  }

  /**
   * Like {@link #writeTableInfoFile(int, TableDetails)} for a table that has been copied from another emulator: the play
   * statistics and the favorite flag are the ones of the original, the frontend has none for the new entry.
   */
  public void writeTableInfoFileOfCopy(int gameId, int originalGameId) {
    writeTableInfoFile(gameId, null, new InfoFileChanges(false, List.of(), false, false, originalGameId));
  }

  private boolean isTableInfoFileSupported(int gameId) {
    if (getFrontendType() == FrontendType.Standalone) {
      return false;
    }
    Game game = getOriginalGame(gameId);
    return game != null && game.isVpxGame() && game.getEmulator() != null && game.getEmulator().isPerTableFileStructureSupported();
  }

  /**
   * @param linkChanged     true to also remove the VPS version of the file if the table is linked without a version
   * @param oldTags         the tags before the change, the ones the table has no longer are removed from the file
   * @param wasRated        true if the table had a rating before the change
   * @param favoriteChanged true to also remove the favorite flag of the file
   * @param statsGameId     the game with the play statistics and the favorite flag
   */
  private record InfoFileChanges(boolean linkChanged, @NonNull List<String> oldTags, boolean wasRated, boolean favoriteChanged, int statsGameId) {
  }

  /**
   * @return the values of the frontend database for the information file, null in Standalone mode: the file is the
   * database there
   */
  private VpxTableInfoFile.@Nullable FrontendData getInfoFileData(@NonNull File tableFile, @NonNull TableDetails tableDetails, @NonNull InfoFileChanges changes) {
    if (getFrontendType() == FrontendType.Standalone) {
      return null;
    }
    List<String> tags = TaggingUtil.getTags(tableDetails.getTags());
    List<String> removedTags = changes.oldTags().stream().filter(old -> tags.stream().noneMatch(old::equalsIgnoreCase)).toList();

    Integer stars = tableDetails.getGameRating();
    Integer rating = null;
    if (stars != null && stars > 0) {
      VpxTableInfoFile info = VpxTableInfoFile.read(tableFile);
      rating = StandaloneConnector.toInfoRating(stars, info != null ? info.getRating() : 0);
    }
    else if (changes.wasRated()) {
      rating = 0;
    }

    boolean favorite = getFrontendConnector().isFavorite(changes.statsGameId());
    TableAlxEntry stats = getFrontendConnector().getGameStats(changes.statsGameId());
    return new VpxTableInfoFile.FrontendData(tags, removedTags, rating, favorite || changes.favoriteChanged() ? favorite : null,
        tableDetails.getNotes(), stats != null ? stats.getNumberOfPlays() : 0, stats != null ? stats.getTimePlayedSecs() : 0,
        stats != null && stats.getLastPlayed() != null ? stats.getLastPlayed().toInstant() : null);
  }

  private void writeTableInfoFile(int gameId, @Nullable TableDetails tableDetails, @NonNull InfoFileChanges changes) {
    try {
      Game game = getOriginalGame(gameId);
      if (game == null || !game.isVpxGame() || !game.getEmulator().isPerTableFileStructureSupported()) {
        return;
      }
      File tableFile = game.getGameFile();
      if (tableFile == null || !tableFile.isFile()) {
        return;
      }
      if (tableDetails == null) {
        tableDetails = getTableDetails(gameId);
        if (tableDetails == null) {
          return;
        }
      }
      GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(gameId);
      boolean linked = gameDetails != null && !StringUtils.isEmpty(gameDetails.getExtTableId());
      String vpsId = linked ? gameDetails.getExtTableId() : game.getExtTableId();
      String vpsVersionId = StringUtils.trimToNull(linked ? gameDetails.getExtTableVersionId() : game.getExtTableVersionId());
      String versionId = changes.linkChanged() ? StringUtils.defaultString(vpsVersionId) : vpsVersionId;
      VpxTableInfoFile.FrontendData frontendData = getInfoFileData(tableFile, tableDetails, changes);
      if (frontendData != null) {
        VpxTableInfoFile.write(tableFile, game.getEmulator().getGamesFolder(), tableDetails, vpsId, versionId, frontendData);
      }
      else {
        VpxTableInfoFile.write(tableFile, game.getEmulator().getGamesFolder(), tableDetails, vpsId, versionId);
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to write the table information file of game {}: {}", gameId, e.getMessage(), e);
    }
  }

  //--------------------------
  @Nullable
  private Game setGameEmulator(Game game) {
    if (game != null) {
      GameEmulator emulator = emulatorService.getGameEmulator(game.getEmulatorId());
      if (emulator != null) {
        game.setEmulator(emulator);
        //  game.setEmulatorName(emulator.getName());
      }
      else {
        LOG.info("No emulator found for {}/{}/{}/{}", game, game.getId(), game.getEmulatorId(), game.getGameFilePath());
        return null;
      }

      //FrontendMediaItem frontendMediaItem = getGameMedia(game).getDefaultMediaItem(VPinScreen.Wheel);
      //if (frontendMediaItem != null) {
      //  game.setWheelImage(frontendMediaItem.getFile());
      //}
    }
    return game;
  }

  private List<Game> setGameEmulator(List<Game> games) {
    for (Game game : games) {
      setGameEmulator(game);
    }
    return games;
  }

  /**
   * Returns the original game from the frontend, without any custom field replacements.
   * <b>Important:</b> This instance may not have any ROM name or not the correct one!
   *
   * @param id the id of the game
   * @return the original un-customized game instance
   */
  public Game getOriginalGame(int id) {
    Game game = getFrontendConnector().getGame(id);
    return setGameEmulator(game);
  }

  public Game getGameByFilename(int emulatorId, String filename) {
    return setGameEmulator(getFrontendConnector().getGameByFilename(emulatorId, filename));
  }

  /**
   * Same as getGameByFilename() but filename has no extension
   * Usefull to derive a game from a backglass name
   */
  public Game getGameByBaseFilename(int emulatorId, String filename) {
    GameEmulator emu = emulatorService.getGameEmulator(emulatorId);
    if (emu == null) {
      return null;
    }
    // the frontend may define several extensions, e.g. "vpx,bat"
    for (String ext : emu.getGameExtensions()) {
      Game game = getGameByFilename(emulatorId, filename + "." + ext);
      if (game != null) {
        return game;
      }
    }
    return null;
  }

  public List<Game> getGamesByEmulator(int emulatorId) {
    return setGameEmulator(getFrontendConnector().getGamesByEmulator(emulatorId));
  }

  public List<Integer> getCompetedGamesIds(@NonNull CompetitionType competitionType) {
    return getFrontendConnector().getCompetedGamesIds(competitionType);
  }

  public Game getGameByName(int emulatorId, String gameName) {
    return setGameEmulator(getFrontendConnector().getGameByName(emulatorId, gameName));
  }

  public Game getGameByDisplayName(int emulatorId, String gameName) {
    return setGameEmulator(getFrontendConnector().getGameByDisplayName(emulatorId, gameName));
  }

  public List<Game> getGames() {
    List<Game> results = setGameEmulator(getFrontendConnector().getGames());
    results.sort(Comparator.comparing(Game::getGameDisplayName));
    return results;
  }

  //--------------------------

  public int getVersion() {
    return getFrontendConnector().getVersion();
  }

  public JsonSettings getSettings() {
    return getFrontendConnector().getSettings();
  }

  public void saveSettings(JsonSettings settings) {
    try {
      String serialize = settings.toJson();
      @SuppressWarnings("unchecked")
      Map<String, Object> data = JsonSettings.objectMapper.readValue(serialize, HashMap.class);
      saveSettings(data);
    }
    catch (Exception e) {
      LOG.error("Cannot save settings: " + e.getMessage(), e);
    }
  }

  public void saveSettings(@NonNull Map<String, Object> data) {
    getFrontendConnector().saveSettings(data);
  }

  public boolean setPupPackEnabled(Game game, boolean enable) {
    if (game != null) {
      getFrontendConnector().setPupPackEnabled(game, enable);
      return enable;
    }
    return false;
  }

  @NonNull
  public TableDetails autoFill(Game game, TableDetails tableDetails, boolean simulate) {
    String vpsTableId = game.getExtTableId();
    String vpsTableVersionId = game.getExtTableVersionId();
    return autoFill(game, tableDetails, vpsTableId, vpsTableVersionId, simulate);
  }

  @NonNull
  public TableDetails autoFill(Game game, TableDetails tableDetails, String vpsTableId, String vpsTableVersionId, boolean simulate) {
    return autoFill(game, tableDetails, vpsTableId, vpsTableVersionId, simulate, false);
  }

  /**
   * Removes the values that have been filled from the given VPS entry, the table details are not saved.
   */
  @NonNull
  public TableDetails removeVpsData(@NonNull Game game, @NonNull TableDetails tableDetails, @Nullable String vpsTableId, @Nullable String vpsTableVersionId) {
    VpsTable vpsTable = !StringUtils.isEmpty(vpsTableId) ? vpsService.getTableById(vpsTableId) : null;
    if (vpsTable != null) {
      TableInfo tableInfo = vpxService.getTableInfo(game);
      VpsTableDataUtil.removeVpsData(tableDetails, vpsTable, vpsTable.getTableVersionById(vpsTableVersionId),
          tableInfo != null ? tableInfo.getTableDescription() : null);
    }
    return tableDetails;
  }

  /**
   * @param forceOverwrite if true, existing table metadata is overwritten regardless of the auto-fill settings
   */
  @NonNull
  public TableDetails autoFill(Game game, TableDetails tableDetails, String vpsTableId, String vpsTableVersionId, boolean simulate, boolean forceOverwrite) {
    TableInfo tableInfo = vpxService.getTableInfo(game);

    AutoFillSettings autoFillSettings = preferencesService.getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class).getAutoFillSettings();
    if (forceOverwrite) {
      autoFillSettings.setOverwrite(true);
    }
    boolean overwrite = autoFillSettings.isOverwrite();

    if (!StringUtils.isEmpty(vpsTableId)) {
      VpsTable vpsTable = vpsService.getTableById(vpsTableId);
      if (vpsTable != null) {

        if (autoFillSettings.isGameYear()) {
          if (vpsTable.getYear() > 0 && (tableDetails.getGameYear() == null || tableDetails.getGameYear() == 0 || overwrite)) {
            tableDetails.setGameYear(vpsTable.getYear());
          }
        }

          if (autoFillSettings.isNumberOfPlayers()) {
              Integer vpsPlayers = vpsTable.getPlayers();
              if (vpsPlayers != null) {
                  if (vpsPlayers == 0 || overwrite) {
                      tableDetails.setNumberOfPlayers(vpsPlayers);
                  }
              }
              else if (overwrite) {
                  tableDetails.setNumberOfPlayers(0);
              }
          }

        if (autoFillSettings.isIpdbNumber()) {
          if (!StringUtils.isEmpty(vpsTable.getIpdbUrl())) {
            if (StringUtils.isEmpty(tableDetails.getUrl()) || overwrite) {
              tableDetails.setUrl(vpsTable.getIpdbUrl());
            }

            String url = vpsTable.getIpdbUrl();
            if (url.contains("id=")) {
              if (StringUtils.isEmpty(tableDetails.getIPDBNum()) || overwrite) {
                tableDetails.setIPDBNum(url.substring(url.indexOf("id=") + 3));
              }
            }
          }
        }

        if (autoFillSettings.isGameTheme()) {
          if (vpsTable.getTheme() != null && !vpsTable.getTheme().isEmpty() && (StringUtils.isEmpty(tableDetails.getGameTheme()) || overwrite)) {
            tableDetails.setGameTheme(String.join(",", vpsTable.getTheme()));
          }
        }


        if (autoFillSettings.isDesignBy()) {
          if (vpsTable.getDesigners() != null && !vpsTable.getDesigners().isEmpty() && (StringUtils.isEmpty(tableDetails.getDesignedBy()) || overwrite)) {
            tableDetails.setDesignedBy(String.join(",", vpsTable.getDesigners()));
          }
        }

        if (autoFillSettings.isManufacturer()) {
          if (!StringUtils.isEmpty(vpsTable.getManufacturer()) && (StringUtils.isEmpty(tableDetails.getManufacturer()) || overwrite)) {
            tableDetails.setManufacturer(vpsTable.getManufacturer());
          }
        }

        if (autoFillSettings.isGameType()) {
          if (!StringUtils.isEmpty(vpsTable.getType())) {
            try {
              String gameType = vpsTable.getType();
              if (!StringUtils.isEmpty(gameType) && (StringUtils.isEmpty(tableDetails.getGameType()) || overwrite)) {
                tableDetails.setGameType(gameType);
              }
            }
            catch (Exception e) {
              //ignore
            }
          }
        }

        if (!StringUtils.isEmpty(vpsTableVersionId)) {
          VpsTableVersion tableVersion = vpsTable.getTableVersionById(vpsTableVersionId);
          if (tableVersion != null) {
            if (autoFillSettings.isGameVersion()) {
              if (!StringUtils.isEmpty(tableVersion.getVersion()) && (StringUtils.isEmpty(tableDetails.getGameVersion()) || overwrite)) {
                tableDetails.setGameVersion(tableVersion.getVersion());
              }
            }

            if (autoFillSettings.isAuthor()) {
              List<String> authors = tableVersion.getAuthors();
              if (authors != null && !authors.isEmpty() && (StringUtils.isEmpty(tableDetails.getAuthor()) || overwrite)) {
                tableDetails.setAuthor(String.join(", ", authors));
              }
            }

            if (autoFillSettings.isDetails()) {
              if (StringUtils.isEmpty(tableDetails.getExtraDetails()) || overwrite) {
                tableDetails.setExtraDetails(VpsTableDataUtil.createExtraDetails(tableVersion, tableInfo != null ? tableInfo.getTableDescription() : null));
              }
            }

            if (autoFillSettings.isNotes()) {
              if (tableInfo != null && !StringUtils.isEmpty(tableInfo.getTableRules()) && (StringUtils.isEmpty(tableDetails.getExtraNotes()) || overwrite)) {
                tableDetails.setExtraNotes(tableInfo.getTableRules());
              }
            }

            if (autoFillSettings.isTags()) {
              if (overwrite) {
                // the features of a previously matched version must not be kept
                tableDetails.setTags(VpsTableDataUtil.replaceFeatureTags(tableDetails.getTags(), vpsService.getTableFeatures(), tableVersion.getFeatures()));
              }
              else if (StringUtils.isEmpty(tableDetails.getTags())) {
                tableDetails.setTags(VpsTableDataUtil.replaceFeatureTags(null, null, tableVersion.getFeatures()));
              }
            }

            LOG.info("Auto-applied VPS table version \"{}\" ({})", tableVersion, tableVersion.getId());
          }
        }
        else {
          fillTableInfoWithVpxData(tableInfo, game, tableDetails, autoFillSettings);
        }
      }
    }
    else {
      fillTableInfoWithVpxData(tableInfo, game, tableDetails, autoFillSettings);
    }

    if (simulate) {
      LOG.info("Finished simulated auto-fill for \"{}\"", game.getGameDisplayName());
    }
    else {
      saveTableDetails(game.getId(), tableDetails);
      LOG.info("Finished auto-fill for \"{}\"", game.getGameDisplayName());
    }

    return tableDetails;
  }

  public int importGame(File file, boolean importToFrontend, int playListId, int emuId) {
    if (importToFrontend) {
      int gameId = importGame(file, emuId);
      if (gameId >= 0 && playListId >= 0) {
        addToPlaylist(playListId, gameId, 0);
      }
      return gameId;
    }
    return -1;
  }

  public int importGame(@NonNull File file, int emuId) {
    String baseName = FilenameUtils.getBaseName(file.getName());
    String formattedBaseName = baseName;//.replaceAll(" ", "-");
    Game gameByName = getGameByName(emuId, formattedBaseName);
    int count = 1;
    while (gameByName != null) {
      formattedBaseName = FilenameUtils.getBaseName(file.getName()) + count;
      LOG.info("Found existing gamename that exists while importing \"{}\", trying again with \"{}\"", file.getName(), formattedBaseName);
      gameByName = getGameByName(emuId, formattedBaseName);
      count++;
    }

    GameEmulator gameEmulator = emulatorService.getGameEmulator(emuId);
    String gameFileName = gameEmulator.getGameFileName(file);
    String gameDisplayName = baseName.replaceAll("-", " ").replaceAll("_", " ");

    TableDetails tableDetails = new TableDetails();
    tableDetails.setEmulatorId(emuId);
    tableDetails.setStatus(1);
    tableDetails.setGameName(formattedBaseName);
    tableDetails.setGameFileName(gameFileName);
    tableDetails.setGameDisplayName(gameDisplayName);
    tableDetails.setDateModified(OffsetDateTime.ofInstant(Instant.ofEpochMilli(file.lastModified()), ZoneId.systemDefault()));

    if (gameEmulator.isMameEmulator()) {
      String fullName = mameService.resolveMAMENameFor(baseName);
      if(!StringUtils.isEmpty(fullName)) {
        tableDetails.setGameDisplayName(fullName);
      }
      tableDetails.setRomName(baseName);
    }

    if (gameEmulator.isVpxEmulator()) {
      applyTableInfoFile(file, tableDetails);
    }

    return importGame(tableDetails);
  }

  /**
   * Tables in the VPX 10.8.1 file layout may come with an information file (see {@link VpxTableInfoFile}), its values
   * are used for the new frontend entry. The VPS id is linked by the callers once the game is scanned.
   */
  private void applyTableInfoFile(@NonNull File file, @NonNull TableDetails tableDetails) {
    VpxTableInfoFile info = VpxTableInfoFile.read(file);
    if (info != null) {
      info.applyTo(tableDetails);
    }
  }

  public int importGame(@NonNull TableDetails tableDetails) {
    return getFrontendConnector().importGame(tableDetails);
  }

  public boolean deleteGame(int id) {
    return getFrontendConnector().deleteGame(id);
  }

  public void copyStats(int sourceGameId, int targetGameId) {
    getFrontendConnector().copyStats(sourceGameId, targetGameId);
  }

  /**
   * See {@link FrontendConnector#transferGameData(int, int)}.
   */
  public void transferGameData(int sourceGameId, int targetGameId) {
    getFrontendConnector().transferGameData(sourceGameId, targetGameId);
  }

  /**
   * See {@link FrontendConnector#getSqlPlaylistsToExtend(int, int)}.
   */
  @NonNull
  public List<Playlist> getSqlPlaylistsToExtend(int sourceEmulatorId, int targetEmulatorId) {
    return getFrontendConnector().getSqlPlaylistsToExtend(sourceEmulatorId, targetEmulatorId);
  }

  /**
   * See {@link FrontendConnector#extendSqlPlaylists(int, int)}.
   */
  public void extendSqlPlaylists(int sourceEmulatorId, int targetEmulatorId) {
    getFrontendConnector().extendSqlPlaylists(sourceEmulatorId, targetEmulatorId);
  }

  public void restoreStats(int gameId, @Nullable Integer numberPlays, @Nullable OffsetDateTime lastPlayed) {
    getFrontendConnector().restoreStats(gameId, numberPlays, lastPlayed);
  }

  public void deleteGames(int emuId) {
    getFrontendConnector().deleteGames(emuId);
  }

  public List<Integer> getGameIds() {
    List<Integer> result = new ArrayList<>();
    List<GameEmulator> validGameEmulators = emulatorService.getValidGameEmulators();
    for (GameEmulator value : validGameEmulators) {
      result.addAll(getFrontendConnector().getGameIds(value.getId()));
    }
    return result;
  }

  //--------------------------

  @NonNull
  public Playlist getPlayList(int id) {
    return getFrontendConnector().getPlaylist(id);
  }

  @NonNull
  public Playlist clearPlayList(int id) {
    return getFrontendConnector().clearPlaylist(id);
  }

  @NonNull
  public List<Playlist> getPlaylists() {
    return getFrontendConnector().getPlaylists();
  }

  @NonNull
  public Playlist getPlaylistTree() {
    return getFrontendConnector().getPlaylistTree();
  }

  public boolean deletePlaylist(int playlistId) {
    return getFrontendConnector().deletePlaylist(playlistId);
  }

  public Playlist savePlaylist(Playlist playlist) {
    return getFrontendConnector().savePlaylist(playlist);
  }

  public void savePlaylistOrder(PlaylistOrder playlistOrder) {
    getFrontendConnector().savePlaylistOrder(playlistOrder);
  }

  public void addToPlaylist(int playlistId, int gameId, int favMode) {
    updateFavorite(gameId, () -> getFrontendConnector().addToPlaylist(playlistId, gameId, favMode));
  }

  public void updatePlaylistGame(int playlistId, int gameId, int favMode) {
    updateFavorite(gameId, () -> getFrontendConnector().updatePlaylistGame(playlistId, gameId, favMode));
  }

  /**
   * Updates the information file of the table if the change of the playlist changes its favorite flag.
   */
  private void updateFavorite(int gameId, @NonNull Runnable change) {
    if (!isTableInfoFileSupported(gameId)) {
      change.run();
      return;
    }
    boolean favorite = getFrontendConnector().isFavorite(gameId);
    change.run();
    if (favorite != getFrontendConnector().isFavorite(gameId)) {
      writeTableInfoFile(gameId, null, new InfoFileChanges(false, List.of(), false, true, gameId));
    }
  }

  public void deleteFromPlaylists(int gameId) {
    getFrontendConnector().deleteFromPlaylists(gameId);
  }

  public void deleteFromPlaylist(int playlistId, int gameId) {
    updateFavorite(gameId, () -> getFrontendConnector().deleteFromPlaylist(playlistId, gameId));
  }

  //--------------------------

  public OffsetDateTime getStartDate() {
    return getFrontendConnector().getStartDate();
  }

  @NonNull
  public List<TableAlxEntry> getAlxData() {
    return getFrontendConnector().getAlxData();
  }

  @NonNull
  public List<TableAlxEntry> getAlxData(int gameId) {
    return getFrontendConnector().getAlxData(gameId);
  }

  //--------------------------

  public FrontendControl getPinUPControlFor(VPinScreen screen) {
      return switch (screen) {
          case Other2 -> getFrontendConnector().getFrontendControl(FrontendControl.FUNCTION_SHOW_OTHER);
          case GameHelp -> getFrontendConnector().getFrontendControl(FrontendControl.FUNCTION_SHOW_HELP);
          case GameInfo -> getFrontendConnector().getFrontendControl(FrontendControl.FUNCTION_SHOW_FLYER);
          default -> null;
      };

  }

  public FrontendControls getControls() {
    return getFrontendConnector().getControls();
  }

  //--------------------------

  public List<FrontendPlayerDisplay> getFrontendPlayerDisplays(boolean forceReload) {
    if (frontendPlayerDisplays == null || forceReload) {
      frontendPlayerDisplays = getFrontendConnector().getFrontendPlayerDisplays();
    }
    return frontendPlayerDisplays;
  }

  public boolean isFrontendRunning() {
    return getFrontendConnector().isFrontendRunning();
  }

  public boolean killFrontend() {
    getFrontendConnector().killFrontend();
    if (frontendStatusService != null) {
      frontendStatusService.notifyFrontendExit();
    }
    return true;
  }

  //--------------------------

  public File getDefaultMediaFolder(@NonNull VPinScreen screen) {
    List<GameEmulator> vpxGameEmulators = emulatorService.getVpxGameEmulators();
    if (vpxGameEmulators.isEmpty()) {
      return getFrontendInstallationFolder();
    }
    GameEmulator emulator = vpxGameEmulators.getFirst();
    MediaAccessStrategy mediaStrategy = getFrontendConnector().getMediaAccessStrategy();
    return mediaStrategy != null ? mediaStrategy.getEmulatorMediaFolder(emulator, screen) : null;
  }

  public File getPlaylistMediaFolder(@NonNull Playlist playList, @NonNull VPinScreen screen, boolean create) {
    MediaAccessStrategy mediaStrategy = getFrontendConnector().getMediaAccessStrategy();
    return mediaStrategy != null ? mediaStrategy.getPlaylistMediaFolder(playList, screen, create) : null;
  }

  public File getMediaFolder(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String extension, boolean create) {
    MediaAccessStrategy mediaStrategy = getFrontendConnector().getMediaAccessStrategy();
    return mediaStrategy != null ? mediaStrategy.getGameMediaFolder(game, screen, extension, create) : null;
  }

  public boolean deletePlaylistMediaFolder(@NonNull Playlist playList, @NonNull VPinScreen screen, @Nullable String extension) {
    MediaAccessStrategy mediaStrategy = getFrontendConnector().getMediaAccessStrategy();
    if (mediaStrategy != null) {
      File mediaFolder = mediaStrategy.getPlaylistMediaFolder(playList, screen, false);
      mediaStrategy.stopMonitoring(mediaFolder);
      if (mediaStrategy.deleteMedia(playList, screen)) {
        return mediaFolder.delete();
      }
      return false;
    }
    return false;
  }

  public boolean deleteMediaFolder(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String extension) {
    MediaAccessStrategy mediaStrategy = getFrontendConnector().getMediaAccessStrategy();
    if (mediaStrategy != null) {
      File mediaFolder = mediaStrategy.getGameMediaFolder(game, screen, extension, false);
      if (mediaFolder == null) {
        return false;
      }
      mediaStrategy.stopMonitoring(mediaFolder);
      if (mediaStrategy.deleteMedia(game, screen)) {
        return mediaFolder.delete();
      }
      return false;
    }
    return false;
  }

  @NonNull
  public List<File> getMediaFiles(@NonNull Game game, @NonNull VPinScreen screen) {
    MediaAccessStrategy mediaStrategy = getFrontendConnector().getMediaAccessStrategy();
    String mediaSearchTerm = game.getMediaSearch();
    return mediaStrategy != null ? mediaStrategy.getScreenMediaFiles(game, screen, mediaSearchTerm) : Collections.emptyList();
  }

  /**
   * See {@link MediaAccessStrategy#isUsingMediasFolder(Game)}.
   */
  public boolean isUsingMediasFolder(@Nullable Game game) {
    return MediaAccessStrategy.isUsingMediasFolder(getFrontendConnector().getMediaAccessStrategy(), game);
  }

  /**
   * Returns the media of the medias folder next to the given table file that can be copied into the media folders of
   * the frontend. Empty in Standalone mode, where the medias folder is used directly, and for emulators without a
   * media folder.
   */
  @NonNull
  public Map<VPinScreen, List<File>> getImportableMedias(@NonNull GameEmulator emulator, @NonNull File tableFile) {
    MediaAccessStrategy mediaStrategy = getFrontendConnector().getMediaAccessStrategy();
    if (!emulator.isVpxEmulator() || mediaStrategy == null || mediaStrategy instanceof StandaloneMediaAccessStrategy
        || StringUtils.isBlank(emulator.getMediaDirectory())) {
      return Collections.emptyMap();
    }
    Map<VPinScreen, List<File>> medias = VpxMediasFolder.findMedias(tableFile);
    if (!medias.isEmpty()) {
      medias.keySet().retainAll(getFrontend().getSupportedScreens());
    }
    return medias;
  }

  public FrontendMediaItem getMediaItem(@NonNull Game game, @NonNull VPinScreen screen, String name) {
    FrontendMedia media = getGameMedia(game);
    return media.getMediaItem(screen, name);
  }

  public FrontendMediaItem getDefaultMediaItem(Game game, VPinScreen screen) {
    FrontendMedia media = getGameMedia(game);
    if (isUsingMediasFolder(game)) {
      return media.getDefaultMediaItem(StandaloneMediaAccessStrategy.getMediaScreen(screen));
    }
    return media.getDefaultMediaItem(screen);
  }

  @NonNull
  public List<FrontendMediaItem> getMediaItems(@NonNull Game game, @NonNull VPinScreen screen) {
    List<FrontendMediaItem> itemList = new ArrayList<>();
    List<File> mediaFiles = getMediaFiles(game, screen);
    for (File file : mediaFiles) {
      FrontendMediaItem item = FrontendMediaItem.forGame(game.getId(), screen, file);
      itemList.add(item);
    }
    markDefaultItem(game, screen, itemList);
    return itemList;
  }

  public File getWheelImage(Game game) {
    List<File> mediaFiles = getMediaFiles(game, VPinScreen.Wheel);
    if (mediaFiles.isEmpty()) {
      return null;
    }
    File defaultFile = getDefaultMediaFile(game, VPinScreen.Wheel, mediaFiles);
    return defaultFile != null ? defaultFile : mediaFiles.getFirst();
  }

  /**
   * @return the wheel for notifications, which only show PNG images: the default wheel or else the first PNG wheel
   */
  @Nullable
  public File getNotificationIcon(@NonNull Game game) {
    File wheel = getWheelImage(game);
    if (wheel == null || isPng(wheel)) {
      return wheel;
    }
    return getMediaFiles(game, VPinScreen.Wheel).stream().filter(FrontendService::isPng).findFirst().orElse(null);
  }

  private static boolean isPng(@NonNull File file) {
    return "png".equalsIgnoreCase(FilenameUtils.getExtension(file.getName()));
  }

  private void markDefaultItem(@NonNull Game game, @NonNull VPinScreen screen, @NonNull List<FrontendMediaItem> items) {
    if (items.isEmpty()) {
      return;
    }
    File defaultFile = getDefaultMediaFile(game, screen, items.stream().map(FrontendMediaItem::getFile).toList());
    for (FrontendMediaItem item : items) {
      item.setDefaultItem(item.getFile().equals(defaultFile));
    }
  }

  /**
   * @return the file the frontend shows, or null if the frontend has no own rule for it
   */
  @Nullable
  private File getDefaultMediaFile(@NonNull Game game, @NonNull VPinScreen screen, @NonNull List<File> files) {
    MediaAccessStrategy mediaStrategy = getFrontendConnector().getMediaAccessStrategy();
    return mediaStrategy != null ? mediaStrategy.getDefaultMediaFile(game, screen, files) : null;
  }

  /**
   * Launches the given game through the frontend.
   *
   * @param game
   * @return
   */
  public boolean launchGame(Game game) {
    if (game != null) {
      systemService.setMaintenanceMode(false);
      return getFrontendConnector().launchGame(game);
    }
    return false;
  }

  public void restartFrontend() {
    getFrontendConnector().restartFrontend();
  }

  @NonNull
  public FrontendMedia getGameMedia(int gameId) {
    Game game = getOriginalGame(gameId);
    if (game != null) {
      return getGameMedia(game);
    }
    return new FrontendMedia();
  }

  public boolean clearCache() {
    this.frontendPlayerDisplays = null;
    systemService.refreshMonitorInfos();
    return true;
  }

  @NonNull
  public FrontendMedia getGameMedia(Game game) {
    FrontendMedia frontendMedia = new FrontendMedia();

    List<VPinScreen> screens = getFrontend().getSupportedScreens();
    for (VPinScreen screen : screens) {
      List<FrontendMediaItem> itemList = new ArrayList<>();
      List<File> mediaFiles = getMediaFiles(game, screen);
      for (File file : mediaFiles) {
        FrontendMediaItem item = FrontendMediaItem.forGame(game.getId(), screen, file);
        itemList.add(item);
      }
      markDefaultItem(game, screen, itemList);
      // compare filenames ignoring case
      Collections.sort(itemList, (i1, i2) -> i1.getName().compareToIgnoreCase(i2.getName()));
      frontendMedia.getMedia().put(screen.name(), itemList);
    }
    return frontendMedia;
  }

  public TableAssetsAdapter<Game> getTableAssetAdapter() {
    return getFrontendConnector().getTableAssetAdapter();
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (propertyName.equals(PreferenceNames.PINBALLX_SETTINGS)) {
      getFrontendConnector().initializeConnector();
    }
  }

  /**
   * Some fallback: we use the VPX script metadata if the VPS version data has not been applied.
   */
  private void fillTableInfoWithVpxData(TableInfo tableInfo, @NonNull Game game, @NonNull TableDetails tableDetails, @NonNull AutoFillSettings autoFillSettings) {
    boolean overwrite = autoFillSettings.isOverwrite();
    if (tableInfo != null) {
      if (autoFillSettings.isGameVersion()) {
        if (!StringUtils.isEmpty(tableInfo.getTableVersion()) && (StringUtils.isEmpty(tableDetails.getGameVersion()) || overwrite)) {
          tableDetails.setGameVersion(tableInfo.getTableVersion());
        }
      }

      if (autoFillSettings.isAuthor()) {
        if (!StringUtils.isEmpty(tableInfo.getAuthorName()) && (StringUtils.isEmpty(tableDetails.getAuthor()) || overwrite)) {
          tableDetails.setAuthor(tableInfo.getAuthorName());
        }
      }
    }
  }

  public GameEmulator saveEmulator(GameEmulator emulator) {
    return getFrontendConnector().saveEmulator(emulator);
  }

  public boolean deleteEmulator(int emulatorId) {
    List<Game> gamesByEmulator = getFrontendConnector().getGamesByEmulator(emulatorId);
    // Standalone mode has no frontend whose database is locked, a running table must not be killed
    if (getFrontendType() != FrontendType.Standalone) {
      killFrontend();
    }
    boolean result = getFrontendConnector().deleteEmulator(emulatorId);
    if (result) {
      LOG.info("Sucessfully deleted emulator {}, now deleting Studio game details.", emulatorId);
      for (Game game : gamesByEmulator) {
        GameDetails byPupId = gameDetailsRepositoryService.findByPupId(game.getId());
        if (byPupId != null) {
          gameDetailsRepositoryService.delete(byPupId);
        }
      }
      LOG.info("Studio game details deletion completed, deleted {} games", gamesByEmulator.size());
    }
    return result;
  }

  @Override
  public void afterPropertiesSet() {
    try {
      emulatorService.setFrontendService(this);
      getFrontendConnector().initializeConnector();

      long start = System.currentTimeMillis();
      LOG.info("Initializing emulators");
      emulatorService.reloadEmulators();
      LOG.info("Initial emulator load took {}ms", (System.currentTimeMillis() - start));

      boolean isHeadless = GraphicsEnvironment.isHeadless();
      if (!isHeadless) {
        getFrontendConnector().getFrontendPlayerDisplays();

        List<FrontendPlayerDisplay> displays = getFrontendPlayerDisplays(false);
        LOG.info("########################## Frontend Screen Summary #####################################");
        for (FrontendPlayerDisplay frontendPlayerDisplay : displays) {
          LOG.info(frontendPlayerDisplay.toString());
        }
        LOG.info("######################### /Frontend Screen Summary #####################################");
      }
      preferencesService.addChangeListener(this);
    }
    catch (Exception e) {
      LOG.info("FrontendService initialization failed: {}", e.getMessage(), e);
    }
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }

  private void runDatabaseCleanup() {
    List<Integer> gameIds = getGameIds();
    List<Integer> allPupIds = gameDetailsRepositoryService.findAllPupIds();

    if (gameIds.isEmpty() || allPupIds.isEmpty()) {
      return;
    }

    List<Long> toDelete = new ArrayList<>();
    for (Integer pupId : allPupIds) {
      if (!gameIds.contains(pupId)) {
        toDelete.add(pupId.longValue());
      }
    }
    gameDetailsRepositoryService.deleteByPupId(toDelete);
    LOG.info("Deleted {} orphaned GameDetail entries.", toDelete.size());
  }
}
