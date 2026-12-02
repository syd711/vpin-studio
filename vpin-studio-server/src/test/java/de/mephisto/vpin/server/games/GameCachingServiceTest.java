package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.FilterSettings;
import de.mephisto.vpin.restclient.games.GameScoreValidation;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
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
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vps.VpsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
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
}
