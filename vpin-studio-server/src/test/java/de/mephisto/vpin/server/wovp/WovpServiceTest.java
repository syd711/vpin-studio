package de.mephisto.vpin.server.wovp;

import de.mephisto.vpin.connectors.wovp.models.ApiKeyValidationResponse;
import de.mephisto.vpin.restclient.wovp.WOVPSettings;
import de.mephisto.vpin.restclient.wovp.ScoreSubmit;
import de.mephisto.vpin.restclient.wovp.WovpStatus;
import de.mephisto.vpin.connectors.wovp.models.WovpPlayer;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.competitions.wovp.WOVPCompetitionSynchronizer;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.recorder.ScreenshotService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.connectors.wovp.Wovp;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

@ExtendWith(MockitoExtension.class)
public class WovpServiceTest {

  @Mock
  private PreferencesService preferencesService;
  @Mock
  private WOVPCompetitionSynchronizer wovpCompetitionSynchronizer;
  @Mock
  private GameService gameService;
  @Mock
  private GameStatusService gameStatusService;
  @Mock
  private ScreenshotService screenshotService;
  @Mock
  private CompetitionService competitionService;
  @Mock
  private SystemService systemService;
  @Mock
  private FrontendService frontendService;
  @Mock
  private FrontendStatusService frontendStatusService;
  @Mock
  private PlayerService playerService;

  @InjectMocks
  private WovpService service;

  private WOVPSettings wovpSettings;

  @BeforeEach
  void injectSettings() throws Exception {
    wovpSettings = new WOVPSettings();
    Field field = WovpService.class.getDeclaredField("wovpSettings");
    field.setAccessible(true);
    field.set(service, wovpSettings);
    org.mockito.Mockito.lenient().when(playerService.getBuildInPlayers()).thenAnswer(invocation -> new ArrayList<>(players));
  }

  private final List<Player> players = new ArrayList<>();

  private Player player(long id, String name, String apiKey) {
    Player player = new Player();
    player.setId(id);
    player.setName(name);
    player.setWovpApiKey(apiKey);
    players.add(player);
    return player;
  }

  // ---- validateKey ----

  @Test
  void findCompetition_matchesCopiesOfTheTable() {
    de.mephisto.vpin.server.competitions.Competition competition = new de.mephisto.vpin.server.competitions.Competition();
    competition.setGameId(1);
    competition.setVpsTableId("vps");
    competition.setVpsTableVersionId("v1");
    de.mephisto.vpin.server.games.Game copy = new de.mephisto.vpin.server.games.Game();
    copy.setId(2);
    copy.setExtTableId("vps");
    copy.setExtTableVersionId("v1");
    org.junit.jupiter.api.Assertions.assertTrue(WovpService.findCompetition(List.of(competition), copy).isPresent());
    copy.setExtTableVersionId("v2");
    org.junit.jupiter.api.Assertions.assertTrue(WovpService.findCompetition(List.of(competition), copy).isEmpty());
  }

  @Test
  void validateKey_returnsFailure_whenApiKeyIsNull() {
    ApiKeyValidationResponse response = service.validateKey(null);

    assertNotNull(response);
    assertFalse(response.isSuccess());
  }

  @Test
  void validateKey_returnsFailure_whenApiKeyIsEmpty() {
    ApiKeyValidationResponse response = service.validateKey("");

    assertNotNull(response);
    assertFalse(response.isSuccess());
  }

  // ---- submitScore ----

  @Test
  void submitScore_returnsError_whenWovpNotEnabled() {
    wovpSettings.setEnabled(false);
    WovpPlayer player = new WovpPlayer();

    ScoreSubmit result = service.submitScore(player, null, false);

    assertNotNull(result);
    assertNotNull(result.getErrorMessage());
    assertTrue(result.getErrorMessage().contains("not enabled"));
  }

  @Test
  void submitScore_returnsError_whenScoreSubmitterNotEnabled() {
    wovpSettings.setEnabled(true);
    wovpSettings.setUseScoreSubmitter(false);
    WovpPlayer player = new WovpPlayer();

    ScoreSubmit result = service.submitScore(player, null, false);

    assertNotNull(result);
    assertNotNull(result.getErrorMessage());
    assertTrue(result.getErrorMessage().contains("submitter not enabled"));
  }

  // ---- submitScore with explicit game id (pause menu test) ----

  @AfterEach
  void clearWovpCache() {
    Wovp.clearCache();
  }

  @SuppressWarnings("unchecked")
  private WovpPlayer cachedPlayer() throws Exception {
    WovpPlayer player = new WovpPlayer();
    player.setId("player-1");
    player.setApiKey("api-key");
    Field field = Wovp.class.getDeclaredField("players");
    field.setAccessible(true);
    ((Map<String, WovpPlayer>) field.get(null)).put(player.getId(), player);
    return player;
  }

  private void enableSubmitter() {
    wovpSettings.setEnabled(true);
    wovpSettings.setUseScoreSubmitter(true);
  }

  private GameStatus inactiveStatus() {
    GameStatus status = new GameStatus();
    status.setGameId(-1);
    return status;
  }

  @Test
  void submitScore_simulated_usesGivenGameId_whenNoGameIsActive() throws Exception {
    enableSubmitter();
    WovpPlayer player = cachedPlayer();
    Game game = new Game();
    game.setId(559);
    org.mockito.Mockito.when(gameService.getGame(559)).thenReturn(game);
    org.mockito.Mockito.when(competitionService.getWeeklyCompetitions()).thenReturn(Collections.emptyList());

    ScoreSubmit result = service.submitScore(player, null, true, 559);

    //the game check passed, the submit fails at the next step since there is no challenge for the game
    assertEquals(ServerMessages.msg("wovp.error.no_challenge"), result.getErrorMessage());
    org.mockito.Mockito.verifyNoInteractions(gameStatusService);
  }

  @Test
  void submitScore_real_ignoresGivenGameId_andRequiresActiveGame() throws Exception {
    enableSubmitter();
    WovpPlayer player = cachedPlayer();
    org.mockito.Mockito.when(gameStatusService.getStatus()).thenReturn(inactiveStatus());

    ScoreSubmit result = service.submitScore(player, null, false, 559);

    assertEquals(ServerMessages.msg("wovp.error.no_active_game"), result.getErrorMessage());
  }

  @Test
  void submitScore_simulated_withoutGameId_requiresActiveGame() throws Exception {
    enableSubmitter();
    WovpPlayer player = cachedPlayer();
    org.mockito.Mockito.when(gameStatusService.getStatus()).thenReturn(inactiveStatus());

    ScoreSubmit result = service.submitScore(player, null, true);

    assertEquals(ServerMessages.msg("wovp.error.no_active_game"), result.getErrorMessage());
  }

  // ---- getStatus ----

  @Test
  void getStatus_reportsLastSyncError_withoutValidation() {
    WOVPSettings settings = new WOVPSettings();
    settings.setEnabled(true);
    settings.setApiKey(1, "key");
    org.mockito.Mockito.when(preferencesService.getJsonPreference(eq(de.mephisto.vpin.restclient.PreferenceNames.WOVP_SETTINGS), eq(WOVPSettings.class))).thenReturn(settings);
    org.mockito.Mockito.when(wovpCompetitionSynchronizer.getLastSyncError()).thenReturn("WOVP return status code 401");
    org.mockito.Mockito.when(wovpCompetitionSynchronizer.getLastSyncErrorStatusCode()).thenReturn(401);

    de.mephisto.vpin.restclient.wovp.WovpStatus status = service.getStatus(false);

    assertTrue(status.isEnabled());
    assertTrue(status.isApiKeySet());
    assertTrue(status.getApiKeys().isEmpty());
    assertEquals("WOVP return status code 401", status.getSyncError());
    assertTrue(status.isSyncAuthorizationError());
  }

  @Test
  void getStatus_reportsMissingApiKey() {
    WOVPSettings settings = new WOVPSettings();
    settings.setEnabled(true);
    org.mockito.Mockito.when(preferencesService.getJsonPreference(eq(de.mephisto.vpin.restclient.PreferenceNames.WOVP_SETTINGS), eq(WOVPSettings.class))).thenReturn(settings);

    de.mephisto.vpin.restclient.wovp.WovpStatus status = service.getStatus(true);

    assertFalse(status.isApiKeySet());
    assertTrue(status.getApiKeys().isEmpty());
    assertNull(status.getSyncError());
  }

  // ---- API keys of the players ----

  private void stubSettings(WOVPSettings settings) {
    org.mockito.Mockito.when(preferencesService.getJsonPreference(eq(de.mephisto.vpin.restclient.PreferenceNames.WOVP_SETTINGS), eq(WOVPSettings.class))).thenReturn(settings);
  }

  @Test
  void getApiKeyEntries_listsDefaultPlayerFirst_thenUnassignedKeys() {
    player(1, "Anna", "key-anna");
    Player admin = player(2, "Bert", "key-bert");
    admin.setAdministrative(true);
    player(3, "Carl", null);
    wovpSettings.setApiKey(1, "key-legacy");
    //already assigned to a player, not listed twice
    wovpSettings.setApiKey(2, "key-anna");
    wovpSettings.setApiKey(3, "key-disabled");
    wovpSettings.setApiKeyEnabled(3, false);

    List<WovpService.ApiKeyEntry> entries = service.getApiKeyEntries(false);

    assertEquals(List.of("key-bert", "key-anna", "key-legacy"), entries.stream().map(WovpService.ApiKeyEntry::apiKey).toList());
    assertEquals(1, entries.get(2).index());
    assertEquals(4, service.getApiKeyEntries(true).size());
  }

  @Test
  void getPlayers_namesValidatedAccountsAfterTheStudioPlayer() throws Exception {
    player(7, "Matthias", "api-key");
    WovpPlayer account = cachedPlayer();
    account.setName("Matthias F.");

    List<WovpPlayer> result = service.getPlayers();

    assertEquals(1, result.size());
    assertEquals("Matthias", result.getFirst().getName());
    assertEquals("Matthias F.", result.getFirst().getAccountName());
    assertEquals(7L, result.getFirst().getStudioPlayerId());
    assertEquals("player-1", result.getFirst().getId());
  }

  @Test
  void getPlayers_skipsKeysThatAreNotValidated() {
    player(7, "Matthias", "unknown-key");
    assertTrue(service.getPlayers().isEmpty());
  }

  @Test
  void apiKeysChanged_keepsPlayers_whenKeysAreUnchanged() throws Exception {
    player(1, "Anna", "api-key");
    service.onApiKeysChanged();
    cachedPlayer();

    service.playerUpdated(players.getFirst());

    assertEquals(1, Wovp.getPlayers().size());
  }

  @Test
  void apiKeysChanged_dropsPlayers_whenTheKeyIsRemoved() throws Exception {
    Player anna = player(1, "Anna", "api-key");
    service.onApiKeysChanged();
    cachedPlayer();

    //no key left, so nothing is validated
    anna.setWovpApiKey(null);
    service.playerUpdated(anna);

    assertTrue(Wovp.getPlayers().isEmpty());
  }

  @Test
  void getApiKeyPlayers_returnsStudioPlayersAndUnassignedKeys() throws Exception {
    player(4, "Pinball Wizard", "api-key");
    wovpSettings.setApiKey(2, "unknown-key");
    WovpPlayer account = cachedPlayer();
    account.setName("Tommy W.");

    List<WovpStatus.WovpApiKeyStatus> result = service.getApiKeyPlayers();

    assertEquals(2, result.size());
    assertEquals(4L, result.get(0).getStudioPlayerId());
    assertEquals("Pinball Wizard", result.get(0).getStudioPlayerName());
    assertTrue(result.get(0).isValid());
    assertEquals("Tommy W.", result.get(0).getPlayerName());
    assertEquals(0, result.get(0).getIndex());
    assertNull(result.get(1).getStudioPlayerId());
    assertEquals(2, result.get(1).getIndex());
    assertFalse(result.get(1).isValid());
  }

  @Test
  void assignApiKey_movesTheKeyToThePlayer() throws Exception {
    stubSettings(wovpSettings);
    Player anna = player(1, "Anna", null);
    org.mockito.Mockito.when(playerService.getBuildInPlayer(1L)).thenReturn(anna);
    wovpSettings.setApiKey(3, "key-legacy");

    assertTrue(service.assignApiKey(3, 1));

    assertEquals("key-legacy", anna.getWovpApiKey());
    assertNull(wovpSettings.getApiKey(3));
    org.mockito.Mockito.verify(playerService).save(anna);
    org.mockito.Mockito.verify(preferencesService).savePreference(wovpSettings);
  }

  // ---- migration of the keys of older versions ----

  @Test
  void migrateLegacyApiKeys_assignsTheOnlyKeyToTheOnlyPlayer() throws Exception {
    stubSettings(wovpSettings);
    Player anna = player(1, "Anna", null);
    wovpSettings.setApiKey(1, "key-legacy");

    service.migrateLegacyApiKeys();

    assertEquals("key-legacy", anna.getWovpApiKey());
    assertNull(wovpSettings.getApiKey(1));
    assertTrue(wovpSettings.isLegacyKeysMigrated());
  }

  @Test
  void migrateLegacyApiKeys_assignsTheOnlyKeyToTheDefaultPlayer() throws Exception {
    stubSettings(wovpSettings);
    Player anna = player(1, "Anna", null);
    Player bert = player(2, "Bert", null);
    bert.setAdministrative(true);
    wovpSettings.setApiKey(3, "key-legacy");

    service.migrateLegacyApiKeys();

    //no request to WOVP is needed
    assertNull(anna.getWovpApiKey());
    assertEquals("key-legacy", bert.getWovpApiKey());
    assertNull(wovpSettings.getApiKey(3));
    assertTrue(wovpSettings.isLegacyKeysMigrated());
    org.mockito.Mockito.verify(playerService).save(bert);
  }

  @Test
  void migrateLegacyApiKeys_dropsKeysThatAPlayerAlreadyHas() throws Exception {
    stubSettings(wovpSettings);
    player(1, "Anna", "key-anna");
    player(2, "Bert", "key-bert");
    wovpSettings.setApiKey(1, "key-anna");
    wovpSettings.setApiKey(2, "key-bert");

    service.migrateLegacyApiKeys();

    assertNull(wovpSettings.getApiKey(1));
    assertNull(wovpSettings.getApiKey(2));
    assertTrue(wovpSettings.isLegacyKeysMigrated());
    org.mockito.Mockito.verify(playerService, org.mockito.Mockito.never()).save(any());
  }

  @Test
  void migrateLegacyApiKeys_keepsDisabledKeys() throws Exception {
    stubSettings(wovpSettings);
    Player anna = player(1, "Anna", null);
    wovpSettings.setApiKey(1, "key-legacy");
    wovpSettings.setApiKeyEnabled(1, false);

    service.migrateLegacyApiKeys();

    assertNull(anna.getWovpApiKey());
    assertEquals("key-legacy", wovpSettings.getApiKey(1));
    assertTrue(wovpSettings.isLegacyKeysMigrated());
  }

  @Test
  void migrateLegacyApiKeys_staysOpenWithoutPlayers() throws Exception {
    stubSettings(wovpSettings);
    wovpSettings.setApiKey(1, "key-legacy");

    service.migrateLegacyApiKeys();

    //the key is still used as unassigned key and is assigned to the first player that is created
    assertEquals("key-legacy", wovpSettings.getApiKey(1));
    assertFalse(wovpSettings.isLegacyKeysMigrated());
  }

  @Test
  void migrateLegacyApiKeys_runsOnlyOnce() throws Exception {
    wovpSettings.setLegacyKeysMigrated(true);
    stubSettings(wovpSettings);
    player(1, "Anna", null);
    wovpSettings.setApiKey(1, "key-legacy");

    service.migrateLegacyApiKeys();

    assertEquals("key-legacy", wovpSettings.getApiKey(1));
    org.mockito.Mockito.verify(preferencesService, org.mockito.Mockito.never()).savePreference(any(WOVPSettings.class), org.mockito.ArgumentMatchers.anyBoolean());
  }
}
