package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.frontend.GameEntry;
import de.mephisto.vpin.server.frontend.GameEntryRepository;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

public class StandaloneConnectorTest {

  @TempDir
  File installFolder;

  private File executable(File folder, String name) throws IOException {
    File file = new File(folder, name);
    file.getParentFile().mkdirs();
    file.createNewFile();
    file.setExecutable(true);
    return file;
  }

  @Test
  void resolveExe_windows_findsVPinballExe() throws IOException {
    executable(installFolder, "VPinballX.exe");
    File x64 = executable(installFolder, "VPinballX64.exe");

    assertThat(StandaloneConnector.resolveExe(installFolder, null, true)).isEqualTo(x64);
  }

  @Test
  void resolveExe_windows_findsBgfxOnlyInstallation() throws IOException {
    // "Visual Pinball X 10.8.1" only ships VPinballX_BGFX64.exe
    File bgfx = executable(installFolder, "VPinballX_BGFX64.exe");

    assertThat(StandaloneConnector.resolveExe(installFolder, null, true)).isEqualTo(bgfx);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void resolveExe_standalone_prefersBgfxBuild() throws IOException {
    executable(installFolder, "VPinballX_GL");
    File bgfx = executable(installFolder, "VPinballX_BGFX");
    // the Windows binaries are not considered
    executable(installFolder, "VPinballX64.exe");

    assertThat(StandaloneConnector.resolveExe(installFolder, null, false)).isEqualTo(bgfx);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void resolveExe_standalone_ignoresFilesThatAreNotExecutable() throws IOException {
    File bgfx = executable(installFolder, "VPinballX_BGFX");
    bgfx.setExecutable(false);
    File gl = executable(installFolder, "VPinballX_GL");

    assertThat(StandaloneConnector.resolveExe(installFolder, null, false)).isEqualTo(gl);
  }

  @Test
  void resolveExe_configuredAbsoluteLauncher_isUsed(@TempDir File binFolder) throws IOException {
    executable(installFolder, "VPinballX_BGFX");
    File wrapper = executable(binFolder, "vpx-launch.sh");

    assertThat(StandaloneConnector.resolveExe(installFolder, wrapper.getAbsolutePath(), false)).isEqualTo(wrapper);
  }

  @Test
  void resolveExe_configuredRelativeLauncher_isResolvedAgainstInstallFolder() throws IOException {
    File build = executable(installFolder, "builds/5436/VPinballX_BGFX");

    assertThat(StandaloneConnector.resolveExe(installFolder, "builds/5436/VPinballX_BGFX", false)).isEqualTo(build);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void resolveExe_missingConfiguredLauncher_fallsBackToInstallFolder() throws IOException {
    File bgfx = executable(installFolder, "VPinballX_BGFX");

    assertThat(StandaloneConnector.resolveExe(installFolder, "/does/not/exist", false)).isEqualTo(bgfx);
  }

  @Test
  void resolveExe_nothingFound_returnsPlaceholderInInstallFolder() {
    File windows = StandaloneConnector.resolveExe(installFolder, null, true);
    File standalone = StandaloneConnector.resolveExe(installFolder, null, false);

    assertThat(windows).doesNotExist().hasName("vpx_not_found.exe").hasParent(installFolder);
    assertThat(standalone).doesNotExist().hasName("vpx_not_found").hasParent(installFolder);
  }

  //------------------------------------------------ table information file

  private static final String TABLE = "Star Trek (Williams 1993)/Star Trek (Williams 1993) VPW 1.1.vpx";

  private StandaloneConnector connector(File tablesFolder) {
    GameEmulator emulator = new GameEmulator();
    emulator.setId(1);
    emulator.setType(de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball);
    emulator.setGamesDirectory(tablesFolder.getAbsolutePath());
    StandaloneConnector connector = spy(new StandaloneConnector());
    doReturn(emulator).when(connector).getEmulator(1);
    return connector;
  }

  private File table(File tablesFolder) throws IOException {
    File table = new File(tablesFolder, TABLE);
    table.getParentFile().mkdirs();
    table.createNewFile();
    return table;
  }

  @Test
  void getGameFromDb_readsTableInformationFile() throws IOException {
    File table = table(installFolder);
    Files.writeString(new File(table.getParentFile(), "Star Trek (Williams 1993).info").toPath(),
        "{\"Info\": {\"Title\": \"Star Trek: TNG\", \"Manufacturer\": \"Williams\", \"Year\": 1993, \"VPSId\": \"abc123\"}}");

    TableDetails details = connector(installFolder).getGameFromDb(1, TABLE);

    assertThat(details.getGameDisplayName()).isEqualTo("Star Trek: TNG");
    assertThat(details.getManufacturer()).isEqualTo("Williams");
    assertThat(details.getGameYear()).isEqualTo(1993);
    assertThat(details.getWebGameId()).isEqualTo("abc123");
    // the name stays the file name, it is not editable in Standalone mode
    assertThat(details.getGameName()).isEqualTo("Star Trek (Williams 1993) VPW 1.1");
  }

  @Test
  void getGameFromDb_withoutInformationFile_usesFileName() throws IOException {
    table(installFolder);

    TableDetails details = connector(installFolder).getGameFromDb(1, TABLE);

    assertThat(details.getGameDisplayName()).isEqualTo("Star Trek (Williams 1993) VPW 1.1");
    assertThat(details.getWebGameId()).isNull();
  }

  @Test
  void updateGameInDb_writesTableInformationFile_andKeepsOtherFields() throws IOException {
    File table = table(installFolder);
    File info = new File(table.getParentFile(), "Star Trek (Williams 1993).info");
    Files.writeString(info.toPath(), "{\"Info\": {\"Title\": \"Star Trek: TNG\"}, \"User\": {\"Rating\": 8}}");
    StandaloneConnector connector = connector(installFolder);

    // e.g. a VPS link: the current details plus the VPS id, the title must survive
    TableDetails details = connector.getGameFromDb(1, TABLE);
    details.setWebGameId("abc123");
    details.setManufacturer("Williams");
    connector.updateGameInDb(1, TABLE, details);

    TableDetails reloaded = connector.getGameFromDb(1, TABLE);
    assertThat(reloaded.getGameDisplayName()).isEqualTo("Star Trek: TNG");
    assertThat(reloaded.getManufacturer()).isEqualTo("Williams");
    assertThat(reloaded.getWebGameId()).isEqualTo("abc123");
    assertThat(Files.readString(info.toPath())).contains("\"Rating\" : 8");
  }

  @Test
  void updateGameInDb_defaultDetails_createNoInformationFile() throws IOException {
    File table = table(installFolder);
    StandaloneConnector connector = connector(installFolder);

    connector.updateGameInDb(1, TABLE, connector.getGameFromDb(1, TABLE));

    assertThat(table.getParentFile().listFiles((dir, name) -> name.endsWith(".info"))).isEmpty();
  }

  @Test
  void updateGameInDb_ownTableData_createsInformationFileNamedAfterFolder() throws IOException {
    File table = table(installFolder);
    StandaloneConnector connector = connector(installFolder);

    TableDetails details = connector.getGameFromDb(1, TABLE);
    details.setGameDisplayName("Star Trek: The Next Generation");
    connector.updateGameInDb(1, TABLE, details);

    assertThat(new File(table.getParentFile(), "Star Trek (Williams 1993).info")).isFile();
    assertThat(connector.getGameFromDb(1, TABLE).getGameDisplayName()).isEqualTo("Star Trek: The Next Generation");
  }

  @Test
  void updateGameInDb_writesAndRemovesTags() throws IOException {
    File table = table(installFolder);
    File info = new File(table.getParentFile(), "Star Trek (Williams 1993).info");
    Files.writeString(info.toPath(), "{\"Info\": {\"Title\": \"TNG\"}, \"User\": {\"Rating\": 8}}");
    StandaloneConnector connector = connector(installFolder);

    TableDetails details = connector.getGameFromDb(1, TABLE);
    details.setTags("sci-fi, 90s");
    connector.updateGameInDb(1, TABLE, details);

    details = connector.getGameFromDb(1, TABLE);
    assertThat(details.getTags()).isEqualTo("sci-fi,90s");
    assertThat(Files.readString(info.toPath())).contains("\"Rating\" : 8");

    details.setTags("");
    connector.updateGameInDb(1, TABLE, details);

    assertThat(connector.getGameFromDb(1, TABLE).getTags()).isNull();
    assertThat(Files.readString(info.toPath())).contains("\"Rating\" : 8").doesNotContain("Tags");
  }

  @Test
  void updateGameInDb_tagsCreateInformationFile() throws IOException {
    table(installFolder);
    StandaloneConnector connector = connector(installFolder);

    TableDetails details = connector.getGameFromDb(1, TABLE);
    details.setTags("sci-fi");
    connector.updateGameInDb(1, TABLE, details);

    assertThat(connector.getGameFromDb(1, TABLE).getTags()).isEqualTo("sci-fi");
  }

  @Test
  void importGame_keepsTagsOfInformationFile() throws IOException {
    File table = table(installFolder);
    Files.writeString(new File(table.getParentFile(), "Star Trek (Williams 1993).info").toPath(),
        "{\"Info\": {\"Title\": \"TNG\"}, \"User\": {\"Tags\": [\"sci-fi\"]}}");
    StandaloneConnector connector = connector(installFolder);
    ReflectionTestUtils.setField(connector, "gameEntryRepository", mock(GameEntryRepository.class));
    ReflectionTestUtils.setField(connector, "mapFilenames", new HashMap<>());
    ReflectionTestUtils.setField(connector, "gamesByEmu", new HashMap<>(Map.of(1, new java.util.ArrayList<>())));

    TableDetails details = new TableDetails();
    details.setEmulatorId(1);
    details.setGameFileName(TABLE);
    details.setGameDisplayName("TNG");
    connector.importGame(details);

    assertThat(connector.getGameFromDb(1, TABLE).getTags()).isEqualTo("sci-fi");
  }

  //------------------------------------------------ rating, favorites and statistics

  private static final int GAME_ID = 7;

  private StandaloneConnector connectorWithGame() {
    StandaloneConnector connector = connector(installFolder);
    GameEntry entry = new GameEntry(1, TABLE, GAME_ID);
    ReflectionTestUtils.setField(connector, "gameEntryRepository", mock(GameEntryRepository.class));
    ReflectionTestUtils.setField(connector, "emulators", new HashMap<>(Map.of(1, connector.getEmulator(1))));
    ReflectionTestUtils.setField(connector, "mapFilenames", new HashMap<>(Map.of(GAME_ID, entry)));
    ReflectionTestUtils.setField(connector, "gamesByEmu", new HashMap<>(Map.of(1, new java.util.ArrayList<>(java.util.List.of(entry)))));
    return connector;
  }

  private File info(String json) throws IOException {
    File info = new File(new File(installFolder, TABLE).getParentFile(), "Star Trek (Williams 1993).info");
    Files.writeString(info.toPath(), json);
    // the cache is based on the time stamp
    info.setLastModified(System.currentTimeMillis() + (++infoVersion) * 5000L);
    return info;
  }

  private int infoVersion = 0;

  private static String vpx(int plays, int seconds) {
    return "{\"Info\": {\"Title\": \"TNG\"}, \"VPX\": {\"RunCount\": " + plays + ", \"RunTime\": " + seconds
        + ", \"LastRun\": \"2026-12-20T20:00:00Z\"}}";
  }

  @Test
  void rating_isConvertedToStars_andKeepsOddRatingsOfVpx() throws IOException {
    table(installFolder);
    File info = info("{\"Info\": {\"Title\": \"TNG\"}, \"User\": {\"Rating\": 7}}");
    StandaloneConnector connector = connector(installFolder);

    TableDetails details = connector.getGameFromDb(1, TABLE);
    assertThat(details.getGameRating()).isEqualTo(4);
    details.setManufacturer("Williams");
    connector.updateGameInDb(1, TABLE, details);
    assertThat(Files.readString(info.toPath())).contains("\"Rating\" : 7");

    details.setGameRating(5);
    connector.updateGameInDb(1, TABLE, details);
    assertThat(Files.readString(info.toPath())).contains("\"Rating\" : 10");

    details.setGameRating(0);
    connector.updateGameInDb(1, TABLE, details);
    assertThat(connector.getGameFromDb(1, TABLE).getGameRating()).isZero();
  }

  @Test
  void favorite_isStoredInInformationFile() throws IOException {
    table(installFolder);
    StandaloneConnector connector = connectorWithGame();
    assertThat(connector.loadFavorites()).isEmpty();

    connector.saveFavorite(GAME_ID, true);
    assertThat(connector.loadFavorites()).containsExactly(GAME_ID);

    connector.saveFavorite(GAME_ID, false);
    assertThat(connector.loadFavorites()).isEmpty();
  }

  @Test
  void statistics_addVpxCountersToPlaysOfTheStudio() throws IOException {
    table(installFolder);
    StandaloneConnector connector = connectorWithGame();
    assertThat(connector.getAlxData()).isEmpty();

    connector.addPlay(GAME_ID, 1, 60, java.time.Instant.parse("2026-12-01T20:00:00Z"));
    info(vpx(5, 300));

    var stat = connector.getAlxData(GAME_ID).getFirst();
    assertThat(stat.getNumberOfPlays()).isEqualTo(6);
    assertThat(stat.getTimePlayedSecs()).isEqualTo(360);
    assertThat(stat.getLastPlayed().toInstant()).isEqualTo("2026-12-20T20:00:00Z");
    assertThat(connector.getTableDetails(GAME_ID).getNumberPlays()).isEqualTo(6);
  }

  @Test
  void statistics_changedValues_keepCountingAndDoNotTouchVpxCounters() throws IOException {
    table(installFolder);
    File info = info(vpx(5, 300));
    StandaloneConnector connector = connectorWithGame();

    connector.updateNumberOfPlaysForGame(GAME_ID, 0);
    connector.updateSecondsPlayedForGame(GAME_ID, 100);
    assertThat(connector.getGameStat(GAME_ID).getNumberOfPlays()).isZero();
    assertThat(connector.getGameStat(GAME_ID).getTimePlayedSecs()).isEqualTo(100);
    assertThat(Files.readString(info.toPath())).isEqualTo(vpx(5, 300));

    info(vpx(6, 350));
    assertThat(connector.getGameStat(GAME_ID).getNumberOfPlays()).isEqualTo(1);
    assertThat(connector.getGameStat(GAME_ID).getTimePlayedSecs()).isEqualTo(150);
  }

  @Test
  void statistics_recreatedInformationFile_isCountedFromTheStart() throws IOException {
    table(installFolder);
    info(vpx(5, 300));
    StandaloneConnector connector = connectorWithGame();
    connector.updateNumberOfPlaysForGame(GAME_ID, 5);
    connector.updateSecondsPlayedForGame(GAME_ID, 300);

    info("{\"Info\": {\"Title\": \"TNG\"}}");
    connector.resetOutdatedInfoCounters(GAME_ID);
    info(vpx(1, 10));

    assertThat(connector.getGameStat(GAME_ID).getNumberOfPlays()).isEqualTo(6);
    assertThat(connector.getGameStat(GAME_ID).getTimePlayedSecs()).isEqualTo(310);
  }

  /** The .info file with the counters of VPX is moved with the table, so they must not be added twice */
  @Test
  void transferGameData_countersAreNotAddedTwice() throws IOException {
    table(installFolder);
    info(vpx(5, 300));
    StandaloneConnector connector = connectorWithGame();
    int targetId = GAME_ID + 1;
    String targetName = "Copy/" + new File(TABLE).getName();
    File targetFile = new File(new File(installFolder, TABLE).getParentFile().getParentFile(), targetName);
    targetFile.getParentFile().mkdirs();
    Files.writeString(targetFile.toPath(), "x");
    GameEntry source = new GameEntry(1, TABLE, GAME_ID);
    GameEntry target = new GameEntry(1, targetName, targetId);
    ReflectionTestUtils.setField(connector, "mapFilenames", new HashMap<>(Map.of(GAME_ID, source, targetId, target)));
    ReflectionTestUtils.setField(connector, "gamesByEmu", new HashMap<>(Map.of(1, new java.util.ArrayList<>(java.util.List.of(source, target)))));
    connector.addPlay(GAME_ID, 2, 60, java.time.Instant.parse("2026-12-01T20:00:00Z"));
    connector.saveFavorite(GAME_ID, true);

    connector.transferGameData(GAME_ID, targetId);
    assertThat(connector.getGameStat(targetId).getNumberOfPlays()).isEqualTo(7);
    assertThat(connector.getGameStat(targetId).getTimePlayedSecs()).isEqualTo(360);
    assertThat(connector.loadFavorites()).containsExactly(targetId);

    //an interrupted move that is repeated
    connector.transferGameData(GAME_ID, targetId);
    assertThat(connector.getGameStat(targetId).getNumberOfPlays()).isEqualTo(7);
  }

  //------------------------------------------------ competitions

  @Test
  void saveTableDetails_keepsCompetitionIds(@TempDir File tablesFolder) throws IOException {
    table(tablesFolder);
    StandaloneConnector connector = connector(tablesFolder);
    GameEntryRepository repository = mock(GameEntryRepository.class);
    GameEntry entry = new GameEntry(1, TABLE, 42);
    ReflectionTestUtils.setField(connector, "gameEntryRepository", repository);
    ReflectionTestUtils.setField(connector, "mapFilenames", new HashMap<>(Map.of(42, entry)));

    TableDetails details = connector.getTableDetails(42);
    details.setTourneyId("vps://competition/iscored/local/1");
    connector.saveTableDetails(42, details);

    assertThat(connector.getTableDetails(42).getTourneyId()).isEqualTo("vps://competition/iscored/local/1");
    verify(repository).save(entry);

    details.setTourneyId("");
    connector.saveTableDetails(42, details);

    assertThat(connector.getTableDetails(42).getTourneyId()).isEmpty();
  }

  //------------------------------------------------ table data and playlists

  private final Map<Integer, StandalonePlaylist> storedPlaylists = new java.util.TreeMap<>();
  private final Map<Integer, GameEntry> storedEntries = new java.util.TreeMap<>();

  /** a connector with one table whose repositories keep their data for the next one */
  private StandaloneConnector connectorWithRepositories(int... gameIds) {
    StandaloneConnector connector = connectorWithGame();
    GameEntryRepository entries = (GameEntryRepository) ReflectionTestUtils.getField(connector, "gameEntryRepository");
    StandalonePlaylistRepository playlists = mock(StandalonePlaylistRepository.class);
    ReflectionTestUtils.setField(connector, "playlistRepository", playlists);

    Map<Integer, GameEntry> loaded = new HashMap<>();
    for (int id : gameIds) {
      loaded.put(id, storedEntries.computeIfAbsent(id, i -> new GameEntry(1, i == GAME_ID ? TABLE : "Table " + i + ".vpx", i)));
    }
    ReflectionTestUtils.setField(connector, "mapFilenames", loaded);
    ReflectionTestUtils.setField(connector, "gamesByEmu", new HashMap<>(Map.of(1, new java.util.ArrayList<>(loaded.values()))));

    org.mockito.Mockito.when(entries.save(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> {
      GameEntry entry = i.getArgument(0);
      storedEntries.put(entry.getId(), entry);
      return entry;
    });
    org.mockito.Mockito.when(entries.existsById(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> storedEntries.containsKey(i.<Integer>getArgument(0)));
    org.mockito.Mockito.doAnswer(i -> storedEntries.remove(i.<Integer>getArgument(0))).when(entries).deleteById(org.mockito.ArgumentMatchers.any());
    org.mockito.Mockito.when(playlists.findAll()).thenAnswer(i -> new java.util.ArrayList<>(storedPlaylists.values()));
    org.mockito.Mockito.when(playlists.findById(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> java.util.Optional.ofNullable(storedPlaylists.get(i.<Integer>getArgument(0))));
    org.mockito.Mockito.when(playlists.save(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> {
      StandalonePlaylist playlist = i.getArgument(0);
      storedPlaylists.put(playlist.getId(), playlist);
      return playlist;
    });
    org.mockito.Mockito.doAnswer(i -> storedPlaylists.remove(i.<Integer>getArgument(0))).when(playlists).deleteById(org.mockito.ArgumentMatchers.any());
    ReflectionTestUtils.invokeMethod(connector, "reloadPlaylists");
    return connector;
  }

  @SuppressWarnings("unchecked")
  private static Map<Integer, de.mephisto.vpin.server.playlists.Playlist> playlistsOf(StandaloneConnector connector) {
    return (Map<Integer, de.mephisto.vpin.server.playlists.Playlist>) ReflectionTestUtils.getField(connector, "playlists");
  }

  private static java.util.List<Integer> gamesOf(StandaloneConnector connector, int playlistId) {
    return playlistsOf(connector).get(playlistId).getGames().stream().map(g -> g.getId()).toList();
  }

  private static de.mephisto.vpin.server.playlists.Playlist newPlaylist(String name) {
    de.mephisto.vpin.server.playlists.Playlist playlist = new de.mephisto.vpin.server.playlists.Playlist();
    playlist.setId(-1);
    playlist.setName(name);
    playlist.setMenuColor(0xFF0000);
    return playlist;
  }

  @Test
  void tableData_isStoredWithTheEntry_andSurvivesRestartAndRename() throws IOException {
    table(installFolder);
    StandaloneConnector connector = connectorWithRepositories(GAME_ID);

    TableDetails details = connector.getTableDetails(GAME_ID);
    details.setStatus(0);
    details.setGameTheme("Sci-Fi");
    details.setGameType("SS");
    details.setNumberOfPlayers(4);
    details.setNotes("Line 1\nLine \"2\"");
    details.setGameVersion("1.1");
    details.setMod(true);
    details.setManufacturer("Williams");
    connector.saveTableDetails(GAME_ID, details);
    // the information file is the only source of its fields
    assertThat(storedEntries.get(GAME_ID).getTableData()).contains("Sci-Fi").doesNotContain("Williams");

    connector = connectorWithRepositories(GAME_ID);
    details = connector.getTableDetails(GAME_ID);
    assertThat(details.getStatus()).isZero();
    assertThat(details.getGameTheme()).isEqualTo("Sci-Fi");
    assertThat(details.getNumberOfPlayers()).isEqualTo(4);
    assertThat(details.getNotes()).isEqualTo("Line 1\nLine \"2\"");
    assertThat(details.isMod()).isTrue();
    assertThat(details.getManufacturer()).isEqualTo("Williams");
    assertThat(connector.getGame(GAME_ID).isDisabled()).isTrue();
    assertThat(connector.getGame(GAME_ID).getVersion()).isEqualTo("1.1");
    assertThat(connector.getFrontend().getFieldLookups().getGameTheme()).containsExactly("Sci-Fi");
    assertThat(connector.getFrontend().getFieldLookups().getManufacturer()).containsExactly("Williams");

    details.setGameFileName("Star Trek (Williams 1993)/Renamed.vpx");
    details = connector.saveTableDetails(GAME_ID, details);
    assertThat(details.getGameFileName()).endsWith("Renamed.vpx");
    assertThat(details.getGameTheme()).isEqualTo("Sci-Fi");
    assertThat(details.getStatus()).isZero();
  }

  @Test
  void tableData_defaultValuesAreNotStored() throws IOException {
    table(installFolder);
    StandaloneConnector connector = connectorWithRepositories(GAME_ID);

    connector.saveTableDetails(GAME_ID, connector.getTableDetails(GAME_ID));

    assertThat(storedEntries.get(GAME_ID).getTableData()).isNull();
    assertThat(connector.getTableDetails(GAME_ID).getStatus()).isEqualTo(1);
  }

  @Test
  void tableData_ofTypesWithoutInformationFile_hasAllValues() {
    StandaloneConnector connector = connectorWithRepositories(GAME_ID);
    connector.getEmulator(1).setType(de.mephisto.vpin.restclient.frontend.EmulatorType.PinballArcade);

    TableDetails details = connector.getTableDetails(GAME_ID);
    details.setManufacturer("Williams");
    details.setGameRating(3);
    details.setTags("sci-fi");
    connector.saveTableDetails(GAME_ID, details);

    details = connectorWithRepositoriesOfSameType().getTableDetails(GAME_ID);
    assertThat(details.getManufacturer()).isEqualTo("Williams");
    assertThat(details.getGameRating()).isEqualTo(3);
    assertThat(details.getTags()).isEqualTo("sci-fi");
  }

  @Test
  void displayName_ofTypesWithoutInformationFile_isStoredIfChanged() {
    StandaloneConnector connector = connectorWithRepositories(GAME_ID);
    connector.getEmulator(1).setType(de.mephisto.vpin.restclient.frontend.EmulatorType.PinballArcade);
    String defaultName = connector.getTableDetails(GAME_ID).getGameDisplayName();

    TableDetails details = connector.getTableDetails(GAME_ID);
    details.setGameTheme("Sci-Fi");
    connector.saveTableDetails(GAME_ID, details);
    assertThat(storedEntries.get(GAME_ID).getTableData()).doesNotContain(defaultName);

    details.setGameDisplayName("My Name");
    connector.saveTableDetails(GAME_ID, details);
    connector = connectorWithRepositoriesOfSameType();
    assertThat(connector.getTableDetails(GAME_ID).getGameDisplayName()).isEqualTo("My Name");
    assertThat(connector.getGame(GAME_ID).getGameDisplayName()).isEqualTo("My Name");

    details.setGameDisplayName("");
    connector.saveTableDetails(GAME_ID, details);
    assertThat(connector.getTableDetails(GAME_ID).getGameDisplayName()).isEqualTo(defaultName);
  }

  @Test
  void displayName_ofZenTables_isNotChanged() {
    StandaloneConnector connector = connectorWithRepositories(GAME_ID);
    connector.getEmulator(1).setType(de.mephisto.vpin.restclient.frontend.EmulatorType.ZenFX);
    TableDetails details = connector.getTableDetails(GAME_ID);
    String defaultName = details.getGameDisplayName();

    details.setGameDisplayName("My Name");
    connector.saveTableDetails(GAME_ID, details);

    assertThat(connector.getTableDetails(GAME_ID).getGameDisplayName()).isEqualTo(defaultName);
  }

  @Test
  void displayName_ofVpxTables_isOnlyStoredInTheInformationFile() throws IOException {
    table(installFolder);
    StandaloneConnector connector = connectorWithRepositories(GAME_ID);
    TableDetails details = connector.getTableDetails(GAME_ID);
    details.setGameDisplayName("My Name");
    connector.saveTableDetails(GAME_ID, details);

    assertThat(connector.getTableDetails(GAME_ID).getGameDisplayName()).isEqualTo("My Name");
    assertThat(storedEntries.get(GAME_ID).getTableData()).isNull();
  }

  private StandaloneConnector connectorWithRepositoriesOfSameType() {
    StandaloneConnector connector = connectorWithRepositories(GAME_ID);
    connector.getEmulator(1).setType(de.mephisto.vpin.restclient.frontend.EmulatorType.PinballArcade);
    return connector;
  }

  @Test
  void importGame_storesTableData() throws IOException {
    table(installFolder);
    StandaloneConnector connector = connectorWithRepositories();
    TableDetails details = new TableDetails();
    details.setEmulatorId(1);
    details.setStatus(0);
    details.setGameFileName(TABLE);
    details.setGameDisplayName("TNG");
    details.setGameTheme("Sci-Fi");

    int id = connector.importGame(details);

    assertThat(connector.getTableDetails(id).getGameTheme()).isEqualTo("Sci-Fi");
    assertThat(storedEntries.get(id).getTableData()).contains("Sci-Fi");
  }

  @Test
  void playlists_createRenameChangeAndDelete() {
    StandaloneConnector connector = connectorWithRepositories(GAME_ID, 8);
    int first = connector.savePlaylist(newPlaylist("First")).getId();
    int second = connector.savePlaylist(newPlaylist("Second")).getId();
    assertThat(first).isPositive().isNotEqualTo(second);

    connector.addToPlaylist(first, 8, 0);
    connector.addToPlaylist(first, GAME_ID, 0);
    playlistsOf(connector).get(first).setName("Renamed");
    connector.savePlaylist(playlistsOf(connector).get(first));

    connector = connectorWithRepositories(GAME_ID, 8);
    assertThat(playlistsOf(connector).get(first).getName()).isEqualTo("Renamed");
    assertThat(playlistsOf(connector).get(first).getMenuColor()).isEqualTo(0xFF0000);
    assertThat(playlistsOf(connector).get(first).getEmulatorId()).isNull();
    assertThat(gamesOf(connector, first)).containsExactly(8, GAME_ID);

    connector.deleteFromPlaylist(first, 8);
    connector.deletePlaylist(second);
    connector = connectorWithRepositories(GAME_ID, 8);
    assertThat(playlistsOf(connector)).containsOnlyKeys(first);
    assertThat(gamesOf(connector, first)).containsExactly(GAME_ID);
  }

  @Test
  void playlists_deletedTableIsRemoved_unavailableTableIsKept() {
    StandaloneConnector connector = connectorWithRepositories(GAME_ID, 8, 9);
    int id = connector.savePlaylist(newPlaylist("First")).getId();
    connector.addToPlaylist(id, GAME_ID, 0);
    connector.addToPlaylist(id, 8, 0);
    connector.addToPlaylist(id, 9, 0);

    connector.deleteGame(8);
    assertThat(storedEntries).containsOnlyKeys(GAME_ID, 9);

    // the drive of table 9 is missing
    connector = connectorWithRepositories(GAME_ID);
    assertThat(gamesOf(connector, id)).containsExactly(GAME_ID);
    connector.deleteFromPlaylist(id, GAME_ID);

    connector = connectorWithRepositories(GAME_ID, 9);
    assertThat(gamesOf(connector, id)).containsExactly(9);
  }

  @Test
  void orphanedEntries_areKeptIfNoTableOfTheEmulatorIsFound() {
    GameEntry entry = new GameEntry(1, "Other.vpx", 99);
    assertThat(connectorWithRepositories().isOrphaned(entry)).isFalse();
    assertThat(connectorWithRepositories(GAME_ID).isOrphaned(entry)).isTrue();
    assertThat(connectorWithRepositories().isOrphaned(new GameEntry(2, "Other.vpx", 99))).isTrue();
  }
}
