package de.mephisto.vpin.server.webhooks;

import com.sun.net.httpserver.HttpServer;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.webhooks.*;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class WebhooksServiceTest {

  private static final String ENDPOINT = "http://localhost:9999/hook";

  @Mock
  private PreferencesService preferencesService;

  @Mock
  private HighscoreService highscoreService;

  @Mock
  private GameLifecycleService gameLifecycleService;

  @Mock
  private FrontendStatusService frontendStatusService;

  @Mock
  private PlayerService playerService;

  @Mock
  private GameService gameService;

  @Mock
  private WebhooksRestClient restClient;

  @InjectMocks
  private WebhooksService webhooksService;

  private WebhookSettings webhookSettings;

  @BeforeEach
  void setUp() throws Exception {
    webhookSettings = new WebhookSettings();
    when(preferencesService.getJsonPreference(eq(PreferenceNames.WEBHOOK_SETTINGS), eq(WebhookSettings.class)))
        .thenAnswer(inv -> webhookSettings);
    when(restClient.send(anyString(), anyString(), any(), anyMap())).thenAnswer(inv -> ok());
    webhooksService.setWebhooksRestClient(restClient);
    webhooksService.preferenceChanged(PreferenceNames.WEBHOOK_SETTINGS, null, null);
  }

  private static WebhookDeliveryResult ok() {
    WebhookDeliveryResult result = new WebhookDeliveryResult();
    result.setSuccess(true);
    result.setHttpStatus(200);
    return result;
  }

  private WebhookSet addSet(String name) throws Exception {
    WebhookSet set = new WebhookSet();
    set.setUuid(UUID.randomUUID().toString());
    set.setName(name);
    for (WebhookType type : WebhookType.values()) {
      set.getWebhook(type).setEndpoint(ENDPOINT + "/" + type.name());
    }
    webhookSettings.getSets().add(set);
    webhooksService.preferenceChanged(PreferenceNames.WEBHOOK_SETTINGS, null, null);
    return set;
  }

  private Player player(long id) {
    Player player = new Player();
    player.setId(id);
    player.setName("Player " + id);
    player.setInitials("ABC");
    return player;
  }

  private void awaitIdle() throws InterruptedException {
    assertTrue(webhooksService.awaitIdle(5000));
  }

  // ---- preferenceChanged ----

  @Test
  void preferenceChanged_ignoresUnrelatedKeys() throws Exception {
    webhooksService.preferenceChanged("some.other.key", null, null);
    verify(preferencesService, times(1)).getJsonPreference(eq(PreferenceNames.WEBHOOK_SETTINGS), eq(WebhookSettings.class));
  }

  // ---- registration ----

  @Test
  void afterPropertiesSet_registersAllListeners() throws Exception {
    webhooksService.afterPropertiesSet();
    verify(playerService).addPlayerLifecycleListener(webhooksService);
    verify(gameLifecycleService).addGameLifecycleListener(webhooksService);
    verify(highscoreService).addHighscoreChangeListener(webhooksService);
    verify(frontendStatusService).addTableStatusChangeListener(webhooksService);
  }

  @Test
  void afterPropertiesSet_assignsMissingUuids() throws Exception {
    WebhookSet set = new WebhookSet();
    set.setName("No uuid");
    webhookSettings.getSets().add(set);

    webhooksService.afterPropertiesSet();

    assertNotNull(set.getUuid());
    verify(preferencesService).savePreference(webhookSettings);
  }

  // ---- save / delete ----

  @Test
  void save_addsNewWebhookSet() throws Exception {
    WebhookSet newSet = new WebhookSet();
    newSet.setUuid(UUID.randomUUID().toString());
    newSet.setName("Discord");

    WebhookSet result = webhooksService.save(newSet);

    assertSame(newSet, result);
    assertTrue(webhookSettings.getSets().contains(newSet));
    verify(preferencesService).savePreference(webhookSettings);
  }

  @Test
  void save_replacesExistingSetWithSameUuid() throws Exception {
    WebhookSet original = addSet("Original");
    WebhookSet updated = new WebhookSet();
    updated.setUuid(original.getUuid());
    updated.setName("Updated");

    webhooksService.save(updated);

    assertEquals(1, webhookSettings.getSets().size());
    assertEquals("Updated", webhookSettings.getSets().getFirst().getName());
  }

  @Test
  void save_generatesUuidWhenMissing_andKeepsWorking() throws Exception {
    WebhookSet first = new WebhookSet();
    first.setName("First");
    webhooksService.save(first);
    assertNotNull(first.getUuid());

    WebhookSet second = new WebhookSet();
    second.setName("Second");
    assertDoesNotThrow(() -> webhooksService.save(second));
    assertEquals(2, webhookSettings.getSets().size());
  }

  @Test
  void save_rejectsBlankName() {
    WebhookSet set = new WebhookSet();
    assertThrows(IllegalArgumentException.class, () -> webhooksService.save(set));
  }

  @Test
  void delete_removesMatchingUuidOnly() throws Exception {
    WebhookSet toDelete = addSet("A");
    WebhookSet toKeep = addSet("B");

    assertTrue(webhooksService.delete(toDelete.getUuid()));

    assertEquals(1, webhookSettings.getSets().size());
    assertEquals(toKeep.getUuid(), webhookSettings.getSets().getFirst().getUuid());
  }

  @Test
  void delete_returnsFalse_forUnknownUuid() throws Exception {
    addSet("A");
    assertFalse(webhooksService.delete("nonexistent"));
    verify(preferencesService, never()).savePreference(any(WebhookSettings.class));
  }

  @Test
  void settingsRemove_matchesUuidNotName() throws Exception {
    WebhookSet a = addSet("Webhooks");
    addSet("Webhooks");

    webhookSettings.remove(a);

    assertEquals(1, webhookSettings.getSets().size());
  }

  // ---- dispatching ----

  @Test
  void disabledSet_doesNotFire() throws Exception {
    WebhookSet set = addSet("Disabled");
    set.setEnabled(false);

    webhooksService.playerCreated(player(1));
    awaitIdle();

    verify(restClient, never()).send(anyString(), anyString(), any(), anyMap());
  }

  @Test
  void unsubscribedEvent_doesNotFire() throws Exception {
    WebhookSet set = addSet("Set");
    set.getPlayers().setSubscribe(new ArrayList<>(List.of(WebhookEventType.create)));

    webhooksService.playerUpdated(player(1));
    webhooksService.playerDeleted(player(1));
    awaitIdle();
    verify(restClient, never()).send(anyString(), anyString(), any(), anyMap());

    webhooksService.playerCreated(player(1));
    awaitIdle();
    verify(restClient).send(eq("POST"), eq(ENDPOINT + "/player"), any(), anyMap());
  }

  @Test
  void invalidEndpoint_doesNotFire() throws Exception {
    WebhookSet set = addSet("Set");
    set.getPlayers().setEndpoint("file:///c:/temp");

    webhooksService.playerCreated(player(1));
    awaitIdle();

    verify(restClient, never()).send(anyString(), anyString(), any(), anyMap());
  }

  @Test
  @SuppressWarnings("unchecked")
  void playerUpdate_usesConfiguredMethod_andSendsPayload() throws Exception {
    WebhookSet set = addSet("Set");
    set.getPlayers().setUpdateMethod(WebhookHttpMethod.POST);
    set.getPlayers().getParameters().put("token", "secret");

    webhooksService.playerUpdated(player(7));
    awaitIdle();

    ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
    verify(restClient).send(eq("POST"), eq(ENDPOINT + "/player"), body.capture(), anyMap());
    Map<String, Object> payload = body.getValue();
    assertEquals(7L, payload.get("id"));
    assertEquals("secret", payload.get("token"));
    assertEquals("player", payload.get("type"));
    assertEquals("update", payload.get("event"));
    assertEquals("Set", payload.get("webhookSet"));
    assertNotNull(payload.get("timestamp"));
    assertEquals("Player 7", ((Map<String, Object>) payload.get("data")).get("name"));
    // the settings are not mutated by the dispatch
    assertFalse(set.getPlayers().getParameters().containsKey("id"));
  }

  @Test
  void update_defaultsToPut() throws Exception {
    addSet("Set");
    webhooksService.playerUpdated(player(1));
    awaitIdle();
    verify(restClient).send(eq("PUT"), eq(ENDPOINT + "/player"), any(), anyMap());
  }

  @Test
  void delete_sendsDeleteWithIdAndQueryParameters() throws Exception {
    WebhookSet set = addSet("Set");
    set.getPlayers().getParameters().put("token", "a b");
    set.getPlayers().getHeaders().put("Authorization", "Bearer x");

    webhooksService.playerDeleted(player(3));
    awaitIdle();

    verify(restClient).send(eq("DELETE"), eq(ENDPOINT + "/player/3?token=a+b"), isNull(), eq(Map.of("Authorization", "Bearer x")));
  }

  @Test
  @SuppressWarnings("unchecked")
  void concurrentEvents_sendEachIdOnce() throws Exception {
    addSet("Set");
    List<Long> ids = Collections.synchronizedList(new ArrayList<>());
    when(restClient.send(anyString(), anyString(), any(), anyMap())).thenAnswer(inv -> {
      Map<String, Object> body = inv.getArgument(2);
      ids.add((Long) body.get("id"));
      return ok();
    });

    for (long i = 0; i < 50; i++) {
      webhooksService.playerUpdated(player(i));
    }
    awaitIdle();

    assertEquals(50, ids.size());
    assertEquals(50, new HashSet<>(ids).size());
    // sent in event order
    for (int i = 0; i < 50; i++) {
      assertEquals((long) i, ids.get(i));
    }
  }

  @Test
  void gameUpdated_isIgnored_gameEdited_fires() throws Exception {
    addSet("Set");

    webhooksService.gameUpdated(5);
    awaitIdle();
    verify(restClient, never()).send(anyString(), anyString(), any(), anyMap());

    webhooksService.gameEdited(5);
    awaitIdle();
    verify(restClient).send(eq("PUT"), eq(ENDPOINT + "/game"), any(), anyMap());
  }

  @Test
  void pause_usesLastLaunchedGame_whenStatusHasNoGame() throws Exception {
    addSet("Set");
    Game game = mock(Game.class);
    when(game.getId()).thenReturn(42);
    TableStatusChangedEvent event = mock(TableStatusChangedEvent.class);
    when(event.getGame()).thenReturn(game);

    webhooksService.tableLaunched(event);
    webhooksService.notifyGamePauseHooks(-1, WebhookEventType.update);
    awaitIdle();

    AtomicReference<Object> pauseId = new AtomicReference<>();
    verify(restClient).send(eq("PUT"), eq(ENDPOINT + "/pause"), argThat(body -> {
      pauseId.set(body.get("id"));
      return true;
    }), anyMap());
    assertEquals(42L, pauseId.get());
  }

  @Test
  void lastResult_isStored() throws Exception {
    WebhookSet set = addSet("Set");
    webhooksService.playerCreated(player(1));
    awaitIdle();

    List<WebhookDeliveryResult> status = webhooksService.getStatus();
    assertEquals(1, status.size());
    assertEquals(set.getUuid(), status.getFirst().getSetUuid());
    assertEquals(WebhookType.player, status.getFirst().getType());
    assertTrue(status.getFirst().isSuccess());
  }

  @Test
  void test_rejectsInvalidUrl() {
    Webhook webhook = new Webhook();
    webhook.setEndpoint("ftp://host/x");
    WebhookTestRequest request = new WebhookTestRequest();
    request.setType(WebhookType.game);
    request.setWebhook(webhook);

    WebhookDeliveryResult result = webhooksService.test(request);

    assertFalse(result.isSuccess());
    verifyNoInteractions(restClient);
  }

  // ---- payload ----

  @Test
  void buildPayload_customParametersWinOverNewFields_idWinsOverAll() {
    Webhook webhook = new Webhook();
    webhook.getParameters().put("type", "custom");
    webhook.getParameters().put("id", "custom");

    Map<String, Object> payload = WebhooksService.buildPayload(webhook, "Set", WebhookType.game, WebhookEventType.update, 9, Map.of("a", 1), false);

    assertEquals("custom", payload.get("type"));
    assertEquals(9L, payload.get("id"));
    assertEquals("update", payload.get("event"));
    assertFalse(payload.containsKey("test"));
  }

  @Test
  void buildDeleteUrl_handlesSlashesAndQueries() {
    assertEquals("http://h/x/5", WebhooksRestClient.buildDeleteUrl("http://h/x", 5, Map.of()));
    assertEquals("http://h/x/5", WebhooksRestClient.buildDeleteUrl("http://h/x/", 5, Map.of()));
    assertEquals("http://h/x/5?k=1&p=2", WebhooksRestClient.buildDeleteUrl("http://h/x?k=1", 5, Map.of("p", "2")));
  }

  @Test
  void parameterString_keepsEqualsInValues() {
    Webhook webhook = new Webhook();
    webhook.applyParameterString("token=abc==; key = v ;broken;=x");
    assertEquals(Map.of("token", "abc==", "key", "v"), webhook.getParameters());

    webhook.applyHeaderString("Authorization=Bearer a=b");
    assertEquals("Bearer a=b", webhook.getHeaders().get("Authorization"));
  }

  @Test
  void webhookUtil_validatesAndMasks() {
    assertTrue(WebhookUtil.isValidEndpoint("https://example.com/hook"));
    assertFalse(WebhookUtil.isValidEndpoint("file:///c:/x"));
    assertFalse(WebhookUtil.isValidEndpoint("not a url"));
    assertFalse(WebhookUtil.isValidEndpoint(null));
    assertEquals("https://example.com:8123/***", WebhookUtil.maskUrl("https://example.com:8123/api/webhook/secret-token"));
  }

  // ---- HTTP client ----

  @Test
  void restClient_successIsStatusOnly_headersAreSent() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    AtomicReference<String> auth = new AtomicReference<>();
    AtomicReference<String> method = new AtomicReference<>();
    AtomicReference<String> body = new AtomicReference<>();
    server.createContext("/ok", exchange -> {
      auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
      method.set(exchange.getRequestMethod());
      body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      byte[] text = "OK, accepted".getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "text/plain");
      exchange.sendResponseHeaders(200, text.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(text);
      }
    });
    server.createContext("/fail", exchange -> {
      exchange.sendResponseHeaders(500, -1);
      exchange.close();
    });
    server.start();
    try {
      String base = "http://127.0.0.1:" + server.getAddress().getPort();
      WebhooksRestClient client = new WebhooksRestClient();

      WebhookDeliveryResult result = client.send("PUT", base + "/ok", Map.of("id", 1), Map.of("Authorization", "Bearer t"));
      assertTrue(result.isSuccess(), result.toString());
      assertEquals(200, result.getHttpStatus());
      assertEquals("Bearer t", auth.get());
      assertEquals("PUT", method.get());
      assertEquals("{\"id\":1}", body.get());

      WebhookDeliveryResult failed = client.send("POST", base + "/fail", Map.of("id", 1), Map.of());
      assertFalse(failed.isSuccess());
      assertEquals(500, failed.getHttpStatus());
    }
    finally {
      server.stop(0);
    }
  }
}
