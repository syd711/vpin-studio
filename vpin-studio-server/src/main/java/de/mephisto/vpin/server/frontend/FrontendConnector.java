package de.mephisto.vpin.server.frontend;

import java.io.File;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import de.mephisto.vpin.connectors.assets.TableAssetsAdapter;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.*;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.playlists.Playlist;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public interface FrontendConnector {
  /**
   * Let the Frontend initialize itself, called
   */
  void initializeConnector();

  Frontend getFrontend();

  TableAssetsAdapter<Game> getTableAssetAdapter();


  @NonNull
  File getInstallationFolder();

  //----------------------------------
  // Emulator Management

  List<GameEmulator> getEmulators();

  GameEmulator getEmulator(int emulatorId);

  boolean deleteEmulator(int emulatorId);

  GameEmulator saveEmulator(GameEmulator emulator);

  /**
   * Force refresh of the whole connector since they can have their own cache, e.g. emulators
   */
  void reloadCache();

  Game getGame(int id);

  @Nullable
  Game getGameByFilename(int emuId, String filename);

  @NonNull
  List<Game> getGamesByEmulator(int emuId);

  @NonNull
  List<Game> getGamesByFilename(String filename);

  @NonNull
  List<Integer> getCompetedGamesIds(@NonNull CompetitionType competitionType);

  @Nullable
  Game getGameByName(int emuId, String gameName);

  @Nullable
  Game getGameByDisplayName(int emuId, String gameName);

  int importGame(@NonNull TableDetails tableDetails);

  boolean deleteGame(int id);

  void deleteGames(int emuId);

  int getGameCount(int emuId);

  List<Integer> getGameIds(int emuId);

  @NonNull
  List<Game> getGames();

  //----------------------------------
  // Specific TableDetails managed in frontend database

  @Nullable
  TableDetails getTableDetails(int id);

  void updateTableFileUpdated(int id);

  TableDetails saveTableDetails(int id, TableDetails tableDetails);

  void vpsLink(int id, String extTableId, String extTableVersionId);

  /**
   * @return the VPS id of the information file of the table, for frontends that link tables by this id
   */
  @Nullable
  default String getTableInfoVpsId(int id) {
    return null;
  }

  /**
   * @return the VPS version id of the information file of the table, null if there is none or if the file is shared by
   * several tables
   */
  @Nullable
  default String getTableInfoVpsVersionId(int id) {
    return null;
  }

  /**
   * Removes the VPS ids from the information file of the table, for frontends that link tables by this id. Without
   * this, a table whose VPS link has been reset would be linked again.
   */
  default void removeTableInfoVpsId(int id) {
    //the information files of the other frontends are handled by the FrontendService
  }

  //----------------------------------
  // version and options 

  int getVersion();

  JsonSettings getSettings();

  void saveSettings(@NonNull Map<String, Object> data);

  //----------------------------------
  // Media management

  /**
   * Returns the strategy to access files.
   * By returning a null value, it tells the frontend does not support media
   */
  MediaAccessStrategy getMediaAccessStrategy();

  void setPupPackEnabled(@NonNull Game game, boolean enable);

  List<FrontendPlayerDisplay> getFrontendPlayerDisplays();

  /**
   * @return the file {@link #getFrontendPlayerDisplays()} are read from, null if the frontend has none
   */
  @Nullable
  default File getDisplayConfigFile() {
    return null;
  }

  /**
   * @return true if {@link #updateFrontendPlayerDisplay(FrontendPlayerDisplay, MonitorInfo, boolean)} is implemented.
   * The {@link FrontendPlayerDisplay#getTechnicalName()} of the displays must be set, their {@link DisplayEditing} only
   * if they can be switched to fullscreen.
   */
  default boolean isDisplayEditingSupported() {
    return false;
  }

  /**
   * Writes the size and position (desktop coordinates) of the display with the given technical name. The frontend is not
   * running.
   *
   * @param monitor    the monitor the display is placed on
   * @param fullscreen true if the display covers the monitor, only for displays that support it
   * @throws IllegalStateException if the file can't be changed
   */
  default void updateFrontendPlayerDisplay(@NonNull FrontendPlayerDisplay display, @NonNull MonitorInfo monitor, boolean fullscreen) throws IOException {
    throw new UnsupportedOperationException("The screens of the frontend can not be changed.");
  }

  //----------------------------------
  // Playlists management

  @NonNull
  Playlist getPlaylist(int id);

  @NonNull
  Playlist clearPlaylist(int id);

  @NonNull
  List<Playlist> getPlaylists();

  @NonNull
  Playlist getPlaylistTree();

  boolean deletePlaylist(int playlistId);

  Playlist savePlaylist(Playlist playlist);

  void savePlaylistOrder(PlaylistOrder playlistOrder);

  void addToPlaylist(int playlistId, int gameId, int favMode);

  void updatePlaylistGame(int playlistId, int gameId, int favMode);

  void deleteFromPlaylists(int gameId);

  void deleteFromPlaylist(int playlistId, int gameId);
  //----------------------------------

  // Statistics management

  @NonNull
  OffsetDateTime getStartDate();

  List<TableAlxEntry> getAlxData();

  @NonNull
  List<TableAlxEntry> getAlxData(int gameId);

  /**
   * @return the play statistics of the game, null if it has none. Unlike {@link #getAlxData(int)} they may come from a
   * cache, so this can be called for many games.
   */
  @Nullable
  default TableAlxEntry getGameStats(int gameId) {
    return getAlxData(gameId).stream().findFirst().orElse(null);
  }

  /**
   * @return true if the game is a (local or global) favorite of the frontend
   */
  boolean isFavorite(int gameId);

  boolean updateNumberOfPlaysForGame(int gameId, long value);

  boolean updateSecondsPlayedForGame(int gameId, long seconds);

  /**
   * Copies the play statistics (number of plays, last played, time played) of one game to another,
   * e.g. when a game is cloned. Frontends without a game id based statistics store ignore this.
   */
  default void copyStats(int sourceGameId, int targetGameId) {
  }

  /**
   * Sets the number of plays and last played date of a game, e.g. when it is restored from a backup.
   * Frontends without a game id based statistics store ignore this.
   */
  default void restoreStats(int gameId, @Nullable Integer numberPlays, @Nullable OffsetDateTime lastPlayed) {
  }

  /**
   * Hands over everything the frontend only knows by the id of a game, when a table is moved to another emulator and gets
   * a new entry there: the play statistics, the playlists incl. the favorites and the date the table has been added. The
   * values are merged if the target has been used already.
   */
  void transferGameData(int sourceGameId, int targetGameId);

  /**
   * @return the playlists with an SQL query that selects the tables of the source emulator, but not the ones of the
   * target emulator: moved tables would disappear from them
   */
  @NonNull
  default List<Playlist> getSqlPlaylistsToExtend(int sourceEmulatorId, int targetEmulatorId) {
    return List.of();
  }

  /**
   * Adds the target emulator to the queries of {@link #getSqlPlaylistsToExtend(int, int)}.
   */
  default void extendSqlPlaylists(int sourceEmulatorId, int targetEmulatorId) {
  }
  //----------------------------------

  // Pinup control management

  FrontendControl getFrontendControlFor(VPinScreen screen);

  FrontendControl getFrontendControl(String function);

  @NonNull
  FrontendControls getControls();

  //----------------------------------
  // UI Management

  boolean killFrontend();

  boolean isFrontendRunning();

  boolean restartFrontend();

  boolean launchGame(Game game);
  //----------------------------------
  // Recording

  boolean startFrontendRecording();

  boolean startGameRecording(Game game);

  void endGameRecording(Game game);

  void endFrontendRecording();
}
