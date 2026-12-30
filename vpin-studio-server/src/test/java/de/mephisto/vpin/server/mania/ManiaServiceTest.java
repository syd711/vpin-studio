package de.mephisto.vpin.server.mania;

import de.mephisto.vpin.connectors.mania.AccountClient;
import de.mephisto.vpin.connectors.mania.CabinetClient;
import de.mephisto.vpin.connectors.mania.HighscoreClient;
import de.mephisto.vpin.connectors.mania.RestClient;
import de.mephisto.vpin.connectors.mania.VPinManiaClient;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.CabinetOnlineStatus;
import de.mephisto.vpin.connectors.mania.model.CabinetStatus;
import de.mephisto.vpin.connectors.mania.model.TableScore;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.mania.ManiaSettings;
import de.mephisto.vpin.restclient.mania.ManiaTableSyncResult;
import de.mephisto.vpin.server.VPinStudioServer;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vps.VpsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ManiaServiceTest {
  private static final Instant OLD = Instant.parse("2026-01-01T10:00:00Z");
  private static final Instant NEW = Instant.parse("2026-12-24T10:00:00Z");

  @Mock
  private GameService gameService;
  @Mock
  private VpsService vpsService;
  @Mock
  private ManiaServiceCache maniaServiceCache;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private VPinManiaClient maniaClient;
  @Mock
  private HighscoreClient highscoreClient;
  @Mock
  private CabinetClient cabinetClient;
  @Mock
  private RestClient restClient;
  @Mock(answer = Answers.RETURNS_DEEP_STUBS)
  private Game game;

  @InjectMocks
  private ManiaService maniaService;

  @TempDir
  File tempDir;

  private PendingScoreSubmissions pendingScores;
  private ManiaSettings settings;
  private boolean maniaEnabled;

  @BeforeEach
  void setUp() {
    maniaEnabled = VPinStudioServer.Features.MANIA_ENABLED;
    VPinStudioServer.Features.MANIA_ENABLED = true;

    settings = new ManiaSettings();
    settings.setApiKey("key");
    settings.setCabinetUuid("uuid");
    pendingScores = new PendingScoreSubmissions(new File(tempDir, "pending.txt"));
    ReflectionTestUtils.setField(maniaService, "maniaSettings", settings);
    ReflectionTestUtils.setField(maniaService, "maniaClient", maniaClient);
    ReflectionTestUtils.setField(maniaService, "pendingScores", pendingScores);
    when(preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class)).thenReturn(settings);
    when(maniaClient.getHighscoreClient()).thenReturn(highscoreClient);
    when(maniaClient.getCabinetClient()).thenReturn(cabinetClient);
    when(maniaClient.getRestClient()).thenReturn(restClient);

    VpsTable vpsTable = new VpsTable();
    vpsTable.setId("t1");
    vpsTable.setName("Table");
    when(vpsService.getTableById("t1")).thenReturn(vpsTable);
    when(game.getId()).thenReturn(1);
    when(game.getExtTableId()).thenReturn("t1");
    when(game.getExtTableVersionId()).thenReturn("v1");
    when(game.isDisabled()).thenReturn(false);
    when(gameService.getGame(1)).thenReturn(game);
    when(maniaServiceCache.getGamesByVpsId("t1")).thenReturn(List.of(game));
    Account account = new Account();
    account.setId(7);
    when(maniaServiceCache.getAccountForInitials("AAA")).thenReturn(account);
    when(highscoreClient.getDeniedScoresByTableId("t1")).thenReturn(List.of());
  }

  @AfterEach
  void tearDown() {
    VPinStudioServer.Features.MANIA_ENABLED = maniaEnabled;
  }

  private void mockScores(Score... scores) {
    when(highscoreService.getScoreSummaryWithDates(anyLong(), eq(game), eq(true))).thenReturn(new ScoreSummary(List.of(scores), OLD, "raw"));
  }

  private static Score score(long value, Instant createdAt) {
    return new Score(createdAt, 1, "AAA", null, String.valueOf(value), value, 1);
  }

  private List<TableScore> submittedScores(int count) throws Exception {
    ArgumentCaptor<TableScore> captor = ArgumentCaptor.forClass(TableScore.class);
    verify(highscoreClient, times(count)).submitOrUpdate(captor.capture());
    return captor.getAllValues();
  }

  // ---- score dates ----

  @Test
  void synchronizeHighscore_submitsNewerLowerScoreWithItsOwnDate() throws Exception {
    mockScores(score(1000, OLD), score(800, NEW), score(700, OLD));

    ManiaTableSyncResult result = maniaService.synchronizeHighscore("t1");

    List<TableScore> submitted = submittedScores(2);
    assertEquals(List.of(1000L, 800L), submitted.stream().map(TableScore::getScore).toList());
    assertEquals(OLD, submitted.get(0).getCreationDate().toInstant());
    assertEquals(NEW, submitted.get(1).getCreationDate().toInstant());
    //only the highscore is reported
    assertEquals(1, result.getResults().size());
  }

  @Test
  void synchronizeHighscore_marksScoresWithoutDate() throws Exception {
    mockScores(score(1000, null));
    when(highscoreService.getEstimatedScoreDate(anyLong(), eq(game), any())).thenReturn(NEW);

    maniaService.synchronizeHighscore("t1");

    TableScore submitted = submittedScores(1).getFirst();
    assertTrue(submitted.isCreationDateUnknown());
    assertEquals(NEW, submitted.getCreationDate().toInstant());
  }

  // ---- retry ----

  @Test
  void synchronizeHighscore_isRepeated_afterNetworkProblem() throws Exception {
    mockScores(score(1000, NEW));
    when(highscoreClient.submitOrUpdate(any())).thenThrow(new ResourceAccessException("timeout")).thenReturn(new TableScore());

    assertNotNull(maniaService.synchronizeHighscore("t1").getError());
    assertEquals(List.of("t1"), pendingScores.getAll());
    //survives a restart
    assertEquals(List.of("t1"), new PendingScoreSubmissions(new File(tempDir, "pending.txt")).getAll());

    assertNull(maniaService.synchronizeHighscore("t1").getError());
    assertTrue(pendingScores.getAll().isEmpty());
  }

  @Test
  void synchronizeHighscore_isRepeated_ifAccountsOrDeniedScoresAreNotAvailable() throws Exception {
    mockScores(score(1000, NEW));
    when(highscoreClient.getDeniedScoresByTableId("t1")).thenThrow(new ResourceAccessException("timeout"));
    maniaService.synchronizeHighscore("t1");
    assertEquals(List.of("t1"), pendingScores.getAll());

    pendingScores.clear();
    doThrow(new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR)).when(maniaServiceCache).preCache();
    maniaService.synchronizeHighscore("t1");
    assertEquals(List.of("t1"), pendingScores.getAll());
    verify(highscoreClient, never()).submitOrUpdate(any());
  }

  @Test
  void synchronizeHighscore_isNotRepeated_ifRejected() throws Exception {
    mockScores(score(1000, NEW));
    when(highscoreClient.submitOrUpdate(any())).thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN));

    maniaService.synchronizeHighscore("t1");
    assertTrue(pendingScores.getAll().isEmpty());
  }

  // ---- status ----

  @Test
  void applyStatus_respectsPrivacySettings() {
    CabinetStatus status = new CabinetStatus();
    when(game.getGameDisplayName()).thenReturn("Table");

    ManiaService.applyStatus(status, true, game, settings);
    assertEquals(CabinetOnlineStatus.online, status.getStatus());
    assertEquals("Table", status.getActiveGame());

    settings.setShowOnlineStatus(false);
    ManiaService.applyStatus(status, true, game, settings);
    assertEquals(CabinetOnlineStatus.offline, status.getStatus());
    assertNull(status.getActiveGame());
    assertNull(status.getActiveGameVpsTableId());

    //the Discord activity is a separate setting and ignored for offline cabinets
    settings.setShareDiscordActivity(true);
    ManiaService.applyStatus(status, true, game, settings);
    assertEquals(CabinetOnlineStatus.invisible, status.getStatus());
    assertNull(status.getActiveGame());
    assertEquals("t1", status.getActiveGameVpsTableId());

    ManiaService.applyStatus(status, true, null, settings);
    assertEquals(CabinetOnlineStatus.offline, status.getStatus());
  }

  // ---- deregistration ----

  @Test
  void deleteCabinet_keepsRegistration_ifDeletionFails() throws Exception {
    when(cabinetClient.deleteCabinet("uuid")).thenThrow(new ResourceAccessException("timeout"));

    assertFalse(maniaService.deleteCabinet());
    assertEquals("uuid", settings.getCabinetUuid());
    assertEquals("key", settings.getApiKey());
    verify(preferencesService, never()).savePreference(any());
  }

  @Test
  void deleteCabinet_removesRegistration() throws Exception {
    when(cabinetClient.deleteCabinet("uuid")).thenReturn(true);

    assertTrue(maniaService.deleteCabinet());
    assertNull(settings.getCabinetUuid());
    assertNull(settings.getApiKey());
    verify(preferencesService).savePreference(settings);
  }

  // ---- account cache ----

  @Test
  void accountCache_doesNotKeepFailedRequests() {
    de.mephisto.vpin.server.players.PlayerService playerService = mock(de.mephisto.vpin.server.players.PlayerService.class);
    de.mephisto.vpin.server.players.Player player = new de.mephisto.vpin.server.players.Player();
    player.setInitials("AAA");
    player.setManiaAccountUuid("acc");
    de.mephisto.vpin.server.players.Player unlinked = new de.mephisto.vpin.server.players.Player();
    unlinked.setInitials("BBB");
    when(playerService.getBuildInPlayers()).thenReturn(List.of(player, unlinked));
    AccountClient accountClient = mock(AccountClient.class);
    when(maniaClient.getAccountClient()).thenReturn(accountClient);
    when(accountClient.findAccountByUuid("acc")).thenThrow(new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR)).thenReturn(new Account());

    ManiaServiceCache cache = new ManiaServiceCache();
    ReflectionTestUtils.setField(cache, "playerService", playerService);
    ReflectionTestUtils.setField(cache, "gameService", gameService);
    cache.setManiaService(maniaService);

    assertThrows(ResponseStatusException.class, cache::preCache);
    assertFalse(cache.containsAccountForInitials("AAA"));
    cache.preCache();
    assertTrue(cache.containsAccountForInitials("AAA"));
    assertFalse(cache.containsAccountForInitials("BBB"));
    verify(accountClient, times(2)).findAccountByUuid(anyString());
  }
}
