package de.mephisto.vpin.server.games;

import de.mephisto.vpin.connectors.vps.matcher.VpsMatch;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.FilterSettings;
import de.mephisto.vpin.restclient.games.GameScoreValidation;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.system.ScoringDB;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.competitions.CompetitionLifecycleService;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.roms.RomService;
import de.mephisto.vpin.server.roms.ScanResult;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vps.VpsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class GameCachingServiceTest {

  @Mock
  private FrontendService frontendService;
  @Mock
  private EmulatorService emulatorService;
  @Mock
  private GameDetailsRepositoryService gameDetailsRepositoryService;
  @Mock
  private VPinMameRomAliasService VPinMameRomAliasService;
  @Mock
  private BackglassService backglassService;
  @Mock
  private VpsService vpsService;
  @Mock
  private GameValidationService gameValidationService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private AltSoundService altSoundService;
  @Mock
  private AltColorService altColorService;
  @Mock
  private PupPacksService pupPacksService;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private VPinMameService vPinMameService;
  @Mock
  private RomService romService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @Mock
  private CompetitionLifecycleService competitionLifecycleService;
  @Mock
  private SystemService systemService;

  @InjectMocks
  private GameCachingService service;

  @Test
  void clearCache_doesNotThrow() {
    assertDoesNotThrow(() -> service.clearCache());
  }

  @Test
  void clearCacheForEmulator_doesNotThrow() {
    assertDoesNotThrow(() -> service.clearCacheForEmulator(1));
  }

  @Test
  void preferenceChanged_updatesServerSettings_forServerSettingsKey() throws Exception {
    ServerSettings settings = new ServerSettings();
    when(preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class))
        .thenReturn(settings);

    service.preferenceChanged(PreferenceNames.SERVER_SETTINGS, null, null);

    verify(preferencesService).getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
  }

  @Test
  void preferenceChanged_ignoresOtherKeys() throws Exception {
    service.preferenceChanged("some.other.key", null, null);

    verify(preferencesService, never()).getJsonPreference(eq(PreferenceNames.SERVER_SETTINGS), any());
  }

  @Test
  void afterPropertiesSet_registersListenersAndLoadsSettings() throws Exception {
    ServerSettings settings = new ServerSettings();
    when(preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class))
        .thenReturn(settings);

    service.afterPropertiesSet();

    verify(VPinMameRomAliasService).setGameCachingService(service);
    verify(preferencesService).addChangeListener(service);
    verify(gameLifecycleService).addGameLifecycleListener(service);
    verify(gameLifecycleService).addGameDataChangedListener(service);
    verify(competitionLifecycleService).addCompetitionChangeListener(service);
    verify(emulatorService).addEmulatorChangeListener(service);
    verify(highscoreService).addHighscoreChangeListener(service);
  }

  //---------- cache behavior ---------------------

  private static final int EMU_ID = 1;

  private GameEmulator emulator;
  /**
   * The current frontend state, by game id.
   */
  private final Map<Integer, Game> frontendGames = new ConcurrentHashMap<>();

  private void setUpFrontend(Game... games) {
    emulator = new GameEmulator();
    emulator.setId(EMU_ID);
    emulator.setType(EmulatorType.MAME);
    emulator.setEnabled(true);

    for (Game game : games) {
      frontendGames.put(game.getId(), game);
    }

    lenient().when(emulatorService.getGameEmulator(EMU_ID)).thenReturn(emulator);
    lenient().when(frontendService.getGamesByEmulator(EMU_ID)).thenAnswer(i -> copyFrontendGames());
    lenient().when(frontendService.getOriginalGame(anyInt())).thenAnswer(i -> copyOf(frontendGames.get(i.<Integer>getArgument(0))));
    lenient().when(gameDetailsRepositoryService.findAll()).thenAnswer(i -> frontendGames.keySet().stream().map(GameCachingServiceTest::details).toList());
    lenient().when(gameDetailsRepositoryService.findByPupId(anyInt())).thenAnswer(i -> details(i.<Integer>getArgument(0)));
    lenient().when(preferencesService.getJsonPreference(PreferenceNames.FILTER_SETTINGS, FilterSettings.class)).thenReturn(new FilterSettings());
    lenient().when(gameValidationService.validate(any(), anyBoolean())).thenAnswer(i -> new ArrayList<>());
    lenient().when(gameValidationService.validateHighscoreStatus(any(), any(), any(), any(), any())).thenReturn(new GameScoreValidation());
  }

  private List<Game> copyFrontendGames() {
    return frontendGames.values().stream().map(this::copyOf).collect(Collectors.toList());
  }

  private Game copyOf(Game source) {
    if (source == null) {
      return null;
    }
    Game game = new Game();
    game.setId(source.getId());
    game.setGameDisplayName(source.getGameDisplayName());
    game.setRom(source.getRom());
    game.setTableName(source.getTableName());
    game.setEmulator(emulator);
    return game;
  }

  private static Game game(int id, String name, String rom) {
    Game game = new Game();
    game.setId(id);
    game.setGameDisplayName(name);
    game.setRom(rom);
    return game;
  }

  private static GameDetails details(int pupId) {
    GameDetails details = new GameDetails();
    details.setPupId(pupId);
    details.setCreatedAt(Instant.now());
    details.setUpdatedAt(Instant.now());
    return details;
  }

  @Test
  void matchesRom_isCaseInsensitiveAndCoversAliasAndTableName() {
    Game game = game(1, "Table", "afm_113b");
    game.setRomAlias("afm_alias");
    game.setTableName("afm_alt");

    assertTrue(GameCachingService.matchesRom(game, "AFM_113B"));
    assertTrue(GameCachingService.matchesRom(game, " afm_alias "));
    assertTrue(GameCachingService.matchesRom(game, "afm_alt"));
    assertFalse(GameCachingService.matchesRom(game, "afm"));
    assertFalse(GameCachingService.matchesRom(game, ""));
    assertFalse(GameCachingService.matchesRom(game, null));
  }

  @Test
  void getGamesByRom_usesTheCache() {
    setUpFrontend(game(1, "Attack", "afm_113b"), game(2, "Medieval", "mm_109c"));

    List<Game> first = service.getGamesByRom(EMU_ID, "AFM_113B");
    List<Game> second = service.getGamesByRom(EMU_ID, "afm_113b");

    assertEquals(1, first.size());
    assertEquals(1, first.getFirst().getId());
    assertSame(first.getFirst(), second.getFirst());
    verify(frontendService, times(1)).getGamesByEmulator(EMU_ID);
  }

  @Test
  void concurrentReads_fetchTheEmulatorOnlyOnce() throws Exception {
    setUpFrontend(game(1, "Attack", "afm_113b"));
    CountDownLatch fetchStarted = new CountDownLatch(1);
    when(frontendService.getGamesByEmulator(EMU_ID)).thenAnswer(i -> {
      fetchStarted.countDown();
      Thread.sleep(300);
      return copyFrontendGames();
    });

    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      Future<List<Game>> a = executor.submit(() -> service.getKnownGames(EMU_ID));
      assertTrue(fetchStarted.await(5, TimeUnit.SECONDS));
      Future<List<Game>> b = executor.submit(() -> service.getKnownGames(EMU_ID));

      assertEquals(1, a.get(5, TimeUnit.SECONDS).size());
      assertEquals(1, b.get(5, TimeUnit.SECONDS).size());
    }
    finally {
      executor.shutdownNow();
    }
    verify(frontendService, times(1)).getGamesByEmulator(EMU_ID);
  }

  @Test
  void invalidationDuringFetch_isNotOverwrittenByTheFetchedData() {
    setUpFrontend(game(1, "Old Name", "afm_113b"));
    when(frontendService.getGamesByEmulator(EMU_ID)).thenAnswer(i -> {
      List<Game> snapshot = copyFrontendGames();
      //the game is changed while the fetch is running
      frontendGames.put(1, game(1, "New Name", "afm_113b"));
      service.gameDataChanged(new GameDataChangedEvent(1, new TableDetails(), new TableDetails()));
      return snapshot;
    });

    service.getKnownGames(EMU_ID);

    assertEquals("New Name", service.getGame(1).getGameDisplayName());
  }

  @Test
  void highscoreChange_refreshesTheCachedGame() {
    setUpFrontend(game(1, "Old Name", "afm_113b"));
    Game cached = service.getKnownGames(EMU_ID).getFirst();

    frontendGames.put(1, game(1, "New Name", "afm_113b"));
    service.highscoreUpdated(cached, new Highscore());

    assertEquals("New Name", service.getGame(1).getGameDisplayName());
    assertEquals(1, service.getKnownGames(EMU_ID).size());
  }

  @Test
  void scriptChangedOutsideTheStudio_isScannedAgain(@TempDir File folder) throws Exception {
    File gameFile = new File(folder, "Table.vpx");
    Files.writeString(gameFile.toPath(), "NVOffset (2)");
    setUpFrontend();
    emulator.setType(EmulatorType.VisualPinball);
    GameDetails details = details(1);
    details.setNvOffset(2);
    when(gameDetailsRepositoryService.findByPupId(1)).thenReturn(details);
    when(frontendService.getOriginalGame(1)).thenAnswer(i -> {
      Game game = game(1, "Table", "spidermn");
      game.setEmulator(emulator);
      game.setGameFile(gameFile);
      game.setGameFileName(gameFile.getName());
      return game;
    });
    lenient().when(systemService.getScoringDatabase()).thenReturn(new ScoringDB());
    ScanResult scan = new ScanResult();
    scan.setNvOffset(2);
    when(romService.scanGameFile(any())).thenReturn(scan);

    //scanned by an older version, the NVOffset is checked once
    assertEquals(2, service.getGame(1).getNvOffset());
    assertEquals(2, service.invalidate(1).getNvOffset());
    verify(romService, times(1)).scanGameFile(any());

    Files.writeString(gameFile.toPath(), "' NVOffset (2)");
    scan.setNvOffset(0);
    assertEquals(0, service.invalidate(1).getNvOffset());
    verify(romService, times(2)).scanGameFile(any());

    //a new script override is noticed too
    Files.writeString(new File(folder, "Table.vbs").toPath(), "NVOffset (3)");
    scan.setNvOffset(3);
    assertEquals(3, service.invalidate(1).getNvOffset());
    assertEquals(3, service.invalidate(1).getNvOffset());
    verify(romService, times(3)).scanGameFile(any());

    //an unavailable drive keeps the last result
    assertTrue(gameFile.delete());
    assertEquals(3, service.invalidate(1).getNvOffset());
    verify(romService, times(3)).scanGameFile(any());
  }

  @Test
  void gameCreated_addsTheGameToTheLoadedEmulator() {
    setUpFrontend(game(1, "Attack", "afm_113b"));
    assertEquals(1, service.getKnownGames(EMU_ID).size());

    frontendGames.put(2, game(2, "Medieval", "mm_109c"));
    service.gameCreated(2);

    assertEquals(2, service.getKnownGames(EMU_ID).size());
    verify(frontendService, times(1)).getGamesByEmulator(EMU_ID);
  }

  @Test
  void gameDeleted_removesTheGame() {
    setUpFrontend(game(1, "Attack", "afm_113b"), game(2, "Medieval", "mm_109c"));
    assertEquals(2, service.getKnownGames(EMU_ID).size());

    frontendGames.remove(2);
    service.gameDeleted(2);

    assertEquals(1, service.getKnownGames(EMU_ID).size());
    assertNull(service.getGame(2));
  }

  @Test
  void invalidateByRom_refreshesOnlyMatchingGames() {
    setUpFrontend(game(1, "Attack", "afm_113b"), game(2, "Medieval", "mm_109c"));
    service.getKnownGames(EMU_ID);
    clearInvocations(frontendService);

    service.invalidateByRom(EMU_ID, "AFM_113B");

    verify(frontendService).getOriginalGame(1);
    verify(frontendService, never()).getOriginalGame(2);
  }

  //---------- VPS link by the information file (Standalone) ---------------------

  /**
   * The stored VPS links by game id. The real conditional update is covered by {@link GameDetailsVpsLinkTest}.
   */
  private final Map<Integer, String[]> storedLinks = new ConcurrentHashMap<>();
  private volatile String infoVpsId = "abc123";

  private void setUpStandalone(FrontendType frontendType) {
    setUpFrontend(game(1, "Twister", "twst_405"));
    emulator.setType(EmulatorType.VisualPinball);
    storedLinks.put(1, new String[]{null, null, null});

    lenient().when(frontendService.getFrontendType()).thenReturn(frontendType);
    lenient().when(frontendService.getTableInfoVpsId(1)).thenAnswer(i -> infoVpsId);
    lenient().when(vpsService.getTableById("abc123")).thenReturn(new VpsTable());
    lenient().when(vpsService.autoMatch(any(Game.class), eq(false))).thenAnswer(i -> match(i.getArgument(0), "v1", "1.1"));
    lenient().when(highscoreService.getHighscore(any(), anyBoolean(), any())).thenReturn(Optional.empty());
    lenient().when(systemService.getScoringDatabase()).thenReturn(mock(ScoringDB.class));
    lenient().when(gameDetailsRepositoryService.findAll()).thenAnswer(i -> List.of(storedDetails()));
    lenient().when(gameDetailsRepositoryService.findByPupId(1)).thenAnswer(i -> storedDetails());
    lenient().when(gameDetailsRepositoryService.linkVpsTableIfUnlinked(eq(1), any(), any(), any())).thenAnswer(i -> {
      if (storedLinks.get(1)[0] == null) {
        storedLinks.put(1, new String[]{i.getArgument(1), i.getArgument(2), i.getArgument(3)});
      }
      return storedDetails();
    });
  }

  private GameDetails storedDetails() {
    GameDetails details = details(1);
    details.setExtTableId(storedLinks.get(1)[0]);
    details.setExtTableVersionId(storedLinks.get(1)[1]);
    details.setTableVersion(storedLinks.get(1)[2]);
    details.setVpsAutoMatched(autoMatched);
    return details;
  }

  private static VpsMatch match(Game game, String versionId, String version) {
    VpsMatch match = new VpsMatch();
    match.setExtTableId(game.getExtTableId());
    match.setExtTableVersionId(versionId);
    match.setVersion(version);
    return match;
  }

  private void assertLink(Game game, String tableId, String versionId, String version) {
    assertEquals(tableId, game.getExtTableId());
    assertEquals(versionId, game.getExtTableVersionId());
    assertEquals(version, game.getVersion());
    assertArrayEquals(new String[]{tableId, versionId, version}, storedLinks.get(1));
  }

  @Test
  void tableInfoVpsId_linksAnAlreadyScannedTableOnce() {
    setUpStandalone(FrontendType.Standalone);

    assertLink(service.getGame(1), "abc123", "v1", "1.1");
    service.invalidate(1);

    assertLink(service.getKnownGames(EMU_ID).getFirst(), "abc123", "v1", "1.1");
    verify(vpsService, times(1)).autoMatch(any(Game.class), anyBoolean());
  }

  @Test
  void tableInfoVpsVersionId_isUsedIfItBelongsToTheVpsTable() {
    setUpStandalone(FrontendType.Standalone);
    VpsTableVersion version = new VpsTableVersion();
    version.setId("v5");
    VpsTable vpsTable = new VpsTable();
    vpsTable.setTableFiles(new ArrayList<>(List.of(version)));
    when(vpsService.getTableById("abc123")).thenReturn(vpsTable);

    when(frontendService.getTableInfoVpsVersionId(1)).thenReturn("other");
    assertLink(service.getGame(1), "abc123", "v1", "1.1");

    storedLinks.put(1, new String[]{null, null, null});
    when(frontendService.getTableInfoVpsVersionId(1)).thenReturn("v5");
    assertLink(service.invalidate(1), "abc123", "v5", "1.1");
  }

  @Test
  void tableInfoVpsId_linksTheTablesOfAFetch() {
    setUpStandalone(FrontendType.Standalone);

    assertLink(service.getKnownGames(EMU_ID).getFirst(), "abc123", "v1", "1.1");
  }

  @Test
  void tableInfoVpsId_withoutVersion_linksTheTable() {
    setUpStandalone(FrontendType.Standalone);
    when(vpsService.autoMatch(any(Game.class), eq(false))).thenAnswer(i -> match(i.getArgument(0), null, null));

    assertLink(service.getGame(1), "abc123", null, null);
  }

  @Test
  void tableInfoVpsId_failedAutoMatch_linksTheTable() {
    setUpStandalone(FrontendType.Standalone);
    when(vpsService.autoMatch(any(Game.class), eq(false))).thenThrow(new IllegalStateException("test"));

    assertLink(service.getGame(1), "abc123", null, null);
  }

  @Test
  void tableInfoVpsId_failedSave_returnsTheGameWithoutLink() {
    setUpStandalone(FrontendType.Standalone);
    doThrow(new IllegalStateException("test")).when(gameDetailsRepositoryService).linkVpsTableIfUnlinked(anyInt(), any(), any(), any());

    assertLink(service.getGame(1), null, null, null);
  }

  @Test
  void tableInfoVpsId_unknownOrMissingId_isNotLinked() {
    setUpStandalone(FrontendType.Standalone);
    for (String id : new String[]{"unknown", "", null}) {
      infoVpsId = id;
      assertLink(service.invalidate(1), null, null, null);
    }
    verify(vpsService, never()).autoMatch(any(Game.class), anyBoolean());
  }

  @Test
  void tableInfoVpsId_existingLinkIsKept() {
    setUpStandalone(FrontendType.Standalone);
    storedLinks.put(1, new String[]{"def456", null, null});

    assertLink(service.getGame(1), "def456", null, null);
    verify(vpsService, never()).autoMatch(any(Game.class), anyBoolean());
  }

  @Test
  void tableInfoVpsId_linksFuturePinballTables() {
    setUpStandalone(FrontendType.Standalone);
    emulator.setType(EmulatorType.FuturePinball);

    assertLink(service.getGame(1), "abc123", "v1", "1.1");
  }

  /**
   * The ids of the bundled table lists can't be removed.
   */
  @Test
  void tableInfoVpsId_resetLinkOfASteamTableStaysReset() {
    setUpStandalone(FrontendType.Standalone);
    emulator.setType(EmulatorType.ZenFX3);
    autoMatched = true;
    assertLink(service.getGame(1), null, null, null);

    autoMatched = false;
    assertLink(service.invalidate(1), "abc123", "v1", "1.1");
  }

  @Test
  void tableInfoVpsId_otherFrontendsAreNotLinked() {
    setUpStandalone(FrontendType.Popper);

    assertLink(service.getGame(1), null, null, null);
    verify(frontendService, never()).getTableInfoVpsId(anyInt());
  }

  @Test
  void tableInfoVpsId_linkedByTheUserDuringAFetch_isNotOverwritten() {
    setUpStandalone(FrontendType.Standalone);
    when(vpsService.autoMatch(any(Game.class), eq(false))).thenAnswer(i -> {
      storedLinks.put(1, new String[]{"abc123", "v7", "7.0"});
      return match(i.getArgument(0), "v1", "1.1");
    });

    assertLink(service.getKnownGames(EMU_ID).getFirst(), "abc123", "v7", "7.0");
  }

  @Test
  void tableInfoVpsId_resetByTheUserDuringABuild_isNotLinkedAgain() {
    setUpStandalone(FrontendType.Standalone);
    when(vpsService.autoMatch(any(Game.class), eq(false))).thenAnswer(i -> {
      infoVpsId = null;
      return match(i.getArgument(0), "v1", "1.1");
    });

    assertLink(service.getGame(1), null, null, null);
  }

  //---------- automatic VPS match (Standalone) ---------------------

  private volatile boolean autoMatched = false;

  /**
   * A table without VPS id in its information file.
   */
  private void setUpAutoMatch(String tableId, String versionId, String version) {
    setUpStandalone(FrontendType.Standalone);
    infoVpsId = null;
    lenient().when(vpsService.isLoaded()).thenReturn(true);
    lenient().when(vpsService.autoMatch(any(Game.class), eq(false))).thenAnswer(i -> {
      VpsMatch match = match(i.getArgument(0), versionId, version);
      match.setExtTableId(tableId);
      return match;
    });
    lenient().when(gameDetailsRepositoryService.saveVpsAutoMatch(eq(1), any(), any(), any())).thenAnswer(i -> {
      if (!autoMatched && storedLinks.get(1)[0] == null) {
        storedLinks.put(1, new String[]{i.getArgument(1), i.getArgument(2), i.getArgument(3)});
      }
      autoMatched = true;
      return storedDetails();
    });
  }

  @Test
  void autoMatch_linksATableWithoutInfoVpsIdOnce() {
    setUpAutoMatch("abc123", "v1", "1.1");

    assertLink(service.getKnownGames(EMU_ID).getFirst(), "abc123", "v1", "1.1");
    service.invalidate(1);

    verify(vpsService, times(1)).autoMatch(any(Game.class), anyBoolean());
  }

  @Test
  void autoMatch_withoutResult_isNotRepeated() {
    setUpAutoMatch(null, null, "1.1");

    assertLink(service.getGame(1), null, null, null);
    assertLink(service.invalidate(1), null, null, null);

    verify(vpsService, times(1)).autoMatch(any(Game.class), anyBoolean());
  }

  @Test
  void autoMatch_resetLinkIsKept() {
    setUpAutoMatch("abc123", "v1", "1.1");
    autoMatched = true;

    assertLink(service.getGame(1), null, null, null);
    verify(vpsService, never()).autoMatch(any(Game.class), anyBoolean());
  }

  @Test
  void autoMatch_waitsForTheVpsDatabase() {
    setUpAutoMatch("abc123", "v1", "1.1");
    when(vpsService.isLoaded()).thenReturn(false);
    assertLink(service.getGame(1), null, null, null);

    when(vpsService.isLoaded()).thenReturn(true);
    assertLink(service.invalidate(1), "abc123", "v1", "1.1");
  }

  @Test
  void autoMatch_otherFrontendsAreNotMatched() {
    setUpAutoMatch("abc123", "v1", "1.1");
    when(frontendService.getFrontendType()).thenReturn(FrontendType.Popper);

    assertLink(service.getGame(1), null, null, null);
    verify(vpsService, never()).autoMatch(any(Game.class), anyBoolean());
  }

  /**
   * Listed tables get their details and VPS link, uploads and copies have their own VPS match option.
   */
  @Test
  void autoMatch_newTable_onlyIfItWasNotInstalledByTheStudio() {
    setUpAutoMatch("abc123", "v1", "1.1");
    when(romService.scanGameFile(any())).thenReturn(new ScanResult());
    AtomicReference<GameDetails> saved = new AtomicReference<>();
    when(gameDetailsRepositoryService.findByPupId(1)).thenAnswer(i -> saved.get());
    doAnswer(i -> {
      saved.set(i.getArgument(0));
      return null;
    }).when(gameDetailsRepositoryService).saveAndFlush(any());

    service.scanGame(1, true);
    assertEquals(1, saved.get().getPupId());
    verify(vpsService, never()).autoMatch(any(Game.class), anyBoolean());

    saved.set(null);
    assertLink(service.invalidate(1), "abc123", "v1", "1.1");
  }
}
