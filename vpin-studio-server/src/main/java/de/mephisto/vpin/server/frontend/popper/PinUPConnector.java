package de.mephisto.vpin.server.frontend.popper;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.commons.utils.NirCmd;
import de.mephisto.vpin.connectors.assets.TableAssetsAdapter;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.*;
import de.mephisto.vpin.restclient.frontend.popper.PopperSettings;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.tagging.TaggingUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.competitions.CompetitionIdFactory;
import de.mephisto.vpin.server.frontend.CacheTableAssetsAdapter;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.playlists.Playlist;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.recorder.EmulatorRecorderJob;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.configuration2.INIConfiguration;
import org.apache.commons.configuration2.SubnodeConfiguration;
import de.mephisto.vpin.server.vpx.VpxLaunchOptions;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.awt.event.KeyEvent;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.*;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service("Popper")
public class PinUPConnector implements FrontendConnector, InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(PinUPConnector.class);

  private final static String CURL_COMMAND_POPPER_START = "curl -X POST --data-urlencode \"system=\" http://localhost:" + SystemUtil.getPort() + "/service/popperLaunch";
  private final static String CURL_COMMAND_TABLE_START_LEGACY = "curl -X POST --data-urlencode \"table=[GAMEFULLNAME]\" http://localhost:" + SystemUtil.getPort() + "/service/gameLaunch";
  private final static String CURL_COMMAND_TABLE_START = "curl -X POST --data-urlencode \"table=[GAMEFULLNAME]\" --data-urlencode \"emu=[DIREMU]\" http://localhost:" + SystemUtil.getPort() + "/service/gameLaunch";
  private final static String CURL_COMMAND_TABLE_EXIT_LEGACY = "curl -X POST --data-urlencode \"table=[GAMEFULLNAME]\" http://localhost:" + SystemUtil.getPort() + "/service/gameExit";
  private final static String CURL_COMMAND_TABLE_EXIT = "curl -X POST --data-urlencode \"table=[GAMEFULLNAME]\" --data-urlencode \"emu=[DIREMU]\" http://localhost:" + SystemUtil.getPort() + "/service/gameExit";

  public static final String POST_SCRIPT = "PostScript";
  public static final String LAUNCH_SCRIPT = "LaunchScript";
  public static final int DB_VERSION = 64;
  public static final String IS_FAV = "isFav";
  private static final String DELETE_PLAYLIST_DETAILS_FOR_EMULATOR = "DELETE FROM PlayListDetails WHERE GameID IN (SELECT GameID FROM Games WHERE EMUID = ?)";
  private static final String DELETE_STATS_FOR_EMULATOR = "DELETE FROM GamesStats WHERE GameID IN (SELECT GameID FROM Games WHERE EMUID = ?)";
  public static final String POPPER_DATE_FORMAT = "yyyy-MM-dd HH:mm:ss.SSS";
  public static final String PIN_UP_MENU = "PinUpMenu";
  public String dbFilePath;

  @Autowired
  private SystemService systemService;

  @Autowired
  private PreferencesService preferencesService;

  private PupLauncher pupLauncher;

  private PinUPMediaAccessStrategy pinUPMediaAccessStrategy;

  private int sqlVersion = DB_VERSION;

  private TableAssetsAdapter assetsAdapter;
  private PupEventEmitter pupEventEmitter;

  @Override
  public void reloadCache() {
    //not used yet
  }

  @NonNull
  @Override
  public File getInstallationFolder() {
    return systemService.getPinupInstallationFolder();
  }

  private void initEmulatorScripts(GameEmulator emulator) {
    // the scripts are read and written by "EmuName", the display name may differ or be the name of another emulator
    String emulatorName = emulator.getSafeName();

    String emulatorStartupScript = this.getEmulatorStartupScript(emulatorName);
    checkScript("LaunchScript", emulator, emulatorStartupScript, CURL_COMMAND_TABLE_START, CURL_COMMAND_TABLE_START_LEGACY);

    String emulatorExitScript = this.getEmulatorExitScript(emulatorName);
    checkScript("PostScript", emulator, emulatorExitScript, CURL_COMMAND_TABLE_EXIT, CURL_COMMAND_TABLE_EXIT_LEGACY);

    String startupScript = this.getStartupScript();
    String cleanedStartupScript = removeCallsToOtherPorts(startupScript, CURL_COMMAND_POPPER_START, SystemUtil.getPort());
    if (!cleanedStartupScript.contains(CURL_COMMAND_POPPER_START)) {
      cleanedStartupScript = cleanedStartupScript + "\n" + CURL_COMMAND_POPPER_START + "\n";
    }
    if (!cleanedStartupScript.equals(startupScript)) {
      this.updateStartupScript(cleanedStartupScript);
    }
  }

  private void checkScript(String dbFieldName, GameEmulator emulator, String script, String call, String legacyCall) {
    String updated = removeCallsToOtherPorts(script, call, SystemUtil.getPort());
    updated = removeCallsToOtherPorts(updated, legacyCall, SystemUtil.getPort());
    if (updated.contains(legacyCall)) {
      updated = updated.replace(legacyCall, "").trim();
    }

    if (!updated.contains(call)) {
      updated = updated.trim() + "\n\n" + call;
    }

    if (!updated.equals(script)) {
      this.updateScript(emulator.getSafeName(), dbFieldName, updated);
    }
  }

  /**
   * Removes the lines that only have the given call with another port, written before the port of the server was changed.
   */
  @NonNull
  static String removeCallsToOtherPorts(@NonNull String script, @NonNull String call, int port) {
    String host = "http://localhost:";
    int index = call.indexOf(host + port + "/");
    if (index < 0) {
      return script;
    }
    String before = call.substring(0, index + host.length());
    String after = call.substring(before.length() + String.valueOf(port).length());
    String regex = "(?m)^[ \\t]*" + Pattern.quote(before) + "(?!" + port + "/)\\d+" + Pattern.quote(after) + "[ \\t]*(\\r?\\n|\\z)";
    return script.replaceAll(regex, "");
  }

  /**
   * Connect to a database
   */
  private Connection connect() {
    try {
      String url = "jdbc:sqlite:" + dbFilePath;
      return DriverManager.getConnection(url);
    }
    catch (SQLException e) {
      LOG.error("Failed to connect to sqlite: {}", e.getMessage(), e);
    }
    return null;
  }

  private void disconnect(Connection conn) {
    if (conn != null) {
      try {
        conn.close();
      }
      catch (SQLException e) {
        LOG.error("Error disconnecting from sqlite: {}", e.getMessage());
      }
    }
  }

  @Nullable
  @Override
  public Game getGame(int id) {
    Connection connect = connect();
    Game info = null;
    try {
      PreparedStatement statement = Objects.requireNonNull(connect).prepareStatement(
          "SELECT g.*, s.*, e.Visible as EmuVisible, e.DirGames FROM Games g"
              + " left join Emulators e on g.EMUID=e.EMUID left join GamesStats s on s.GameID = g.GameID where g.GameID = ?");

      statement.setInt(1, id);
      ResultSet rs = statement.executeQuery();
      if (rs.next()) {
        info = createGame(rs);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get game for id '{}': {}", id, e.getMessage(), e);
    }
    finally {
      disconnect(connect);
    }
    return info;
  }

  @Nullable
  public TableDetails getTableDetails(int id) {
    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);

    Connection connect = connect();
    TableDetails manifest = null;
    try {
      PreparedStatement statement = Objects.requireNonNull(connect).prepareStatement("SELECT * FROM Games where GameID = ?");
      statement.setInt(1, id);
      ResultSet rs = statement.executeQuery();
      if (rs.next()) {
        manifest = new TableDetails();
        manifest.setSqlVersion(sqlVersion);

        manifest.setEmulatorId(rs.getInt("EMUID"));
        manifest.setGameName(rs.getString("GameName"));
        manifest.setGameFileName(rs.getString("GameFileName"));
        manifest.setGameDisplayName(rs.getString("GameDisplay"));
        manifest.setGameVersion(rs.getString("GAMEVER"));
        manifest.setDateAdded(getOffsetDateTime(rs, "DateAdded"));
        manifest.setDateModified(getOffsetDateTime(rs, "DateUpdated"));
        manifest.setNotes(rs.getString("Notes"));
        manifest.setGameYear(rs.getInt("GameYear"));
        if (rs.wasNull()) {
          manifest.setGameYear(null);
        }
        String gameType = rs.getString("GameType");
        manifest.setGameType(gameType);

        manifest.setRomName(rs.getString("ROM"));
        manifest.setManufacturer(rs.getString("Manufact"));
        manifest.setNumberOfPlayers(rs.getInt("NumPlayers"));
        if (rs.wasNull()) {
          manifest.setNumberOfPlayers(null);
        }
        manifest.setStatus(rs.getInt("Visible"));
        if (rs.wasNull()) {
          manifest.setStatus(0);
        }
        manifest.setTags(rs.getString("TAGS"));
        manifest.setVolume(rs.getString("sysVolume"));
        manifest.setCategory(rs.getString("Category"));
        manifest.setAuthor(rs.getString("Author"));
        manifest.setLaunchCustomVar(rs.getString("LaunchCustomVar"));
        manifest.setCustom2(rs.getString("CUSTOM2"));
        manifest.setCustom3(rs.getString("CUSTOM3"));
        manifest.setKeepDisplays(rs.getString("GKeepDisplays"));
        manifest.setGameTheme(rs.getString("GameTheme"));
        manifest.setGameRating(rs.getInt("GameRating"));
        if (rs.wasNull()) {
          manifest.setGameRating(null);
        }
        manifest.setDof(rs.getString("DOFStuff"));
        manifest.setIPDBNum(rs.getString("IPDBNum"));
        manifest.setAltRunMode(rs.getString("AltRunMode"));
        manifest.setUrl(rs.getString("WebLinkURL"));
        manifest.setDesignedBy(rs.getString("DesignedBy"));
        manifest.setMediaSearch(rs.getString("MediaSearch"));
        manifest.setSpecial(rs.getString("Special"));

        manifest.setAltLaunchExe(rs.getString("ALTEXE"));

        //check for popper DB update 1.5
        if (sqlVersion >= DB_VERSION) {
          manifest.setWebGameId(rs.getString("WEBGameID"));
          manifest.setRomAlt(rs.getString("ROMALT"));
          manifest.setMod(rs.getInt("ISMOD") == 1);
          manifest.setWebLink2Url(rs.getString("WebLink2URL"));
          manifest.setTourneyId(rs.getString("TourneyID"));
          manifest.setCustom4(rs.getString("CUSTOM4"));
          manifest.setCustom5(rs.getString("CUSTOM5"));
        }

        // add mapped field
        if (!StringUtils.isEmpty(serverSettings.getMappingHsFileName())) {
          manifest.setHsFilename(rs.getString(serverSettings.getMappingHsFileName()));
        }
      }
      rs.close();
      statement.close();

      if (manifest != null) {
        loadStats(connect, manifest, id);

        if (manifest.isPopper15()) {
          loadGameExtras(connect, manifest, id);
        }
      }
    }
    catch (SQLException e) {
      LOG.error("Failed to get game for id '{}': {}", id, e.getMessage(), e);
    }
    finally {
      disconnect(connect);
    }
    return manifest;
  }

  public void updateTableFileUpdated(int id) {
    Connection connect = this.connect();
    try {
      String stmt = "UPDATE Games SET DateFileUpdated=? WHERE GameID=?";
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement(stmt);

      DateTimeFormatter dtf = DateTimeFormatter.ofPattern(POPPER_DATE_FORMAT);
      String ts = dtf.format(OffsetDateTime.now());
      preparedStatement.setObject(1, ts);
      preparedStatement.setInt(2, id);

      preparedStatement.executeUpdate();
      preparedStatement.close();
    }
    catch (Exception e) {
      LOG.error("Failed to save table details: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  public TableDetails saveTableDetails(int id, TableDetails tableDetails) {
    Connection connect = this.connect();
    try {
      StringBuilder stmtBuilder = new StringBuilder("UPDATE Games SET ");
      List<Object> params = new ArrayList<>();

      stmtBuilder.append("'EMUID' = ?, ");
      params.add(tableDetails.getEmulatorId());
      stmtBuilder.append("'GameName' = ?, ");
      params.add(tableDetails.getGameName());
      stmtBuilder.append("'GameDisplay' = ?, ");
      params.add(tableDetails.getGameDisplayName());
      stmtBuilder.append("'GameFileName' = ?, ");
      params.add(tableDetails.getGameFileName());
      stmtBuilder.append("'GameTheme' = ?, ");
      params.add(tableDetails.getGameTheme());
      stmtBuilder.append("'Notes' = ?, ");
      params.add(tableDetails.getNotes());
      stmtBuilder.append("'GameYear' = ?, ");
      params.add(tableDetails.getGameYear());
      stmtBuilder.append("'ROM' = ?, ");
      params.add(tableDetails.getRomName());
      stmtBuilder.append("'Manufact' = ?, ");
      params.add(tableDetails.getManufacturer());
      stmtBuilder.append("'NumPlayers' = ?, ");
      params.add(tableDetails.getNumberOfPlayers());
      stmtBuilder.append("'TAGS' = ?, ");
      params.add(tableDetails.getTags() != null ? tableDetails.getTags() : "");
      stmtBuilder.append("'Category' = ?, ");
      params.add(tableDetails.getCategory() != null ? tableDetails.getCategory() : "");
      stmtBuilder.append("'Author' = ?, ");
      params.add(tableDetails.getAuthor() != null ? tableDetails.getAuthor() : "");
      stmtBuilder.append("'sysVolume' = ?, ");
      params.add(tableDetails.getVolume());
      stmtBuilder.append("'LaunchCustomVar' = ?, ");
      params.add(tableDetails.getLaunchCustomVar());
      stmtBuilder.append("'GKeepDisplays' = ?, ");
      params.add(tableDetails.getKeepDisplays());
      stmtBuilder.append("'GameRating' = ?, ");
      params.add(tableDetails.getGameRating());
      stmtBuilder.append("'ALTEXE' = ?, ");
      params.add(tableDetails.getAltLaunchExe());
      stmtBuilder.append("'GameType' = ?, ");
      params.add(tableDetails.getGameType() != null ? tableDetails.getGameType() : "");
      stmtBuilder.append("'GAMEVER' = ?, ");
      params.add(tableDetails.getGameVersion());
      stmtBuilder.append("'DOFStuff' = ?, ");
      params.add(tableDetails.getDof());
      stmtBuilder.append("'IPDBNum' = ?, ");
      params.add(tableDetails.getIPDBNum() != null ? tableDetails.getIPDBNum() : "");
      stmtBuilder.append("'AltRunMode' = ?, ");
      params.add(tableDetails.getAltRunMode() != null ? tableDetails.getAltRunMode() : "");
      stmtBuilder.append("'WebLinkURL' = ?, ");
      params.add(tableDetails.getUrl());
      stmtBuilder.append("'DesignedBy' = ?, ");
      params.add(tableDetails.getDesignedBy());
      stmtBuilder.append("'Visible' = ?, ");
      params.add(tableDetails.getStatus());
      stmtBuilder.append("'CUSTOM2' = ?, ");
      params.add(tableDetails.getCustom2());
      stmtBuilder.append("'CUSTOM3' = ?, ");
      params.add(tableDetails.getCustom3());
      stmtBuilder.append("'MediaSearch' = ?, ");
      params.add(tableDetails.getMediaSearch() != null ? tableDetails.getMediaSearch() : "");
      stmtBuilder.append("'Special' = ?, ");
      params.add(tableDetails.getSpecial());

      //check for popper DB update 1.5
      if (sqlVersion >= DB_VERSION) {
        stmtBuilder.append("'WEBGameID' = ?, ");
        params.add(tableDetails.getWebGameId());
        stmtBuilder.append("'ROMALT' = ?, ");
        params.add(tableDetails.getRomAlt());
        stmtBuilder.append("'ISMOD' = ?, ");
        params.add(tableDetails.isMod());
        stmtBuilder.append("'WebLink2URL' = ?, ");
        params.add(tableDetails.getWebLink2Url());
        stmtBuilder.append("'TourneyID' = ?, ");
        params.add(tableDetails.getTourneyId());
        stmtBuilder.append("'CUSTOM4' = ?, ");
        params.add(tableDetails.getCustom4());
        stmtBuilder.append("'CUSTOM5' = ?, ");
        params.add(tableDetails.getCustom5());

        importGameExtraValues(connect, id, tableDetails.getExtraLog(), tableDetails.getExtraNotes(), tableDetails.getExtraPlayLog(), tableDetails.getExtraDetails());
      }

      stmtBuilder.append("DateUpdated=? WHERE GameID=?");

      String stmt = stmtBuilder.toString();
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement(stmt);
      int index = 1;
      for (Object param : params) {
        preparedStatement.setObject(index, param);
        index++;
      }

      DateTimeFormatter dtf = DateTimeFormatter.ofPattern(POPPER_DATE_FORMAT);
      String ts = dtf.format(OffsetDateTime.now());

      preparedStatement.setObject(index, ts);
      index++;

      preparedStatement.setInt(index, id);
      preparedStatement.executeUpdate();
      preparedStatement.close();
    }
    catch (Exception e) {
      LOG.error("Failed to save table details: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }

    return getTableDetails(id);
  }

  @Override
  public void vpsLink(int gameId, String extTableId, String extTableVersionId) {
    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);

    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("UPDATE Games SET "
          + "'" + serverSettings.getMappingVpsTableId() + "'=?, "
          + "'" + serverSettings.getMappingVpsTableVersionId() + "'=?, "
          + "DateUpdated=? WHERE GameID=?");
      int index = 1;
      preparedStatement.setString(index++, extTableId);
      preparedStatement.setString(index++, extTableVersionId);

      DateTimeFormatter dtf = DateTimeFormatter.ofPattern(POPPER_DATE_FORMAT);
      String ts = dtf.format(OffsetDateTime.now());
      preparedStatement.setObject(index++, ts);

      preparedStatement.setInt(index++, gameId);

      preparedStatement.executeUpdate();
      preparedStatement.close();
      LOG.info("Update Game with VPS link information.");
    }
    catch (Exception e) {
      LOG.error("Failed to Game with VPS Link: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  @Nullable
  @Override
  public Game getGameByFilename(int emulatorId, String filename) {
    Connection connect = this.connect();
    Game info = null;
    try {
      String gameName = filename.replaceAll("'", "''");
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery(
          "SELECT g.*, s.*, e.Visible as EmuVisible, e.DirGames FROM Games g"
              + " left join Emulators e on g.EMUID=e.EMUID left join GamesStats s on s.GameID = g.GameID "
              + " where g.EMUID = " + emulatorId
              + " and (g.GameFileName = '" + gameName + "' OR g.GameFileName LIKE '%\\" + gameName + "');");
      while (rs.next()) {
        info = createGame(rs);
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read game by filename '{}': {}", filename, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return info;
  }

  @NonNull
  public List<Game> getGamesByEmulator(int emulatorId) {
    long start = System.currentTimeMillis();
    Connection connect = this.connect();
    List<Game> result = new ArrayList<>();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery(
          "SELECT g.*, s.*, e.Visible as EmuVisible, e.DirGames FROM Games g"
              + " left join Emulators e on g.EMUID=e.EMUID left join GamesStats s on s.GameID = g.GameID"
              + " where g.EMUID = " + emulatorId);
      while (rs.next()) {
        result.add(createGame(rs));
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read game by emulatorId '{}': {}", emulatorId, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
      LOG.info("Game fetch for emulatorId '{}' took {}ms.", emulatorId, System.currentTimeMillis() - start);
    }
    return result;
  }

  @NonNull
  @Override
  public List<Game> getGamesByFilename(String filename) {
    Connection connect = this.connect();
    List<Game> result = new ArrayList<>();
    try {
      String gameName = filename.replaceAll("'", "''");
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery(
          "SELECT g.*, s.*, e.Visible as EmuVisible, e.DirGames FROM Games g"
              + " left join Emulators e on g.EMUID=e.EMUID left join GamesStats s on s.GameID = g.GameID"
              + " where GameFileName LIKE '%" + gameName + "%';");
      while (rs.next()) {
        Game game = createGame(rs);
        result.add(game);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read game by filename '{}': {}", filename, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return result;
  }

  @NonNull
  @Override
  public List<Integer> getCompetedGamesIds(@NonNull CompetitionType competitionType) {
    Connection connect = this.connect();
    List<Integer> result = new ArrayList<>();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery(
          "SELECT g.GameID FROM Games g where g.TourneyID LIKE '%" + competitionType.name() + "%';");
      while (rs.next()) {
        int id = rs.getInt("GameID");
        result.add(id);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read games by competition type '{}': {}", competitionType, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return result;
  }

  @Nullable
  @Override
  public Game getGameByName(int emulatorId, String gameName) {
    Connection connect = this.connect();
    Game info = null;
    try {
      gameName = gameName.replaceAll("'", "''");
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery(
          "SELECT g.*, s.*, e.Visible as EmuVisible, e.DirGames FROM Games g"
              + " left join Emulators e on g.EMUID=e.EMUID left join GamesStats s on s.GameID = g.GameID"
              + " where g.EMUID = " + emulatorId
              + " and GameName = '" + gameName + "';");
      while (rs.next()) {
        info = createGame(rs);
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read game by gameName '{}': {}", gameName, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return info;
  }

  @Nullable
  @Override
  public Game getGameByDisplayName(int emulatorId, String gameName) {
    Connection connect = this.connect();
    Game info = null;
    try {
      gameName = gameName.replaceAll("'", "''");
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery(
          "SELECT g.*, s.*, e.Visible as EmuVisible, e.DirGames FROM Games g"
              + " left join Emulators e on g.EMUID=e.EMUID left join GamesStats s on s.GameID = g.GameID"
              + " where g.EMUID = " + emulatorId
              + " and GameDisplay = '" + gameName + "';");
      while (rs.next()) {
        info = createGame(rs);
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read game by gameName '{}': {}", gameName, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return info;
  }

  @NonNull
  public String getStartupScript() {
    String script = null;
    Connection connect = this.connect();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM GlobalSettings;");
      rs.next();
      script = rs.getString("StartupBatch");
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read startup script: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }

    if (script == null) {
      script = "";
    }
    return script;
  }

  public boolean isSystemVolumeControlled() {
    boolean systemVolumeControlled = false;
    Connection connect = this.connect();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM GlobalSettings;");
      rs.next();
      int on = rs.getInt("SYSVOLUME");
      systemVolumeControlled = (on != -1);
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to sysvolume setting: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return systemVolumeControlled;
  }

  public int getVersion() {
    int version = -1;
    Connection connect = this.connect();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM GlobalSettings;");
      rs.next();
      version = rs.getInt("SQLVersion");
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.warn("Failed to PinUP Popper Database version: {}, using legacy database schema.", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return version;
  }

  public void updateStartupScript(@NonNull String content) {
    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("UPDATE GlobalSettings SET 'StartupBatch'=?");
      preparedStatement.setString(1, content);
      preparedStatement.executeUpdate();
      preparedStatement.close();
      LOG.info("Update of startup script successful.");
    }
    catch (Exception e) {
      LOG.error("Failed to update startup script script: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  @Override
  public PopperSettings getSettings() {
    Connection connect = connect();
    PopperSettings settings = null;
    try {
      PreparedStatement statement = Objects.requireNonNull(connect).prepareStatement("SELECT * FROM GlobalSettings");
      ResultSet rs = statement.executeQuery();
      if (rs.next()) {
        String optionString = rs.getString("GlobalOptions");
        String gobalMediaDir = rs.getString("GlobalMediaDir");
        settings = new PopperSettings();
        settings.setGlobalMediaDir(gobalMediaDir);
        settings.setScriptData(optionString);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed get custom settings: {}", e.getMessage(), e);
    }
    finally {
      disconnect(connect);
    }
    return settings;
  }

  public void saveSettings(@NonNull Map<String, Object> data) {
    Connection connect = this.connect();
    try {
      PopperSettings options = JsonSettings.objectMapper.convertValue(data, PopperSettings.class);
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("UPDATE GlobalSettings SET 'GlobalOptions'=?, 'GlobalMediaDir'=?");
      preparedStatement.setString(1, options.toString());
      preparedStatement.setString(2, options.getGlobalMediaDir());
      preparedStatement.executeUpdate();
      preparedStatement.close();
      LOG.info("Updated of custom options");
    }
    catch (Exception e) {
      LOG.error("Failed to update custom options: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  @Override
  public void setPupPackEnabled(@NonNull Game game, boolean enable) {
    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement;
      if (enable) {
        preparedStatement = Objects.requireNonNull(connect).prepareStatement("UPDATE Games SET 'ROM'=?, 'LaunchCustomVar'='' WHERE GameID=?");
        preparedStatement.setString(1, game.getRom());
        preparedStatement.setInt(2, game.getId());
      }
      else {
        preparedStatement = Objects.requireNonNull(connect).prepareStatement("UPDATE Games SET 'LaunchCustomVar'='HIDEPUP' WHERE GameID=?");
        preparedStatement.setInt(1, game.getId());
      }
      preparedStatement.executeUpdate();
      preparedStatement.close();
      LOG.info("Updated of LaunchCustomVar of \"{}\" to \"{}\"", game, enable ? "" : "HIDEPUP");
    }
    catch (Exception e) {
      LOG.error("Failed to update \"LaunchCustomVar\": {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

//  @Nullable
//  public boolean isPupPackDisabled(@NonNull Game game) {
//    String effectiveRom = game.getRom();
//    if (StringUtils.isEmpty(effectiveRom)) {
//      return false;
//    }
//
//    Connection connect = this.connect();
//    try {
//      PreparedStatement statement = Objects.requireNonNull(connect).prepareStatement("SELECT * FROM Games where GameID = ?");
//      statement.setInt(1, game.getId());
//      ResultSet rs = statement.executeQuery();
//      String rom = null;
//      String custom = null;
//      if (rs.next()) {
//        rom = rs.getString("ROM");
//        custom = rs.getString("LaunchCustomVar");
//        return rom != null && !StringUtils.isEmpty(custom) && custom.equals("HIDEPUP");
//      }
//      rs.close();
//      statement.close();
//    }
//    catch (SQLException e) {
//      LOG.error("Failed to read \"LaunchCustomVar\": " + e.getMessage(), e);
//    }
//    finally {
//      this.disconnect(connect);
//    }
//    return false;
//  }

  @Override
  public File getDisplayConfigFile() {
    return new File(getInstallationFolder(), "PinUpPlayer.ini");
  }

  @Override
  public boolean isDisplayEditingSupported() {
    return true;
  }

  @Override
  public void updateFrontendPlayerDisplay(@NonNull FrontendPlayerDisplay display, @NonNull MonitorInfo monitor, boolean fullscreen) throws IOException {
    File ini = getDisplayConfigFile();
    if (!ini.isFile()) {
      throw new IllegalStateException("The file " + ini.getAbsolutePath() + " does not exist.");
    }
    Map<String, String> values = new LinkedHashMap<>();
    values.put("ScreenXPos", String.valueOf(display.getX()));
    values.put("ScreenYPos", String.valueOf(display.getY()));
    values.put("ScreenWidth", String.valueOf(display.getWidth()));
    values.put("ScreenHeight", String.valueOf(display.getHeight()));
    if (VpxIni.setValues(ini, display.getTechnicalName(), values)) {
      LOG.info("Set [{}] {} in {}", display.getTechnicalName(), values, ini.getAbsolutePath());
    }
  }

  @Override
  public List<FrontendPlayerDisplay> getFrontendPlayerDisplays() {
    List<FrontendPlayerDisplay> result = new ArrayList<>();
    try {
      INIConfiguration iniConfiguration = new INIConfiguration();
      iniConfiguration.setCommentLeadingCharsUsedInInput(";");
      iniConfiguration.setSeparatorUsedInOutput("=");
      iniConfiguration.setSeparatorUsedInInput("=");

      File ini = new File(getInstallationFolder(), "PinUpPlayer.ini");
      if (!ini.exists()) {
        LOG.error("Failed to find \"{}\", no display info found.", ini.getAbsolutePath());
        return result;
      }

      List<String> rawLines = Files.readAllLines(ini.toPath());
      String cleaned = rawLines.stream()
          .map(line -> {
            if (line.contains("#")) {
              line = line.substring(0, line.indexOf('#')).trim();
            }
            return line;
          })
          .collect(Collectors.joining("\n"));

      StringReader stringReader = new StringReader(cleaned);
      try {
        iniConfiguration.read(stringReader);
      }
      finally {
        stringReader.close();
      }

      Map<String, String> sectionMappings = new HashMap<>();
      sectionMappings.put("INFO", "Topper");
      sectionMappings.put("INFO1", "DMD");
      sectionMappings.put("INFO2", "BackGlass");
      sectionMappings.put("INFO3", "PlayField");
      sectionMappings.put("INFO4", "Music");
      sectionMappings.put("INFO5", "Apron/FullDMD");
      sectionMappings.put("INFO6", "GameSelect");
      sectionMappings.put("INFO7", "Loading");
      sectionMappings.put("INFO8", VPinScreen.Other2.name());
      sectionMappings.put("INFO9", VPinScreen.GameInfo.name());
      sectionMappings.put("INFO10", VPinScreen.GameHelp.name());

      Set<String> sections = iniConfiguration.getSections();
      for (String section : sections) {
        if (section != null && section.contains("INFO")) {
          try {
            FrontendPlayerDisplay display = new FrontendPlayerDisplay();
            SubnodeConfiguration sectionNode = iniConfiguration.getSection(section);
            String name = sectionMappings.get(section);
            if (name != null) {
              display.setTechnicalName(section);
              display.setName(name);
              display.setScreen(VPinScreen.valueOfScreen(name));
              display.setX(sectionNode.getInt("ScreenXPos", 0));
              display.setY(sectionNode.getInt("ScreenYPos", 0));
              display.setWidth(sectionNode.getInt("ScreenWidth", 0));
              display.setHeight(sectionNode.getInt("ScreenHeight", 0));
              display.setRotation(sectionNode.getInt("ScreenRotation", 0));
              result.add(display);
            }
            else {
              LOG.warn("Unsupported PinUP display for section '{}', display has been skipped.", section);
            }
          }
          catch (Exception e) {
            LOG.error("Failed to create PinUPPlayerDisplay: {}", e.getMessage());
          }
        }
      }

      LOG.info("Loaded {} PinUPPlayer displays.", result.size());
    }
    catch (Exception e) {
      LOG.error("Failed to get player displays: {}", e.getMessage(), e);
    }
    return result;
  }

  /**
   * Creates a new entry in the PinUP Popper database.
   * Returns the id of the new entry.
   *
   * @return the generated game id.
   */
  public int importGame(@NonNull TableDetails tableDetails) {
    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("INSERT INTO Games (EMUID, GameName, GameFileName, GameDisplay, Visible, LaunchCustomVar, DateAdded, DateFileUpdated, " +
          "Author, TAGS, Category, MediaSearch, IPDBNum, AltRunMode, GAMEVER, GameType, GameTheme, GameYear, Manufact, GKeepDisplays, NumPlayers, Notes, ROM) " +
          "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS);
      preparedStatement.setInt(1, tableDetails.getEmulatorId());
      preparedStatement.setString(2, tableDetails.getGameName());
      preparedStatement.setString(3, tableDetails.getGameFileName());
      preparedStatement.setString(4, tableDetails.getGameDisplayName());
      preparedStatement.setInt(5, 1);
      preparedStatement.setString(6, tableDetails.getLaunchCustomVar() != null ? tableDetails.getLaunchCustomVar() : "");

      DateTimeFormatter dtf = DateTimeFormatter.ofPattern(POPPER_DATE_FORMAT);
      String ts = dtf.format(OffsetDateTime.now());
      preparedStatement.setString(7, ts);
      preparedStatement.setString(8, tableDetails.getDateModified() != null ? dtf.format(tableDetails.getDateModified()) : dtf.format(OffsetDateTime.now()));

      preparedStatement.setString(9, tableDetails.getAuthor());
      preparedStatement.setString(10, tableDetails.getTags());
      preparedStatement.setString(11, tableDetails.getCategory());
      preparedStatement.setString(12, "");
      preparedStatement.setString(13, "");
      preparedStatement.setString(14, tableDetails.getAltRunMode());
      preparedStatement.setString(15, tableDetails.getGameVersion());
      preparedStatement.setString(16, tableDetails.getGameType());
      preparedStatement.setString(17, tableDetails.getGameTheme());
      preparedStatement.setInt(18, tableDetails.getGameYear() != null ? tableDetails.getGameYear() : 0);
      preparedStatement.setString(19, tableDetails.getManufacturer());
      preparedStatement.setString(20, tableDetails.getKeepDisplays());
      preparedStatement.setInt(21, tableDetails.getNumberOfPlayers() != null ? tableDetails.getNumberOfPlayers() : 0);
      preparedStatement.setString(22, tableDetails.getNotes());
      preparedStatement.setString(23, tableDetails.getRomName());

      preparedStatement.executeUpdate();


      LOG.info("Added game entry for '{}', file name '{}', emulator {}", tableDetails.getGameName(), tableDetails.getGameFileName(), tableDetails.getEmulatorId());
      try (ResultSet keys = preparedStatement.getGeneratedKeys()) {
        if (keys.next()) {
          int gameId = keys.getInt(1);
          //create the stats row right away, otherwise custom SQL playlists joining GamesStats won't find the game until it is played
          createStats(connect, gameId);
          return gameId;
        }
        //Move this to AFTER we get the id
        preparedStatement.close();
      }
      catch (SQLException e) {
        LOG.error("Failed to add game entry for '{}', file name '{}', emulator {}", tableDetails.getGameName(), tableDetails.getGameFileName(), tableDetails.getEmulatorId());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to update game table: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return -1;
  }

  @Override
  public boolean deleteGame(int id) {
    deleteFromPlaylists(id);
    deleteFromGames(id);
    deleteStats(id);
    return true;
  }

  private void deleteFromGames(int gameId) {
    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("DELETE FROM Games where GameID = ?");
      preparedStatement.setInt(1, gameId);
      preparedStatement.executeUpdate();
      preparedStatement.close();

      LOG.info("Deleted game entry with id {}", gameId);
    }
    catch (Exception e) {
      LOG.error("Failed to update game table: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  /**
   * Creates an empty GamesStats row for the given game, unless one exists already.
   * GamesStats.GameID has no unique constraint, so the existence check is part of the statement.
   */
  private void createStats(@NonNull Connection connect, int gameId) {
    try (PreparedStatement preparedStatement = connect.prepareStatement(
        "INSERT INTO GamesStats (GameID, NumberPlays, TimePlayedSecs) SELECT ?, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM GamesStats WHERE GameID = ?)")) {
      preparedStatement.setInt(1, gameId);
      preparedStatement.setInt(2, gameId);
      preparedStatement.executeUpdate();
    }
    catch (SQLException e) {
      LOG.error("Failed to create game stats entry for game {}: {}", gameId, e.getMessage(), e);
    }
  }

  @Override
  public void copyStats(int sourceGameId, int targetGameId) {
    Connection connect = this.connect();
    try {
      createStats(Objects.requireNonNull(connect), targetGameId);
      try (PreparedStatement preparedStatement = connect.prepareStatement(
          "UPDATE GamesStats SET (LastPlayed, NumberPlays, TimePlayedSecs) = " +
              "(SELECT LastPlayed, NumberPlays, TimePlayedSecs FROM GamesStats WHERE GameID = ? ORDER BY UniqueID LIMIT 1) " +
              "WHERE GameID = ? AND EXISTS (SELECT 1 FROM GamesStats WHERE GameID = ?)")) {
        preparedStatement.setInt(1, sourceGameId);
        preparedStatement.setInt(2, targetGameId);
        preparedStatement.setInt(3, sourceGameId);
        int updated = preparedStatement.executeUpdate();
        LOG.info("Copied game stats from game {} to game {} ({} rows updated)", sourceGameId, targetGameId, updated);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy game stats from game {} to game {}: {}", sourceGameId, targetGameId, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  @Override
  public void restoreStats(int gameId, @Nullable Integer numberPlays, @Nullable OffsetDateTime lastPlayed) {
    if (numberPlays == null && lastPlayed == null) {
      return;
    }
    Connection connect = this.connect();
    try {
      createStats(Objects.requireNonNull(connect), gameId);
      try (PreparedStatement preparedStatement = connect.prepareStatement("UPDATE GamesStats SET NumberPlays = ?, LastPlayed = ? WHERE GameID = ?")) {
        preparedStatement.setInt(1, numberPlays != null ? numberPlays : 0);
        if (lastPlayed != null) {
          DateTimeFormatter dtf = DateTimeFormatter.ofPattern(POPPER_DATE_FORMAT);
          preparedStatement.setString(2, dtf.format(lastPlayed.atZoneSameInstant(ZoneId.systemDefault())));
        }
        else {
          preparedStatement.setNull(2, Types.VARCHAR);
        }
        preparedStatement.setInt(3, gameId);
        preparedStatement.executeUpdate();
        LOG.info("Restored game stats for game {}: {} plays, last played {}", gameId, numberPlays, lastPlayed);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to restore game stats for game {}: {}", gameId, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  @Override
  public void transferGameData(int sourceGameId, int targetGameId) {
    Connection connect = this.connect();
    try {
      Objects.requireNonNull(connect).setAutoCommit(false);
      try {
        createStats(connect, targetGameId);
        //the sum: the target may be an existing entry that has been played already, a new one has no plays
        int stats = executeUpdate(connect, "UPDATE GamesStats SET " +
            "NumberPlays = COALESCE(NumberPlays, 0) + (SELECT COALESCE(SUM(NumberPlays), 0) FROM GamesStats WHERE GameID = ?1), " +
            "TimePlayedSecs = COALESCE(TimePlayedSecs, 0) + (SELECT COALESCE(SUM(TimePlayedSecs), 0) FROM GamesStats WHERE GameID = ?1), " +
            "LastPlayed = NULLIF(MAX(COALESCE(LastPlayed, ''), (SELECT COALESCE(MAX(LastPlayed), '') FROM GamesStats WHERE GameID = ?1)), '') " +
            "WHERE UniqueID = (SELECT MIN(UniqueID) FROM GamesStats WHERE GameID = ?2)", sourceGameId, targetGameId);

        //playlists that have both games already: only the favorite flag can get lost
        executeUpdate(connect, "UPDATE PlayListDetails SET " + IS_FAV + " = MAX(COALESCE(" + IS_FAV + ", 0), " +
            "(SELECT COALESCE(MAX(s." + IS_FAV + "), 0) FROM PlayListDetails s WHERE s.GameID = ?1 AND s.PlayListID = PlayListDetails.PlayListID)) " +
            "WHERE GameID = ?2", sourceGameId, targetGameId);
        int playlists = executeUpdate(connect, "UPDATE PlayListDetails SET GameID = ?2 WHERE GameID = ?1 AND PlayListID NOT IN " +
            "(SELECT PlayListID FROM PlayListDetails WHERE GameID = ?2)", sourceGameId, targetGameId);

        executeUpdate(connect, "UPDATE Games SET DateAdded = (SELECT DateAdded FROM Games WHERE GameID = ?1) " +
            "WHERE GameID = ?2 AND EXISTS (SELECT 1 FROM Games WHERE GameID = ?1 AND COALESCE(DateAdded, '') <> '')", sourceGameId, targetGameId);
        connect.commit();
        LOG.info("Transferred the frontend data from game {} to game {} ({} stats, {} playlist entries)", sourceGameId, targetGameId, stats, playlists);
      }
      catch (SQLException e) {
        connect.rollback();
        throw e;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to transfer the frontend data from game {} to game {}: {}", sourceGameId, targetGameId, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  /**
   * Executes a statement with the source game id as first and the target game id as second parameter.
   */
  private static int executeUpdate(@NonNull Connection connect, @NonNull String sql, int sourceGameId, int targetGameId) throws SQLException {
    try (PreparedStatement statement = connect.prepareStatement(sql)) {
      statement.setInt(1, sourceGameId);
      statement.setInt(2, targetGameId);
      return statement.executeUpdate();
    }
  }

  @Override
  @NonNull
  public List<Playlist> getSqlPlaylistsToExtend(int sourceEmulatorId, int targetEmulatorId) {
    List<Playlist> result = new ArrayList<>();
    Connection connect = this.connect();
    try (Statement statement = Objects.requireNonNull(connect).createStatement();
         ResultSet rs = statement.executeQuery("SELECT PlayListID, PlayName, PlayListSQL FROM PlayLists WHERE PlayListType = 1 ORDER BY PlayListID")) {
      while (rs.next()) {
        String sql = rs.getString("PlayListSQL");
        if (!Objects.equals(sql, PlaylistSql.addEmulator(sql, sourceEmulatorId, targetEmulatorId))) {
          Playlist playlist = new Playlist();
          playlist.setId(rs.getInt("PlayListID"));
          playlist.setName(rs.getString("PlayName"));
          playlist.setSqlPlayList(true);
          playlist.setPlayListSQL(sql);
          result.add(playlist);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read the SQL playlists: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return result;
  }

  @Override
  public void extendSqlPlaylists(int sourceEmulatorId, int targetEmulatorId) {
    List<Playlist> playlists = getSqlPlaylistsToExtend(sourceEmulatorId, targetEmulatorId);
    if (playlists.isEmpty()) {
      return;
    }
    Connection connect = this.connect();
    //only the query: savePlaylist(..) resets the columns Studio does not know
    try (PreparedStatement statement = Objects.requireNonNull(connect).prepareStatement("UPDATE PlayLists SET PlayListSQL = ? WHERE PlayListID = ?")) {
      for (Playlist playlist : playlists) {
        String sql = PlaylistSql.addEmulator(playlist.getPlayListSQL(), sourceEmulatorId, targetEmulatorId);
        statement.setString(1, sql);
        statement.setInt(2, playlist.getId());
        statement.executeUpdate();
        LOG.info("Added emulator {} to the query of playlist \"{}\", old: [{}], new: [{}]", targetEmulatorId, playlist.getName(), playlist.getPlayListSQL(), sql);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to extend the SQL playlists: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  private void deleteStats(int gameId) {
    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("DELETE FROM GamesStats where GameID = ?");
      preparedStatement.setInt(1, gameId);
      preparedStatement.executeUpdate();
      preparedStatement.close();

      LOG.info("Deleted game stats entry with id {}", gameId);
    }
    catch (Exception e) {
      LOG.error("Failed to update game stats table: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }


  @NonNull
  public Playlist clearPlaylist(int id) {
    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("DELETE FROM PlayListDetails WHERE PlayListID = ?");
      preparedStatement.setInt(1, id);
      preparedStatement.executeUpdate();
      preparedStatement.close();
      LOG.info("Cleared playlist {}", id);
    }
    catch (SQLException e) {
      LOG.error("Failed to update playlist details: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return getPlaylist(id);
  }

  @NonNull
  public Playlist getPlaylist(int id) {
    if (id == PlaylistRepresentation.PLAYLIST_FAVORITE_ID || id == PlaylistRepresentation.PLAYLIST_GLOBALFAV_ID) {
      // the virtual fav playlists are aggregated across all playlists, so resolve them via the bulk path
      return getPlaylists().stream()
          .filter(p -> p.getId() == id)
          .findFirst()
          .orElseGet(id == PlaylistRepresentation.PLAYLIST_FAVORITE_ID ? this::getFavsPlaylist : this::getGlobalFavsPlaylist);
    }
    // else

    Playlist playlist = new Playlist();
    Connection connect = this.connect();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM Playlists WHERE PlayListID = " + id + ";");
      while (rs.next()) {
        playlist = createPlaylist(rs, null, null);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get playlist: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return playlist;
  }

  @NonNull
  public Playlist getPlaylistTree() {
    List<Playlist> result = new ArrayList<>();
    List<Playlist> playLists = getPlaylists().stream().filter(p -> p.getId() >= 0).toList();
    Playlist root = playLists.stream().filter(p -> p.getParentId() == -1).findFirst().get();
    result.add(root);
    buildPlaylistTree(root);
    return root;
  }

  private void buildPlaylistTree(Playlist parent) {
    List<Playlist> children = getPlaylistChildren(parent.getId());
    for (Playlist playList : children) {
      parent.getChildren().add(playList);
      buildPlaylistTree(playList);
    }
  }

  @NonNull
  private List<Playlist> getPlaylistChildren(long parentId) {
    Connection connect = this.connect();
    List<Playlist> result = new ArrayList<>();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM Playlists WHERE PlayListParent = " + parentId);
      while (rs.next()) {
        Playlist playlist = createPlaylist(rs, null, null);
        result.add(playlist);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get playlist: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    Collections.sort(result, Comparator.comparingInt(Playlist::getDisplayOrder));
    return result;
  }

  @NonNull
  public List<Playlist> getPlaylists() {
    Connection connect = this.connect();
    List<Playlist> result = new ArrayList<>();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM Playlists;");

      Playlist favsPlaylist = getFavsPlaylist();
      Playlist globalFavsPlaylist = getGlobalFavsPlaylist();

      result.add(favsPlaylist);
      result.add(globalFavsPlaylist);

      while (rs.next()) {
        Playlist playlist = createPlaylist(rs, globalFavsPlaylist, favsPlaylist);
        result.add(playlist);
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get playlist: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }

    Collections.sort(result, Comparator.comparingInt(Playlist::getDisplayOrder));
    return result;
  }

  private Playlist getGlobalFavsPlaylist() {
    Playlist globalFavsPlaylist = new Playlist();
    globalFavsPlaylist.setId(PlaylistRepresentation.PLAYLIST_GLOBALFAV_ID);
    globalFavsPlaylist.setName("Global Favorites");
    return globalFavsPlaylist;
  }

  private Playlist getFavsPlaylist() {
    Playlist favsPlaylist = new Playlist();
    favsPlaylist.setId(PlaylistRepresentation.PLAYLIST_FAVORITE_ID);
    favsPlaylist.setName("Playlist Favorites");
    return favsPlaylist;
  }


  private Map<Integer, PlaylistGame> updateSQLPlaylist(Playlist playlist, String sql, Map<Integer, PlaylistGame> playlistGameMap) {
    if (StringUtils.isEmpty(sql)) {
      return playlistGameMap;
    }

    //fetch the ids of tables applicable for this playlist
    List<Integer> sqlPlaylistIds = getGameIdsFromSqlPlaylist(playlist, sql);
    Map<Integer, PlaylistGame> updated = new HashMap<>();
    for (Integer gameId : sqlPlaylistIds) {
      if (playlistGameMap.containsKey(gameId)) {
        playlistGameMap.get(gameId).setPlayed(true);
        updated.put(gameId, playlistGameMap.get(gameId));
      }
      else {
        PlaylistGame playlistGame = new PlaylistGame();
        playlistGame.setId(gameId);
        playlistGame.setPlayed(false);
        playlistGame.setFav(false);
        playlistGame.setGlobalFav(false);
        updated.put(gameId, playlistGame);
      }
    }
    return updated;
  }

  public void addToPlaylist(int playlistId, int gameId, int favMode) {
    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("INSERT INTO PlayListDetails (PlayListID, GameID, Visible, DisplayOrder, NumPlayed, " + IS_FAV + ") VALUES (?,?,?,?,?,?)");
      preparedStatement.setInt(1, playlistId);
      preparedStatement.setInt(2, gameId);
      preparedStatement.setInt(3, 1);
      preparedStatement.setInt(4, 0);
      preparedStatement.setInt(5, 0);
      preparedStatement.setInt(6, favMode);
      preparedStatement.executeUpdate();
      preparedStatement.close();

      LOG.info("Added game {} to playlist {}", gameId, playlistId);
    }
    catch (SQLException e) {
      LOG.error("Failed to update playlist details: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  @Override
  public boolean isFavorite(int gameId) {
    Connection connect = this.connect();
    try (PreparedStatement statement = Objects.requireNonNull(connect).prepareStatement("SELECT 1 FROM PlayListDetails WHERE GameID = ? AND " + IS_FAV + " > 0 LIMIT 1")) {
      statement.setInt(1, gameId);
      try (ResultSet rs = statement.executeQuery()) {
        return rs.next();
      }
    }
    catch (SQLException e) {
      LOG.error("Failed to read the favorite flag of game {}: {}", gameId, e.getMessage(), e);
      return false;
    }
    finally {
      this.disconnect(connect);
    }
  }

  public void updatePlaylistGame(int playlistId, int gameId, int favMode) {
    Connection connect = this.connect();
    String sql = "UPDATE PlayListDetails SET " + IS_FAV + " = " + favMode + " WHERE GameID=" + gameId + " AND PlayListID=" + playlistId + ";";
    try {
      Statement stmt = Objects.requireNonNull(connect).createStatement();
      stmt.executeUpdate(sql);
      stmt.close();
    }
    catch (Exception e) {
      LOG.error("Failed to update playlist [{}]: {}", sql, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  public void deleteFromPlaylists(int gameId) {
    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("DELETE FROM PlayListDetails WHERE GameID = ?");
      preparedStatement.setInt(1, gameId);
      preparedStatement.executeUpdate();
      preparedStatement.close();

      LOG.info("Removed game {} from all playlists", gameId);
    }
    catch (SQLException e) {
      LOG.error("Failed to update playlist details: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  @Override
  public void savePlaylistOrder(PlaylistOrder playlistOrder) {
    Map<Integer, Integer> playlistToOrderId = playlistOrder.getPlaylistToOrderId();
    Set<Map.Entry<Integer, Integer>> entries = playlistToOrderId.entrySet();
    for (Map.Entry<Integer, Integer> entry : entries) {
      int id = entry.getKey();
      Playlist playlist = getPlaylist(id);
      playlist.setDisplayOrder(entry.getValue());
      savePlaylist(playlist);
      LOG.info("Updated {} to displayOrder {}", playlist, entry.getValue());
    }
  }

  @Override
  public Playlist savePlaylist(Playlist playlist) {
    Connection connect = this.connect();
    try {
      int index = 1;

      PreparedStatement preparedStatement = null;
      if (playlist.getId() < 0) {
        preparedStatement = Objects.requireNonNull(connect).prepareStatement("INSERT OR REPLACE INTO PlayLists (" +
                "PlayName, Visible, DisplayOrder, Logo, PlayListParent, PlayDisplay, Notes, PlayListType, PlayListSQL, MenuColor, passcode, UglyList, HideSysLists, ThemeFolder, useDefaults, DOFStuff) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
            , Statement.RETURN_GENERATED_KEYS);
      }
      else {
        preparedStatement = Objects.requireNonNull(connect).prepareStatement("INSERT OR REPLACE INTO PlayLists (" +
                "PlayListID, PlayName, Visible, DisplayOrder, Logo, PlayListParent, PlayDisplay, Notes, PlayListType, PlayListSQL, MenuColor, passcode, UglyList, HideSysLists, ThemeFolder, useDefaults, DOFStuff) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
            , Statement.RETURN_GENERATED_KEYS);
        preparedStatement.setInt(index++, playlist.getId());
      }

      preparedStatement.setString(index++, playlist.getName());
      preparedStatement.setInt(index++, playlist.isVisible() ? 1 : 0);
      preparedStatement.setInt(index++, playlist.getDisplayOrder()); // display order - not used yet
      preparedStatement.setString(index++, playlist.getMediaName());
      preparedStatement.setInt(index++, playlist.getParentId());
      preparedStatement.setString(index++, playlist.getName()); //looks the "PlayDisplay" is always the name
      preparedStatement.setString(index++, ""); //no field for notes
      preparedStatement.setInt(index++, playlist.isSqlPlayList() ? 1 : 0);
      preparedStatement.setString(index++, playlist.getPlayListSQL());
      preparedStatement.setInt(index++, playlist.getMenuColor() != null ? playlist.getMenuColor() : Integer.valueOf("FFFFFF", 16));
      preparedStatement.setInt(index++, playlist.getPassCode());
      preparedStatement.setInt(index++, playlist.isUglyList() ? 1 : 0);
      preparedStatement.setInt(index++, playlist.isHideSysLists() ? 1 : 0);
      preparedStatement.setString(index++, null); //theme folder not used yet
      preparedStatement.setInt(index++, playlist.isUseDefaults() ? 1 : 0);
      preparedStatement.setString(index++, StringUtils.isEmpty(playlist.getDofCommand()) ? null : playlist.getDofCommand());
      preparedStatement.executeUpdate();


      try (ResultSet keys = preparedStatement.getGeneratedKeys()) {
        if (keys.next()) {
          int id = keys.getInt(1);
          return getPlaylist(id);
        }
      }
      catch (SQLException e) {
        LOG.error("Failed to update playlist: {}", e.getMessage(), e);
      }
      //Close after last accessed.
      preparedStatement.close();
      return getPlaylist(playlist.getId());
    }
    catch (Exception e) {
      LOG.error("Failed to update playlist: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return null;
  }

  /**
   * Deletes the given playlist together with all of its child playlists (recursively).
   */
  public boolean deletePlaylist(int playlistId) {
    Connection connect = this.connect();
    try {
      Objects.requireNonNull(connect);
      List<Integer> ids = collectPlaylistIdsForDeletion(connect, playlistId);

      connect.setAutoCommit(false);
      try (PreparedStatement deletePlaylist = connect.prepareStatement("DELETE FROM PlayLists WHERE PlayListID = ?");
           PreparedStatement deleteDetails = connect.prepareStatement("DELETE FROM PlayListDetails WHERE PlayListID = ?")) {
        for (Integer id : ids) {
          deleteDetails.setInt(1, id);
          deleteDetails.executeUpdate();
          deletePlaylist.setInt(1, id);
          deletePlaylist.executeUpdate();
        }
        connect.commit();
      }
      catch (SQLException e) {
        connect.rollback();
        throw e;
      }
      finally {
        connect.setAutoCommit(true);
      }
      LOG.info("Deleted playlist {} including child playlists, deleted ids: {}", playlistId, ids);
      return true;
    }
    catch (SQLException e) {
      LOG.error("Failed to delete playlist {}: {}", playlistId, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return false;
  }

  /**
   * Returns the id of the given playlist and the ids of all its descendants.
   * Already visited ids are skipped, so a corrupted parent hierarchy can't cause an endless loop.
   */
  private List<Integer> collectPlaylistIdsForDeletion(@NonNull Connection connect, int playlistId) throws SQLException {
    Set<Integer> ids = new LinkedHashSet<>();
    Deque<Integer> queue = new ArrayDeque<>();
    queue.add(playlistId);
    try (PreparedStatement statement = connect.prepareStatement("SELECT PlayListID FROM PlayLists WHERE PlayListParent = ?")) {
      while (!queue.isEmpty()) {
        int id = queue.poll();
        if (!ids.add(id)) {
          continue;
        }
        statement.setInt(1, id);
        try (ResultSet rs = statement.executeQuery()) {
          while (rs.next()) {
            queue.add(rs.getInt("PlayListID"));
          }
        }
      }
    }
    return new ArrayList<>(ids);
  }

  public void deleteFromPlaylist(int playlistId, int gameId) {
    Connection connect = this.connect();
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("DELETE FROM PlayListDetails WHERE GameID = ? AND PlayListID = ?");
      preparedStatement.setInt(1, gameId);
      preparedStatement.setInt(2, playlistId);
      preparedStatement.executeUpdate();
      preparedStatement.close();

      LOG.info("Removed game {} from playlist {}", gameId, playlistId);
    }
    catch (SQLException e) {
      LOG.error("Failed to update playlist details: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  // no more used
  private Playlist getPlayListForGame(int gameId) {
    Playlist result = null;
    Connection connect = connect();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM PlayListDetails WHERE GameID = " + gameId);
      while (rs.next()) {
        Playlist playlist = new Playlist();
        playlist.setId(rs.getInt("PlayListID"));
        result = playlist;
        break;
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read playlist for gameId: {}", e.getMessage(), e);
    }
    finally {
      disconnect(connect);
    }
    return result;
  }

  @Override
  @NonNull
  public List<GameEmulator> getEmulators() {
    Connection connect = this.connect();
    List<GameEmulator> result = new ArrayList<>();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM Emulators;");
      while (rs.next()) {
        GameEmulator e = createEmulatorFromResultSet(rs);
        result.add(e);
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get function: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }

    //this can not be executed within a fetch!!!
    for (GameEmulator emulator : result) {
      if (emulator.getType().isVpxEmulator()
          || emulator.getType().isFpEmulator()
          || emulator.getType().isZaccariaEmulator()
          || emulator.getType().isZenEmulator()
          || emulator.getType().isMameEmulator()) {
        initEmulatorScripts(emulator);
      }
    }

    return result;
  }

  @Override
  public boolean deleteEmulator(int emulatorId) {
    Connection connect = this.connect();
    try {
      //maybe recursive deletion in the future?
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("DELETE FROM Emulators WHERE EMUID = ?");
      preparedStatement.setInt(1, emulatorId);
      preparedStatement.executeUpdate();
      preparedStatement.close();
      LOG.info("Deleted emulator {}", emulatorId);

      // must run before the games are deleted, otherwise orphaned (fav) playlist entries and stats remain
      PreparedStatement preparedStatementPlaylists = Objects.requireNonNull(connect).prepareStatement(DELETE_PLAYLIST_DETAILS_FOR_EMULATOR);
      preparedStatementPlaylists.setInt(1, emulatorId);
      preparedStatementPlaylists.executeUpdate();
      preparedStatementPlaylists.close();
      LOG.info("Deleted playlist entries of emulator {}", emulatorId);

      PreparedStatement preparedStatementStats = Objects.requireNonNull(connect).prepareStatement(DELETE_STATS_FOR_EMULATOR);
      preparedStatementStats.setInt(1, emulatorId);
      preparedStatementStats.executeUpdate();
      preparedStatementStats.close();
      LOG.info("Deleted game stats of emulator {}", emulatorId);

      PreparedStatement preparedStatementGames = Objects.requireNonNull(connect).prepareStatement("DELETE FROM Games WHERE EMUID = ?");
      preparedStatementGames.setInt(1, emulatorId);
      preparedStatementGames.executeUpdate();
      preparedStatementGames.close();
      LOG.info("Deleted games from emulator {}", emulatorId);

      return true;
    }
    catch (SQLException e) {
      LOG.error("Failed to delete emulator: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return false;
  }

  /**
   * "EMUID"	INTEGER NOT NULL,
   * "EmuName"	VARCHAR(100) NOT NULL COLLATE NOCASE,
   * "Description"	VARCHAR(200),
   * "DirGames"	VARCHAR(250),
   * "DirMedia"	VARCHAR(255),
   * "EmuDisplay"	VARCHAR(200) COLLATE NOCASE,
   * "Visible"	INTEGER DEFAULT (1),
   * "DirRoms"	VARCHAR(250),
   * "EmuLaunchDir"	VARCHAR(250),
   * "HideScreens"	INTEGER,
   * "GamesExt"	VARCHAR(200),
   * "ImageExt"	VARCHAR(25),
   * "VideoExt"	VARCHAR(25),
   * "EscapeKeyCode"	INTEGER,
   * "LaunchScript"	TEXT,
   * "PostScript"	TEXT,
   * "KeepDisplays"	VARCHAR(20),
   * "ProcessName"	VARCHAR(50),
   * "WinTitle"	VARCHAR(50),
   * "SkipScan"	INTEGER,
   * "emuVolume"	INTEGER DEFAULT (-1),
   * "DirGamesShare"	VARCHAR(250),
   * "DirRomsShare"	VARCHAR(250),
   * "DirMediaShare"	VARCHAR(250),
   * "CanPause"	INTEGER DEFAULT 0,
   * "CoreFile"	VARCHAR(250),
   * "HelpScript"	TEXT,
   * "AutoScanStartup"	INTEGER DEFAULT 0,
   * "IgnoreFileScan"	TEXT,
   * "SafeLaunch"	INTEGER DEFAULT 0,
   * "SafeReturn"	INTEGER DEFAULT 0,
   *
   * @param emulator
   * @return
   */
  @Override
  public GameEmulator saveEmulator(GameEmulator emulator) {
    Connection connect = this.connect();
    try {
      int index = 1;

      if (emulator.getSafeName() == null) {
        emulator.setSafeName(emulator.getName());
      }

      PreparedStatement preparedStatement = null;
      if (emulator.getId() < 0) {
        preparedStatement = Objects.requireNonNull(connect).prepareStatement("INSERT INTO Emulators (" +
                "EmuName, Description, DirGames, DirMedia, EmuDisplay, Visible, DirRoms, EmuLaunchDir, GamesExt, KeepDisplays, LaunchScript, PostScript) values (?,?,?,?,?,?,?,?,?,?,?,?)"
            , Statement.RETURN_GENERATED_KEYS);
      }
      else {
        preparedStatement = Objects.requireNonNull(connect).prepareStatement("INSERT OR REPLACE INTO Emulators (" +
                "EMUID, EmuName, Description, DirGames, DirMedia, EmuDisplay, Visible, DirRoms, EmuLaunchDir, GamesExt, KeepDisplays, LaunchScript, PostScript) values (?,?,?,?,?,?,?,?,?,?,?,?,?)"
            , Statement.RETURN_GENERATED_KEYS);
        preparedStatement.setInt(index++, emulator.getId());
      }

      preparedStatement.setString(index++, emulator.getSafeName());
      preparedStatement.setString(index++, emulator.getDescription());
      preparedStatement.setString(index++, emulator.getGamesDirectory());
      preparedStatement.setString(index++, emulator.getMediaDirectory());
      preparedStatement.setString(index++, emulator.getName());
      preparedStatement.setInt(index++, emulator.isEnabled() ? 1 : 0);
      preparedStatement.setString(index++, emulator.getRomDirectory());
      preparedStatement.setString(index++, emulator.getInstallationDirectory());
      preparedStatement.setString(index++, emulator.getGameExt());
      preparedStatement.setString(index++, emulator.getKeepDisplays());
      preparedStatement.setString(index++, emulator.getLaunchScript() != null ? emulator.getLaunchScript().getScript() : null);
      preparedStatement.setString(index++, emulator.getExitScript() != null ? emulator.getExitScript().getScript() : null);
      preparedStatement.executeUpdate();


      LOG.info("Saved {}", emulator);
      try (ResultSet keys = preparedStatement.getGeneratedKeys()) {
        if (keys.next()) {
          int id = keys.getInt(1);
          return getEmulator(id);
        }
      }
      catch (SQLException e) {
        LOG.error("Failed to update emulator: {}", e.getMessage(), e);
      }

      //Close after last accessed
      preparedStatement.close();
      return getEmulator(emulator.getId());
    }
    catch (Exception e) {
      LOG.error("Failed to update emulator: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return null;
  }

  @Override
  @NonNull
  public GameEmulator getEmulator(int emuId) {
    Connection connect = this.connect();
    GameEmulator emulator = null;
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM Emulators WHERE EMUID = " + emuId + ";");
      if (rs.next()) {
        emulator = createEmulatorFromResultSet(rs);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to getEmulator: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    if (emulator != null && (emulator.getType().isVpxEmulator() || emulator.getType().isFpEmulator())) {
      initEmulatorScripts(emulator);
    }
    return emulator;
  }

  private GameEmulator createEmulatorFromResultSet(ResultSet rs) throws SQLException {
    String emuName = rs.getString("EmuName");
    String dirGames = rs.getString("DirGames");
    String extension = rs.getString("GamesExt");
    String launchScript = rs.getString("LaunchScript");

    EmulatorType type = getEmulatorType(emuName, dirGames, extension, launchScript);

    GameEmulator e = new GameEmulator();
    e.setType(type);
    e.setId(rs.getInt("EMUID"));
    e.setSafeName(emuName);
    e.setGamesDirectory(dirGames);
    e.setGameExt(extension);
    e.setName(rs.getString("EmuDisplay"));
    e.setMediaDirectory(rs.getString("DirMedia"));
    e.setRomDirectory(rs.getString("DirRoms"));
    e.setDescription(rs.getString("Description"));
    e.setKeepDisplays(rs.getString("KeepDisplays"));
    e.setInstallationDirectory(rs.getString("EmuLaunchDir"));
    e.getLaunchScript().setScript(rs.getString("LaunchScript"));
    e.getExitScript().setScript(rs.getString("PostScript"));
    e.setEnabled(rs.getInt("Visible") == 1);

    // specific initialization
    setEmulatorExe(e, rs);
    return e;
  }

  /**
   * @return the VPX executable started by the launch script. If its start command can not be read, it is the one set as
   * VPXEXE, null if there is none
   */
  @Nullable
  public static String getLaunchScriptExe(@Nullable String launchScript) {
    // custom scripts may start the executable directly, without VPXEXE
    String exeName = VpxLaunchOptions.findStartedExe(launchScript);
    if (exeName != null) {
      return exeName;
    }
    if (StringUtils.isNotEmpty(launchScript)) {
      Pattern pattern = Pattern.compile("\\b(\\w+)=(\\w+)\\b");
      for (String line : launchScript.split("\\R")) {
        String trimmed = line.trim();
        // skip commented out lines, e.g. "rem SET VPXEXE=VPinballX_GL64.exe"
        if (StringUtils.startsWithIgnoreCase(trimmed, "rem ") || trimmed.startsWith("::")) {
          continue;
        }
        Matcher m = pattern.matcher(trimmed);
        while (m.find()) {
          if ("VPXEXE".equals(m.group(1))) {
            exeName = m.group(2).trim() + ".exe";
          }
        }
      }
    }
    return exeName;
  }

  private void setEmulatorExe(GameEmulator e, ResultSet rs) throws SQLException {
    if (e.getType().equals(EmulatorType.VisualPinball)) {
      //parsing of the specific popper script
      String exeName = getLaunchScriptExe(rs.getString("LaunchScript"));
      e.setExeName(exeName != null ? exeName : "VPinballX64.exe");
    }
    else if (e.getType().equals(EmulatorType.FuturePinball)) {
      e.setExeName("BAM/FPLoader.exe");
    }
  }

  @NonNull
  EmulatorType getEmulatorType(String emuName, String dirGames, String extension, String launchScript) {
    //these extensions are unambiguous, while names are not: "Visual Pinball X BGFX" is not a Pinball FX emulator
    EmulatorType extensionType = EmulatorType.fromExtension(extension);
    if (extensionType != null && (extensionType.isVpxEmulator() || extensionType.isFpEmulator())) {
      return extensionType;
    }

    if (emuName.toLowerCase().contains("fx")) {
      if (launchScript != null && launchScript.toLowerCase().contains("fx3")) {
        return EmulatorType.ZenFX3;
      }
      if (launchScript != null && launchScript.toLowerCase().contains("fx2")) {
        return EmulatorType.ZenFX2;
      }
      return EmulatorType.ZenFX;
    }

    //do not mix up pinball m and pinball mania
    if (emuName.toLowerCase().contains("mania")) {
      return EmulatorType.OTHER;
    }

    if (emuName.toLowerCase().contains("pinballm")
        || emuName.toLowerCase().contains("pinball m")
        || (launchScript != null && launchScript.toLowerCase().contains("pinballm"))
        || (launchScript != null && launchScript.toLowerCase().contains("2337640"))
    ) {
      return EmulatorType.PinballM;
    }

    if (extensionType != null) {
      return extensionType;
    }

    EmulatorType type = EmulatorType.fromName(emuName);
    if (type != null) {
      return type;
    }

    for (EmulatorType t : EmulatorType.values()) {
      if (t.getExtension() != null && dirGames != null) {
        String ext = t.getExtension().toLowerCase();
        final Path[] fileFound = {null};
        try {
          Files.walkFileTree(Paths.get(dirGames), new SimpleFileVisitor<Path>() {
          @NonNull
            @Override
            public FileVisitResult visitFile(@NonNull Path file, @NonNull BasicFileAttributes attributes) {
              if (Strings.CI.endsWith(file.toString(), ext)) {
                fileFound[0] = file;
                return FileVisitResult.TERMINATE;
              }
              return FileVisitResult.CONTINUE;
            }

          @NonNull
            @Override
            public FileVisitResult visitFileFailed(@NonNull Path file, @NonNull IOException exc) {
              return FileVisitResult.CONTINUE;
            }
          });
        }
        catch (IOException ioe) {
          LOG.error("Encountered exception while traversing {}", dirGames, ioe);
        }
        if (fileFound[0] != null) {
          return t;
        }
      }
    }
    return EmulatorType.OTHER;
  }

  @NonNull
  public List<TableAlxEntry> getAlxData() {
    Connection connect = this.connect();
    List<TableAlxEntry> result = new ArrayList<>();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("select * from GamesStats JOIN GAMES ON GAMES.GameID = GamesStats.GameID;");
      while (rs.next()) {
        TableAlxEntry e = new TableAlxEntry();
        e.setDisplayName(rs.getString("GameDisplay"));
        e.setGameId(rs.getInt("GameId"));
        e.setUniqueId(rs.getInt("UniqueId"));
        e.setLastPlayed(getOffsetDateTime(rs, "LastPlayed"));
        e.setTimePlayedSecs(rs.getInt("TimePlayedSecs"));
        e.setNumberOfPlays(rs.getInt("NumberPlays"));
        result.add(e);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get alx data: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return result;
  }

  @NonNull
  public List<TableAlxEntry> getAlxData(int gameId) {
    Connection connect = this.connect();
    List<TableAlxEntry> result = new ArrayList<>();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("select * from GamesStats JOIN GAMES ON GAMES.GameID = GamesStats.GameID where GamesStats.GameID = " + gameId + ";");
      while (rs.next()) {
        TableAlxEntry e = new TableAlxEntry();
        e.setDisplayName(rs.getString("GameDisplay"));
        e.setGameId(rs.getInt("GameId"));
        e.setUniqueId(rs.getInt("UniqueId"));
        e.setLastPlayed(getOffsetDateTime(rs, "LastPlayed"));
        e.setTimePlayedSecs(rs.getInt("TimePlayedSecs"));
        e.setNumberOfPlays(rs.getInt("NumberPlays"));
        result.add(e);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get alx data: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return result;
  }

  @Override
  public boolean updateNumberOfPlaysForGame(int gameId, long value) {
    Connection connect = this.connect();
    String sql = "UPDATE GamesStats SET 'NumberPlays'=" + value + " WHERE GameID = " + gameId;
    try {
      Statement stmt = Objects.requireNonNull(connect).createStatement();
      stmt.executeUpdate(sql);
      stmt.close();
      LOG.info("Update of NumberPlays for '{}' successful.", gameId);
    }
    catch (Exception e) {
      LOG.error("Failed to update NumberPlays for {} [{}]: {}", gameId, sql, e.getMessage(), e);
      return false;
    }
    finally {
      this.disconnect(connect);
    }
    return true;
  }

  @Override
  public boolean updateSecondsPlayedForGame(int gameId, long seconds) {
    Connection connect = this.connect();
    String sql = "UPDATE GamesStats SET 'TimePlayedSecs'=" + seconds + " WHERE GameID = " + gameId;
    try {
      Statement stmt = Objects.requireNonNull(connect).createStatement();
      stmt.executeUpdate(sql);
      stmt.close();
      LOG.info("Update of TimePlayedSecs to {} for {} successful.", seconds, gameId);
    }
    catch (Exception e) {
      LOG.error("Failed to update TimePlayedSecs for {} [{}]: {}", gameId, sql, e.getMessage(), e);
      return false;
    }
    finally {
      this.disconnect(connect);
    }
    return true;
  }

  //  public void enablePCGameEmulator() {
//    List<Emulator> ems = this.getEmulators();
//    for (Emulator em : ems) {
//      if (em.getName().equalsIgnoreCase(EmulatorType.PC_GAMES) && em.isVisible()) {
//        return;
//      }
//    }
//
//    Connection connect = this.connect();
//    String sql = "UPDATE Emulators SET 'VISIBLE'=1 WHERE EmuName = '" + EmulatorType.PC_GAMES + "';";
//    try {
//      Statement stmt = Objects.requireNonNull(connect).createStatement();
//      stmt.executeUpdate(sql);
//      stmt.close();
//      LOG.info("Enabled PC Games emulator for popper.");
//    } catch (Exception e) {
//      LOG.error("Failed to update script script [" + sql + "]: " + e.getMessage(), e);
//    } finally {
//      this.disconnect(connect);
//    }
//  }

  @Nullable
  public FrontendControl getFrontendControl(@NonNull String description) {
    FrontendControl f = null;
    Connection connect = this.connect();
    try {
      PreparedStatement statement = Objects.requireNonNull(connect).prepareStatement("SELECT * FROM PinUPFunctions WHERE Descript = ?");
      statement.setString(1, description);
      ResultSet rs = statement.executeQuery();
      if (rs.next()) {
        f = new FrontendControl();
        f.setActive(rs.getInt("Active") == 1);
        f.setDescription(rs.getString("Descript"));
        f.setCtrlKey(rs.getInt("CntrlCodes"));
        f.setJoyCode(rs.getInt("JoyCodes"));
        f.setId(rs.getInt("uniqueID"));
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get function: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return f;
  }


  public FrontendControl getFrontendControlFor(VPinScreen screen) {
    return switch (screen) {
      case Other2 -> getFrontendControl(FrontendControl.FUNCTION_SHOW_OTHER);
      case GameHelp -> getFrontendControl(FrontendControl.FUNCTION_SHOW_HELP);
      case GameInfo -> getFrontendControl(FrontendControl.FUNCTION_SHOW_FLYER);
      default -> new FrontendControl();
    };

  }

  @NonNull
  public FrontendControls getControls() {
    FrontendControls controls = new FrontendControls();
    Connection connect = this.connect();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM PinUPFunctions;");
      while (rs.next()) {
        FrontendControl f = new FrontendControl();
        f.setActive(rs.getInt("Active") == 1);
        f.setDescription(rs.getString("Descript"));
        f.setCtrlKey(rs.getInt("CntrlCodes"));
        f.setId(rs.getInt("uniqueID"));
        controls.addControl(f);
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to functions: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return controls;
  }

  @Override
  public int getGameCount(int emuId) {
    int count = 0;
    Connection connect = this.connect();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT count(*) as count FROM Games WHERE EMUID = " + emuId + ";");
      while (rs.next()) {
        count = count + rs.getInt("count");
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read game count for emulator {}: {}", emuId, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return count;
  }

  @Override
  public List<Integer> getGameIds(int emuId) {
    List<Integer> result = new ArrayList<>();
    Connection connect = this.connect();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT GameID FROM Games WHERE EMUID = " + emuId + ";");
      while (rs.next()) {
        result.add(rs.getInt("GameID"));
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read game count: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return result;
  }

  @NonNull
  @Override
  public List<Game> getGames() {
    Connection connect = this.connect();
    List<Game> results = new ArrayList<>();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery(
          "SELECT g.*, s.*, e.Visible as EmuVisible, e.DirGames FROM Games g"
              + " left join Emulators e on g.EMUID=e.EMUID left join GamesStats s on s.GameID = g.GameID ");
      while (rs.next()) {
        Game info = createGame(rs);
        if (info == null) {
          continue;
        }

        results.add(info);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get games: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return results;
  }

  @Override
  @NonNull
  public OffsetDateTime getStartDate() {
    Connection connect = this.connect();
    OffsetDateTime date = null;
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT DateAdded FROM Games WHERE DateAdded IS NOT NULL ORDER BY DateAdded ASC LIMIT 1;");
      while (rs.next()) {
        date = getOffsetDateTime(rs, "DateAdded");
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to get start time: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }

    return date != null ? date : OffsetDateTime.now();
  }

  @Override
  public void deleteGames(int emuId) {
    Connection connect = this.connect();
    try {
      PreparedStatement playlistStatement = Objects.requireNonNull(connect).prepareStatement(DELETE_PLAYLIST_DETAILS_FOR_EMULATOR);
      playlistStatement.setInt(1, emuId);
      playlistStatement.executeUpdate();
      playlistStatement.close();

      PreparedStatement statsStatement = Objects.requireNonNull(connect).prepareStatement(DELETE_STATS_FOR_EMULATOR);
      statsStatement.setInt(1, emuId);
      statsStatement.executeUpdate();
      statsStatement.close();

      Statement statement = Objects.requireNonNull(connect).createStatement();
      statement.execute("DELETE FROM Games WHERE EMUID = " + emuId);
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to delete games: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  @NonNull
  private Map<Integer, PlaylistGame> getGamesFromPlaylist(int id) {
    Map<Integer, PlaylistGame> result = new LinkedHashMap<>();
    Connection connect = connect();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM PlayListDetails WHERE PlayListID = " + id);

      while (rs.next()) {
        try {
          PlaylistGame game = new PlaylistGame();
          int gameId = rs.getInt("GameID");
          game.setId(gameId);

          Integer favMode = rs.getInt(IS_FAV);
          if (rs.wasNull()) {
            favMode = 0;
          }
          game.setFav(favMode == 1);
          game.setGlobalFav(favMode == 2);
          game.setPlayed(true);

          result.put(gameId, game);
        }
        catch (SQLException e) {
          LOG.error("Failed to read playlist {}: {}", id, e.getMessage(), e);
        }
      }

      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read playlists: {}", e.getMessage(), e);
    }
    finally {
      disconnect(connect);
    }
    return result;
  }

  private List<Integer> getGameIdsFromSqlPlaylist(Playlist playlist, String sql) {
    if (StringUtils.isEmpty(sql)) {
      return Collections.emptyList();
    }
    List<Integer> result = new ArrayList<>();
    Connection connect = connect();
    Statement statement = null;
    ResultSet rs = null;
    try {
      statement = Objects.requireNonNull(connect).createStatement();
      rs = statement.executeQuery(sql);
      while (rs.next()) {
        int gameId = rs.getInt("GameID");
        result.add(gameId);
      }
      rs.close();
      statement.close();
    }
    catch (Exception e) {
      try {
        if (rs != null) {
          rs.close();
        }
      }
      catch (SQLException ex) {
        //ignore
      }
      try {
        if (statement != null) {
          statement.close();
        }

      }
      catch (SQLException ex) {
        //ignore
      }
      LOG.warn("Failed to read playlists: {}", e.getMessage());
      playlist.setSqlError(e.getMessage());
    }
    finally {
      disconnect(connect);
    }
    return result;
  }

  @NonNull
  public String getEmulatorStartupScript(@NonNull String emuName) {
    String script = "";
    Connection connect = this.connect();
    try {
      emuName = emuName.replaceAll("'", "''");
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM Emulators where EmuName = '" + emuName + "';");
      while (rs.next()) {
        script = rs.getString(LAUNCH_SCRIPT);
        if (script == null) {
          script = "";
        }
        break;
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read startup script of emulator \"{}\": {}", emuName, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return script;
  }

  @NonNull
  public String getEmulatorExitScript(@NonNull String emuName) {
    String script = "";
    Connection connect = this.connect();
    try {
      emuName = emuName.replaceAll("'", "''");
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM Emulators where EmuName = '" + emuName + "';");
      while (rs.next()) {
        script = rs.getString(POST_SCRIPT);
        if (script == null) {
          script = "";
        }
        break;
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read exit script or {}: {}", emuName, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return script;
  }

  public void updateScript(@NonNull String emuName, @NonNull String scriptName, @NonNull String content) {
    Connection connect = this.connect();
    String sql = "UPDATE Emulators SET " + scriptName + "=";

    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement(sql + "? WHERE EmuName=?");
      preparedStatement.setString(1, content);
      preparedStatement.setString(2, emuName);
      preparedStatement.executeUpdate();
      preparedStatement.close();

      LOG.info("Update of {} for '{}' successful.", scriptName, emuName);
    }
    catch (Exception e) {
      LOG.error("Failed to update script {} [{}]: {}", scriptName, sql, e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
  }

  @NonNull
  private Playlist createPlaylist(ResultSet rs, Playlist globalFavsPlaylist, Playlist favsPlaylist) throws SQLException {
    Playlist playlist = new Playlist();
    String sql = rs.getString("PlayListSQL");
    String name = rs.getString("PlayName");
    boolean sqlPlaylist = rs.getInt("PlayListType") == 1;
    playlist.setId(rs.getInt("PlayListID"));
    playlist.setParentId(rs.getInt("PlayListParent"));
    playlist.setMediaName(rs.getString("Logo"));
    playlist.setVisible(rs.getInt("Visible") == 1);
    playlist.setPassCode(rs.getInt("passcode"));
    playlist.setUglyList(rs.getInt("UglyList") == 1);
    Integer displayOrder = rs.getInt("DisplayOrder");
    playlist.setDisplayOrder(displayOrder);
    playlist.setHideSysLists(rs.getInt("HideSysLists") == 1);
    playlist.setUseDefaults(rs.getInt("useDefaults") == 1);
    playlist.setName(name);
    playlist.setPlayListSQL(sql);
    playlist.setMenuColor(rs.getInt("MenuColor"));
    if (rs.wasNull()) {
      playlist.setMenuColor(null);
    }
    playlist.setSqlPlayList(sqlPlaylist);

    Map<Integer, PlaylistGame> playlistGameMap = getGamesFromPlaylist(playlist.getId());
    // keep the raw PlayListDetails rows, the fav flags are evaluated by the frontend regardless of the SQL result
    Collection<PlaylistGame> playlistDetails = playlistGameMap.values();
    if (sqlPlaylist) {
      playlistGameMap = updateSQLPlaylist(playlist, sql, playlistGameMap);
    }
    playlist.setGames(new ArrayList<>(playlistGameMap.values()));

    // used for playlist management, moved from TablesSidebarPlaylistsController as it is pinup specific
    playlist.setAddFavCheckboxes(sqlPlaylist && sql != null && sql.contains("EMUID"));

    if (playlist.isSqlPlayList() && StringUtils.isEmpty(sql)) {
      playlist.setSqlError(ServerMessages.msg("playlist.error.missing_sql"));
    }

    try {
      playlist.setDofCommand(rs.getString("DOFStuff"));
    }
    catch (SQLException e) {
      //ignore
    }

    if (globalFavsPlaylist != null && favsPlaylist != null) {
      for (PlaylistGame game : playlistDetails) {
        if (game.isFav()) {
          favsPlaylist.getGames().add(game);
        }
        if (game.isGlobalFav()) {
          globalFavsPlaylist.getGames().add(game);
        }
      }
    }

    return playlist;
  }

  @NonNull
  private Game createGame(@NonNull ResultSet rs) throws SQLException {
    int emuId = rs.getInt("EMUID");
    boolean emuVisible = rs.getInt("EmuVisible") == 1;

    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);

    Game game = new Game();
    //game.setMediaStrategy(pinUPMediaAccessStrategy);
    game.setEmulatorId(emuId);

    int id = rs.getInt("GameID");
    game.setId(id);

    game.setDisabled(rs.getInt("Visible") == 0 || !emuVisible);

    String gameFileName = rs.getString("GameFileName");
    game.setGameFileName(gameFileName);

    String rom = rs.getString("ROM");
    game.setRom(rom);
    String tableName = rs.getString("ROMALT");
    game.setTableName(tableName);

    String custom = rs.getString("LaunchCustomVar");
    game.setPupPackDisabled(!StringUtils.isEmpty(custom) && custom.equals("HIDEPUP"));

    String gameDisplayName = rs.getString("GameDisplay");
    game.setGameDisplayName(gameDisplayName);

    String gameName = rs.getString("GameName");
    game.setGameName(gameName);
    game.setDateAdded(getOffsetDateTime(rs, "DateAdded"));
    game.setDateUpdated(getOffsetDateTime(rs, "DateUpdated"));
    game.setTags(TaggingUtil.getTags(rs.getString("TAGS")));
    game.setMediaSearch(rs.getString("MediaSearch"));

    game.setVersion(rs.getString("GAMEVER"));
    game.setAltLauncherExe(rs.getString("ALTEXE"));
    game.setNumberPlayed(rs.getInt("NumberPlays"));

    game.setGameStatus(rs.getInt("Visible"));
    if (rs.wasNull()) {
      game.setGameStatus(-1);
    }

    game.setRating(rs.getInt("GameRating"));
    if (rs.wasNull()) {
      game.setRating(0);
    }

    String dirGame = rs.getString("DirGames");
    File vpxFile = new File(dirGame, gameFileName);
    game.setGameFile(vpxFile);

    if (!StringUtils.isEmpty(serverSettings.getMappingVpsTableId())) {
      game.setExtTableId(rs.getString(serverSettings.getMappingVpsTableId()));
    }
    if (!StringUtils.isEmpty(serverSettings.getMappingVpsTableVersionId())) {
      game.setExtTableVersionId(rs.getString(serverSettings.getMappingVpsTableVersionId()));
    }
    if (!StringUtils.isEmpty(serverSettings.getMappingHsFileName())) {
      game.setHsFileName(rs.getString(serverSettings.getMappingHsFileName()));
    }
    if (!StringUtils.isEmpty(serverSettings.getMappingPatchVersion())) {
      game.setPatchVersion(rs.getString(serverSettings.getMappingPatchVersion()));
    }

    if (sqlVersion >= DB_VERSION) {
      String tourneyId = rs.getString("TourneyID");
      game.setCompetitionTypes(CompetitionIdFactory.getCompetitionTypes(tourneyId));
    }

    return game;
  }

  private void loadStats(@NonNull Connection connection, @NonNull TableDetails manifest, int gameId) {
    try {
      Statement statement = connection.createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM GamesStats where GameID = " + gameId + ";");
      while (rs.next()) {
        int numberPlays = rs.getInt("NumberPlays");
        OffsetDateTime lastPlayed = getOffsetDateTime(rs, "LastPlayed");

        manifest.setLastPlayed(lastPlayed);
        manifest.setNumberPlays(numberPlays);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read table stats info: {}", e.getMessage(), e);
    }
  }

  private void loadGameExtras(@NonNull Connection connection, @NonNull TableDetails manifest, int gameId) {
    try {
      Statement statement = connection.createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM GamesExtra where GameID = " + gameId + ";");
      while (rs.next()) {
        String gLog = rs.getString("gLOG");
        String gNotes = rs.getString("gNotes");
        String gPlayLog = rs.getString("gPlayLog");
        String gDetails = rs.getString("gDetails");

        manifest.setExtraLog(gLog);
        manifest.setExtraNotes(gNotes);
        manifest.setExtraPlayLog(gPlayLog);
        manifest.setExtraDetails(gDetails);
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read table stats info: {}", e.getMessage(), e);
    }
  }

  private Map<String, String> getLookups() {
    Connection connect = this.connect();
    Map<String, String> results = new HashMap<>();
    try {
      Statement statement = Objects.requireNonNull(connect).createStatement();
      ResultSet rs = statement.executeQuery("SELECT * FROM PupLookups;");
      if (rs.next()) {
        results.put("GameType", rs.getString("GameType"));
        results.put("GameTheme", rs.getString("GameTheme"));
        results.put("Manufact", rs.getString("Manufact"));
        results.put("Category", rs.getString("Category"));
        results.put("Custom1", rs.getString("Custom1"));
        results.put("Custom2", rs.getString("Custom2"));
        results.put("Custom3", rs.getString("Custom3"));
        results.put("AltExe", rs.getString("Altexe"));
      }
      rs.close();
      statement.close();
    }
    catch (SQLException e) {
      LOG.error("Failed to read lookups: {}", e.getMessage(), e);
    }
    finally {
      this.disconnect(connect);
    }
    return results;
  }

  private void importGameExtraValues(Connection connect, int gameId, String gLog, String gNotes, String gPlayLog, String gDetails) {
    try {
      PreparedStatement preparedStatement = Objects.requireNonNull(connect).prepareStatement("insert or replace into GamesExtra (GameID, gLOG, gNotes, gPlayLog, gDetails) values (?,?,?,?,?)");
      preparedStatement.setInt(1, gameId);
      preparedStatement.setString(2, gLog);
      preparedStatement.setString(3, gNotes);
      preparedStatement.setString(4, gPlayLog);
      preparedStatement.setString(5, gDetails);
      preparedStatement.executeUpdate();
      preparedStatement.close();
    }
    catch (Exception e) {
      LOG.error("Failed to update game extra for {}: {}", gameId, e.getMessage(), e);
    }
  }

  public List<FrontendPlayerDisplay> getPupPlayerDisplays() {
    List<FrontendPlayerDisplay> result = new ArrayList<>();
    try {
      INIConfiguration iniConfiguration = new INIConfiguration();
      iniConfiguration.setCommentLeadingCharsUsedInInput(";");
      iniConfiguration.setSeparatorUsedInOutput("=");
      iniConfiguration.setSeparatorUsedInInput("=");

      File ini = new File(getInstallationFolder(), "PinUpPlayer.ini");
      if (!ini.exists()) {
        LOG.error("Failed to find \"{}\", no display info found.", ini.getAbsolutePath());
        return result;
      }

      List<String> rawLines = Files.readAllLines(ini.toPath());
      String cleaned = rawLines.stream()
          .map(line -> line.replace("#", ""))
          .collect(Collectors.joining("\n"));

      StringReader stringReader = new StringReader(cleaned);
      try {
        iniConfiguration.read(stringReader);
      }
      finally {
        stringReader.close();
      }

      Map<String, String> sectionMappings = new HashMap<>();
      sectionMappings.put("INFO", "Topper");
      sectionMappings.put("INFO1", "DMD");
      sectionMappings.put("INFO2", "BackGlass");
      sectionMappings.put("INFO3", "PlayField");
      sectionMappings.put("INFO4", "Music");
      sectionMappings.put("INFO5", "Apron/FullDMD");
      sectionMappings.put("INFO6", "GameSelect");
      sectionMappings.put("INFO7", "Loading");
      sectionMappings.put("INFO8", VPinScreen.Other2.name());
      sectionMappings.put("INFO9", VPinScreen.GameInfo.name());
      sectionMappings.put("INFO10", VPinScreen.GameHelp.name());

      Set<String> sections = iniConfiguration.getSections();
      for (String section : sections) {
        if (section != null && section.contains("INFO")) {
          try {
            FrontendPlayerDisplay display = new FrontendPlayerDisplay();
            SubnodeConfiguration sectionNode = iniConfiguration.getSection(section);
            String name = sectionMappings.get(section);
            if (name != null) {
              display.setName(name);
              display.setScreen(VPinScreen.valueOfScreen(name));
              display.setX(sectionNode.getInt("ScreenXPos", 0));
              display.setY(sectionNode.getInt("ScreenYPos", 0));
              display.setWidth(sectionNode.getInt("ScreenWidth", 0));
              display.setHeight(sectionNode.getInt("ScreenHeight", 0));
              display.setRotation(sectionNode.getInt("ScreenRotation", 0));
              result.add(display);
            }
            else {
              LOG.warn("Unsupported PinUP display for section '{}', display has been skipped.", section);
            }
          }
          catch (Exception e) {
            LOG.error("Failed to create PinUPPlayerDisplay: {}", e.getMessage());
          }
        }
      }

      LOG.info("Loaded {} PinUPPlayer displays.", result.size());
    }
    catch (Exception e) {
      LOG.error("Failed to get player displays: {}", e.getMessage(), e);
    }
    return result;
  }

  @Override
  public MediaAccessStrategy getMediaAccessStrategy() {
    if (this.pinUPMediaAccessStrategy == null) {
      this.pinUPMediaAccessStrategy = new PinUPMediaAccessStrategyNext(this);
    }
    return pinUPMediaAccessStrategy;
  }

  @Override
  public TableAssetsAdapter getTableAssetAdapter() {
    return assetsAdapter;
  }

  public void initializeConnector() {
    File file = getDatabaseFile();
    dbFilePath = file.getAbsolutePath().replaceAll("\\\\", "/");

    sqlVersion = this.getVersion();

    try {
      Class<?> aClass = Class.forName("de.mephisto.vpin.popper.PopperAssetAdapter");
      TableAssetsAdapter assetAdapter = (TableAssetsAdapter) aClass.getDeclaredConstructor().newInstance();
      // add cache to Popper search adapter
      this.assetsAdapter = new CacheTableAssetsAdapter(assetAdapter);
    }
    catch (Exception e) {
      LOG.error("Unable to find PopperAssetAdapter: {}", e.getMessage());
    }
  }

  public File getDatabaseFile() {
    return new File(getInstallationFolder(), "PUPDatabase.db");
  }

  public Frontend getFrontend() {
    Frontend frontend = new Frontend();
    frontend.setName("PinUP Popper");
    frontend.setInstallationDirectory(getInstallationFolder().getAbsolutePath());
    frontend.setFrontendType(FrontendType.Popper);

    frontend.setFrontendExe("PinUpMenu.exe");
    frontend.setAdminExe("PinUpMenuSetup.exe");
    frontend.setIconName("popper.png");
    frontend.setSupportedScreens(Arrays.asList(VPinScreen.values()));
    frontend.setSystemVolumeControlEnabled(isSystemVolumeControlled());

    Map<String, String> lookups = getLookups();
    frontend.getFieldLookups().getGameType().addAll(toList(lookups, "GameType"));
    frontend.getFieldLookups().getGameTheme().addAll(toList(lookups, "GameTheme"));
    frontend.getFieldLookups().getManufacturer().addAll(toList(lookups, "Manufact"));
    frontend.getFieldLookups().getCategory().addAll(toList(lookups, "Category"));
    frontend.getFieldLookups().getCustom1().addAll(toList(lookups, "Custom1"));
    frontend.getFieldLookups().getCustom2().addAll(toList(lookups, "Custom2"));
    frontend.getFieldLookups().getCustom3().addAll(toList(lookups, "Custom3"));
    frontend.getFieldLookups().getAltExe().addAll(toList(lookups, "AltExe"));

    return frontend;
  }

  private List<String> toList(Map<String, String> lookups, String key) {
    List<String> result = new ArrayList<>();
    if (lookups.containsKey(key)) {
      String value = lookups.get(key);
      if (value != null) {
        List<String> values = Arrays.stream(value.split("\n")).map(StringUtils::trim).filter(v -> !StringUtils.isEmpty(v)).collect(Collectors.toList());
        result.addAll(values);
      }
    }
    return result;
  }

  @Override
  public boolean killFrontend() {
    NirCmd.setTaskBarVisible(true);
    pupEventEmitter.sendPupEvent(11, 2);

    if (systemService.isPinballEmulatorRunning()) {
      systemService.sendKey(KeyEvent.VK_Q);
      //give vpx time to quit
      try {
        Thread.sleep(300);
      }
      catch (InterruptedException e) {
        //ignore
      }
    }

    List<ProcessHandle> pinUpProcesses = ProcessHandle
        .allProcesses()
        .filter(p -> p.info().command().isPresent() &&
            (
                p.info().command().get().contains("PinUpMenu") ||
                    p.info().command().get().contains("PinUpDisplay") ||
                    p.info().command().get().contains("PinUpPlayer") ||
                    p.info().command().get().contains("VPXStarter") ||
//                    p.info().command().get().contains(PupServer.EXE_NAME) ||
                    p.info().command().get().contains("PinUpPackEditor") ||
                    p.info().command().get().contains("VPinballX") ||
                    p.info().command().get().startsWith("VPinball") ||
                    p.info().command().get().contains("PinballFX") ||
                    p.info().command().get().contains("Pinball FX") ||
                    p.info().command().get().contains("PinballM") ||
                    p.info().command().get().contains("Zaccaria") ||
                    p.info().command().get().contains("MAME") ||
                    p.info().command().get().contains("Future Pinball") ||
                    p.info().command().get().contains("B2SBackglassServerEXE"))).toList();

    if (pinUpProcesses.isEmpty()) {
      LOG.info("No remaining PinUP processes found, termination finished.");
      return true;
    }

    List<CompletableFuture<ProcessHandle>> exitFutures = new ArrayList<>();
    for (ProcessHandle pinUpProcess : pinUpProcesses) {
      String cmd = pinUpProcess.info().command().get();
      boolean b = pinUpProcess.destroyForcibly();
      LOG.info("Destroyed process '{}', result: {}", cmd, b);
      exitFutures.add(pinUpProcess.onExit());
    }

    // destroyForcibly() only requests termination, it does not wait for the process (and its open file handles,
    // e.g. media files it was playing) to actually be released, so wait here to avoid races with callers
    // that immediately try to overwrite media files these processes had open.
    try {
      CompletableFuture.allOf(exitFutures.toArray(new CompletableFuture[0])).get(5, TimeUnit.SECONDS);
    }
    catch (Exception e) {
      LOG.warn("Timed out waiting for PinUP processes to fully exit, file handles may still be held: {}", e.getMessage());
    }

    //actually redundant, but who knows what else is in there
    File showTaskbarExe = new File(getInstallationFolder(), "showtaskbar.exe");
    if (showTaskbarExe.exists()) {
      SystemCommandExecutor exec = new SystemCommandExecutor(List.of("showtaskbar.exe"));
      exec.setDir(getInstallationFolder());
      exec.executeCommandAsync();
    }
    else {
      LOG.info("Popper '{}' not found, nircmd.exe has been used before.", showTaskbarExe.getAbsolutePath());
    }

    return true;
  }

  @Override
  public boolean isFrontendRunning() {
    List<ProcessHandle> allProcesses = systemService.getProcesses();
    for (ProcessHandle p : allProcesses) {
      if (p.info().command().isPresent()) {
        String cmdName = p.info().command().get();
        if (cmdName.contains(PIN_UP_MENU)) {
          return true;
        }
      }
    }
    return false;
  }

  //-------------------------------
  // Recording

  @Override
  public boolean startFrontendRecording() {
    return restartFrontend(true);
  }

  @Override
  public boolean startGameRecording(Game game) {
    return launchGame(game, true);
  }

  @Override
  public void endGameRecording(Game game) {

  }

  @Override
  public void endFrontendRecording() {
    killFrontend();
  }

  //-------------------------------

  @Override
  public boolean restartFrontend() {
    killFrontend();

    try {
      List<String> params = Arrays.asList("cmd", "/c", "start", "PinUpMenu.exe");
      SystemCommandExecutor executor = new SystemCommandExecutor(params, false);
      executor.setDir(getInstallationFolder());
      executor.executeCommandAsync();

      systemService.waitForProcess("PinUpMenu.exe", 5, 3000);
      StringBuilder standardOutputFromCommand = executor.getStandardOutputFromCommand();
      StringBuilder standardErrorFromCommand = executor.getStandardErrorFromCommand();
      if (!StringUtils.isEmpty(standardErrorFromCommand.toString())) {
        LOG.error("Popper restart failed: {}", standardErrorFromCommand);
        return false;
      }
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to start PinUP Popper again: {}", e.getMessage(), e);
    }
    return false;
  }

  private boolean restartFrontend(boolean wait) {
    restartFrontend();
    if (wait) {
      if (!systemService.waitForProcess(PIN_UP_MENU, 10)) {
        LOG.warn("Failed to launch frontend, timeout.");
        return false;
      }
    }
    return true;
  }

  /**
   * Alternative
   * Thread.sleep(4000);
   * WinDef.HWND pinUPMenuPlayer = User32.INSTANCE.FindWindow(null, "PinUP Menu Player");
   * LOG.info("Found PopUP Menu player, sending window command");
   * DesktopWindow desktopWindow = player.get();
   * WinDef.HWND hwnd = desktopWindow.getHWND();
   * final int msg = 0x400 + 42;
   * User32.INSTANCE.PostMessage(hwnd, msg, new WinDef.WPARAM(6), new WinDef.LPARAM(game.getId()));
   */
  @Override
  public boolean launchGame(Game game) {
    restartFrontend(true);
    return launchGame(game, false);
  }

  private boolean launchGame(Game game, boolean wait) {
    pupLauncher.launch(game.getId());
    if (!wait) {
      return true;
    }

    try {
      ExecutorService executor = Executors.newSingleThreadExecutor();
      Future<Boolean> submit = executor.submit(new Callable<Boolean>() {
        @Override
        public Boolean call() throws Exception {
          while (!SystemService.isPinballEmulatorRunning()) {
            Thread.sleep(1000);
          }
          return true;
        }
      });

      return submit.get(EmulatorRecorderJob.EMULATOR_WAITING_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }
    catch (Exception e) {
      LOG.error("Waiting for frontend launch failed: {}", e.getMessage(), e);
    }
    return false;
  }

  private OffsetDateTime getOffsetDateTime(ResultSet rs, String column) throws SQLException {
    Timestamp timestamp = rs.getTimestamp(column);
    if (timestamp != null) {
      return OffsetDateTime.ofInstant(timestamp.toInstant(), ZoneId.systemDefault());
    }
    return null;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    try {
      this.pupLauncher = new PupLauncher();
      this.pupEventEmitter = new PupEventEmitter(this.getInstallationFolder());
    }
    catch (Exception e) {
      LOG.error("Failed to initialize PinUPConnector: {}", e.getMessage(), e);
    }
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }

  @EventListener(ApplicationReadyEvent.class)
  public void onApplicationReady() {
    // When this connector is not used, it is not initialized then dbFilePath is null and studio can't get settings
    if (dbFilePath != null) {
      PopperSettings settings = getSettings();
      //settings can be null for some t
      if (settings != null && settings.isAutoStart()) {
        File popperFolder = systemService.getPinupInstallationFolder();
        File popperMenu = new File(popperFolder, "PinUpMenu.exe");
        if (popperMenu.exists()) {
          SystemCommandExecutor executor = new SystemCommandExecutor(List.of(popperMenu.getName()));
          executor.setDir(popperFolder);
          executor.executeCommandAsync();
        }
        else {
          LOG.error("Failed to auto-start PinUP Popper Menu, file not found");
        }
      }
    }
  }
}
