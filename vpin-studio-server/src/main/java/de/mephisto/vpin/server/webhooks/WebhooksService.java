package de.mephisto.vpin.server.webhooks;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.webhooks.*;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleListener;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreChangeEvent;
import de.mephisto.vpin.server.highscores.HighscoreChangeListener;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerLifecycleListener;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/**
 * Sends the configured webhooks.
 * <p>
 * Payload of create/update calls (JSON body), compatible with the previous versions: the custom parameters and "id"
 * are sent as before, "type", "event", "timestamp", "webhookSet" and "data" were added. A custom parameter with the
 * name of one of the added fields wins over the added field, "id" always wins over a custom parameter (as before).
 * Delete calls are sent as DELETE &lt;endpoint&gt;/&lt;id&gt; without body, the custom parameters are added as query
 * parameters.
 * <p>
 * Calls are queued per endpoint and sent one after another (in event order) by a worker thread.
 */
@Service
public class WebhooksService implements InitializingBean, DisposableBean, PreferenceChangedListener, HighscoreChangeListener, PlayerLifecycleListener, GameLifecycleListener, TableStatusChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(WebhooksService.class);

  static final int QUEUE_SIZE = 200;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private PlayerService playerService;

  @Lazy
  @Autowired
  private GameService gameService;

  private WebhooksRestClient webhooksRestClient = new WebhooksRestClient();
  private volatile WebhookSettings webhookSettings = new WebhookSettings();

  /**
   * One single-thread queue per endpoint: a slow receiver does not delay the others, the order of the calls of one
   * endpoint is kept.
   */
  private final Map<String, ThreadPoolExecutor> executors = new ConcurrentHashMap<>();
  private final Map<String, WebhookDeliveryResult> lastResults = new ConcurrentHashMap<>();

  private volatile int lastLaunchedGameId = -1;

  //----------------------------------- notify methods -----------------------------------------------------------------

  public void notifyGameHooks(int gameId, @NonNull WebhookEventType eventType) {
    Supplier<Map<String, Object>> data = eventType == WebhookEventType.delete ? Collections::emptyMap : () -> gameData(gameId);
    dispatch(WebhookType.game, eventType, gameId, data);
  }

  /**
   * Note that the "id" of the score hooks is the id of the game (compatibility), the score is part of "data".
   */
  public void notifyScoreHooks(@NonNull HighscoreChangeEvent event, @NonNull WebhookEventType eventType) {
    Map<String, Object> data = scoreData(event);
    dispatch(WebhookType.score, eventType, event.getGame().getId(), () -> data);
  }

  public void notifyPlayerHooks(@NonNull Player player, @NonNull WebhookEventType eventType) {
    Map<String, Object> data = playerData(player);
    dispatch(WebhookType.player, eventType, player.getId() != null ? player.getId() : -1, () -> data);
  }

  public void notifyGamePauseHooks(int gameId, @NonNull WebhookEventType eventType) {
    int id = resolveRunningGameId(gameId);
    dispatch(WebhookType.pause, eventType, id, () -> gameData(id));
  }

  public void notifyGameUnPauseHooks(int gameId, @NonNull WebhookEventType eventType) {
    int id = resolveRunningGameId(gameId);
    dispatch(WebhookType.unpause, eventType, id, () -> gameData(id));
  }

  public void notifyTableLaunchHooks(@NonNull Game game, @NonNull WebhookEventType eventType) {
    Map<String, Object> data = gameData(game);
    dispatch(WebhookType.launch, eventType, game.getId(), () -> data);
  }

  public void notifyTableExitHooks(@NonNull Game game, @NonNull WebhookEventType eventType) {
    Map<String, Object> data = gameData(game);
    dispatch(WebhookType.exit, eventType, game.getId(), () -> data);
  }

  /**
   * The pause menu may be opened before the game status knows the game, the last launched game is used then.
   */
  private int resolveRunningGameId(int gameId) {
    return gameId >= 0 ? gameId : lastLaunchedGameId;
  }

  //----------------------------------- dispatching --------------------------------------------------------------------

  private void dispatch(@NonNull WebhookType type, @NonNull WebhookEventType eventType, long entityId, @NonNull Supplier<Map<String, Object>> dataSupplier) {
    List<WebhookSet> sets = new ArrayList<>(webhookSettings.getSets());
    Supplier<Map<String, Object>> data = memoize(dataSupplier);
    for (WebhookSet set : sets) {
      if (!set.isEnabled()) {
        continue;
      }
      Webhook webhook = set.getWebhook(type);
      if (webhook == null || !WebhookUtil.isValidEndpoint(webhook.getEndpoint())) {
        continue;
      }
      if (!webhook.isSubscribed(eventType)) {
        LOG.debug("Webhook {} of \"{}\" not subscribed to {}", type, set.getName(), eventType);
        continue;
      }

      //snapshot, the settings may be replaced while the call is queued
      Webhook hook = webhook.copy();
      String setUuid = set.getUuid();
      String setName = set.getName();
      submit(hook.getEndpoint(), () -> {
        WebhookDeliveryResult result = deliver(hook, setName, type, eventType, entityId, data.get(), false);
        result.setSetUuid(setUuid);
        storeResult(result);
        if (result.isSuccess()) {
          LOG.info("Webhook {}/{} of \"{}\" sent to {} (HTTP {}, {}ms)", type, eventType, setName, WebhookUtil.maskUrl(hook.getEndpoint()), result.getHttpStatus(), result.getDurationMs());
        }
        else {
          LOG.warn("Webhook {}/{} of \"{}\" to {} failed: {}", type, eventType, setName, WebhookUtil.maskUrl(hook.getEndpoint()), result.getMessage());
        }
      });
    }
  }

  private void submit(@NonNull String endpoint, @NonNull Runnable task) {
    ThreadPoolExecutor executor = executors.computeIfAbsent(endpoint.trim(), k -> {
      ThreadPoolExecutor e = new ThreadPoolExecutor(1, 1, 60, TimeUnit.SECONDS, new ArrayBlockingQueue<>(QUEUE_SIZE), r -> {
        Thread thread = new Thread(r, "Webhook Executor");
        thread.setDaemon(true);
        return thread;
      });
      e.allowCoreThreadTimeOut(true);
      return e;
    });
    try {
      executor.execute(() -> {
        try {
          task.run();
        }
        catch (Exception e) {
          LOG.error("Webhook execution failed: {}", e.getMessage(), e);
        }
      });
    }
    catch (RejectedExecutionException e) {
      LOG.warn("Webhook call to {} dropped, {} calls are already queued for this endpoint.", WebhookUtil.maskUrl(endpoint), QUEUE_SIZE);
    }
  }

  @NonNull
  WebhookDeliveryResult deliver(@NonNull Webhook webhook, @Nullable String setName, @NonNull WebhookType type, @NonNull WebhookEventType eventType,
                                long entityId, @Nullable Map<String, Object> data, boolean test) {
    String endpoint = webhook.getEndpoint().trim();
    WebhookDeliveryResult result;
    if (eventType == WebhookEventType.delete) {
      result = webhooksRestClient.send("DELETE", WebhooksRestClient.buildDeleteUrl(endpoint, entityId, webhook.getParameters()), null, webhook.getHeaders());
    }
    else {
      Map<String, Object> body = buildPayload(webhook, setName, type, eventType, entityId, data, test);
      String method = eventType == WebhookEventType.create ? "POST" : webhook.getUpdateMethod().name();
      result = webhooksRestClient.send(method, endpoint, body, webhook.getHeaders());
    }
    result.setType(type);
    result.setEventType(eventType);
    result.setTest(test);
    return result;
  }

  @NonNull
  static Map<String, Object> buildPayload(@NonNull Webhook webhook, @Nullable String setName, @NonNull WebhookType type, @NonNull WebhookEventType eventType,
                                          long entityId, @Nullable Map<String, Object> data, boolean test) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("type", type.name());
    body.put("event", eventType.name());
    body.put("timestamp", Instant.now().toString());
    if (setName != null) {
      body.put("webhookSet", setName);
    }
    if (data != null && !data.isEmpty()) {
      body.put("data", data);
    }
    if (test) {
      body.put("test", true);
    }
    //custom parameters win over the added fields, "id" wins over everything (as in the previous versions)
    body.putAll(webhook.getParameters());
    body.put("id", entityId);
    return body;
  }

  private void storeResult(@NonNull WebhookDeliveryResult result) {
    if (result.getSetUuid() != null) {
      lastResults.put(result.getSetUuid() + "/" + result.getType(), result);
    }
  }

  @NonNull
  private static Supplier<Map<String, Object>> memoize(@NonNull Supplier<Map<String, Object>> supplier) {
    return new Supplier<>() {
      private Map<String, Object> value;

      @Override
      public synchronized Map<String, Object> get() {
        if (value == null) {
          try {
            value = supplier.get();
          }
          catch (Exception e) {
            LOG.warn("Failed to build the webhook data: {}", e.getMessage());
          }
          if (value == null) {
            value = Collections.emptyMap();
          }
        }
        return value;
      }
    };
  }

  //----------------------------------- payload data -------------------------------------------------------------------

  @NonNull
  private Map<String, Object> gameData(int gameId) {
    if (gameId < 0) {
      return Collections.emptyMap();
    }
    Game game = gameService.getGame(gameId);
    return game != null ? gameData(game) : Collections.emptyMap();
  }

  @NonNull
  static Map<String, Object> gameData(@NonNull Game game) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("id", game.getId());
    data.put("name", game.getGameDisplayName());
    data.put("gameName", game.getGameName());
    data.put("fileName", game.getGameFileName());
    data.put("rom", game.getRom());
    data.put("emulatorId", game.getEmulatorId());
    data.put("emulator", game.getEmulator() != null ? game.getEmulator().getName() : null);
    data.put("vpsTableId", game.getExtTableId());
    data.put("vpsVersionId", game.getExtTableVersionId());
    return data;
  }

  @NonNull
  static Map<String, Object> scoreData(@NonNull HighscoreChangeEvent event) {
    Map<String, Object> data = new LinkedHashMap<>();
    Score newScore = event.getNewScore();
    Score oldScore = event.getOldScore();
    data.put("game", gameData(event.getGame()));
    data.put("position", newScore.getPosition());
    data.put("score", newScore.getScore());
    data.put("formattedScore", newScore.getFormattedScore());
    data.put("initials", newScore.getPlayerInitials());
    data.put("player", newScore.getPlayer() != null ? newScore.getPlayer().getName() : null);
    data.put("oldScore", oldScore.getScore());
    data.put("oldInitials", oldScore.getPlayerInitials());
    data.put("scoreCount", event.getScoreCount());
    data.put("origin", event.getEventOrigin() != null ? event.getEventOrigin().name() : null);
    return data;
  }

  @NonNull
  static Map<String, Object> playerData(@NonNull Player player) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("id", player.getId());
    data.put("name", player.getName());
    data.put("initials", player.getInitials());
    return data;
  }

  @NonNull
  private static Map<String, Object> sampleData(@NonNull WebhookType type) {
    Map<String, Object> game = new LinkedHashMap<>();
    game.put("id", 0);
    game.put("name", "Test Table");
    game.put("gameName", "Test Table");
    game.put("fileName", "Test Table.vpx");
    game.put("rom", "test");
    game.put("emulatorId", 0);
    game.put("emulator", "Visual Pinball X");
    game.put("vpsTableId", null);
    game.put("vpsVersionId", null);
    switch (type) {
      case score: {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("game", game);
        data.put("position", 1);
        data.put("score", 123456789L);
        data.put("formattedScore", "123.456.789");
        data.put("initials", "TST");
        data.put("player", "Test Player");
        data.put("oldScore", 100000000L);
        data.put("oldInitials", "OLD");
        data.put("scoreCount", 4);
        data.put("origin", "USER_INITIATED");
        return data;
      }
      case player: {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", 0);
        data.put("name", "Test Player");
        data.put("initials", "TST");
        return data;
      }
      default: {
        return game;
      }
    }
  }

  //----------------------------------- test and status ----------------------------------------------------------------

  /**
   * Sends a sample call ("test": true, "id": 0) synchronously and returns the result.
   */
  @NonNull
  public WebhookDeliveryResult test(@NonNull WebhookTestRequest request) {
    WebhookType type = request.getType() != null ? request.getType() : WebhookType.game;
    WebhookEventType eventType = request.getEventType() != null ? request.getEventType() : WebhookEventType.update;
    Webhook webhook = request.getWebhook();

    WebhookDeliveryResult result;
    if (webhook == null || !WebhookUtil.isValidEndpoint(webhook.getEndpoint())) {
      result = new WebhookDeliveryResult();
      result.setTimestamp(System.currentTimeMillis());
      result.setType(type);
      result.setEventType(eventType);
      result.setTest(true);
      result.setMessage("Invalid endpoint URL, an http or https URL is required.");
    }
    else {
      result = deliver(webhook, request.getSetName(), type, eventType, 0, sampleData(type), true);
    }
    result.setSetUuid(request.getSetUuid());
    storeResult(result);
    LOG.info("Webhook test {}/{} to {}: {}", type, eventType, webhook != null ? WebhookUtil.maskUrl(webhook.getEndpoint()) : "<none>", result);
    return result;
  }

  /**
   * The result of the last call (or test) of every webhook since the server start.
   */
  @NonNull
  public List<WebhookDeliveryResult> getStatus() {
    return new ArrayList<>(lastResults.values());
  }

  //----------------------------------- persistence --------------------------------------------------------------------

  @NonNull
  public List<WebhookSet> getSets() {
    return loadSettings().getSets();
  }

  public synchronized WebhookSet save(@NonNull WebhookSet webhookSet) throws Exception {
    if (StringUtils.isBlank(webhookSet.getName())) {
      throw new IllegalArgumentException("The name of the webhook set is missing.");
    }
    if (StringUtils.isBlank(webhookSet.getUuid())) {
      webhookSet.setUuid(UUID.randomUUID().toString());
    }
    try {
      WebhookSettings settings = loadSettings();
      List<WebhookSet> sets = new ArrayList<>(settings.getSets().stream().filter(s -> !Objects.equals(s.getUuid(), webhookSet.getUuid())).toList());
      sets.add(webhookSet);
      settings.setSets(sets);
      preferencesService.savePreference(settings);
      return webhookSet;
    }
    catch (Exception e) {
      LOG.error("Saving webhook set failed: {}", e.getMessage(), e);
      throw e;
    }
  }

  /**
   * @return false if no set with the given uuid exists
   */
  public synchronized boolean delete(@NonNull String uuid) throws Exception {
    try {
      WebhookSettings settings = loadSettings();
      List<WebhookSet> sets = new ArrayList<>(settings.getSets().stream().filter(s -> !Objects.equals(s.getUuid(), uuid)).toList());
      if (sets.size() == settings.getSets().size()) {
        return false;
      }
      settings.setSets(sets);
      preferencesService.savePreference(settings);
      lastResults.keySet().removeIf(k -> k.startsWith(uuid + "/"));
      return true;
    }
    catch (Exception e) {
      LOG.error("Deleting webhook set failed: {}", e.getMessage(), e);
      throw e;
    }
  }

  /**
   * Always reads the stored settings, the in-memory copy is only used for dispatching.
   */
  @NonNull
  private WebhookSettings loadSettings() {
    WebhookSettings settings = preferencesService.getJsonPreference(PreferenceNames.WEBHOOK_SETTINGS, WebhookSettings.class);
    return settings != null ? settings : new WebhookSettings();
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (propertyName.equals(PreferenceNames.WEBHOOK_SETTINGS)) {
      webhookSettings = loadSettings();
    }
  }

  /**
   * Sets stored without uuid (possible through the REST API of older versions) can't be edited or deleted reliably.
   */
  private void assignMissingUuids() {
    try {
      WebhookSettings settings = loadSettings();
      boolean changed = false;
      for (WebhookSet set : settings.getSets()) {
        if (StringUtils.isBlank(set.getUuid())) {
          set.setUuid(UUID.randomUUID().toString());
          changed = true;
        }
      }
      if (changed) {
        LOG.info("Assigned missing uuids to webhook sets.");
        preferencesService.savePreference(settings);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to check the webhook set uuids: {}", e.getMessage(), e);
    }
  }

  //----------------------------------- Scores Listener ----------------------------------------------------------------

  @Override
  public void highscoreChanged(@NonNull HighscoreChangeEvent event) {
    notifyScoreHooks(event, WebhookEventType.update);
  }

  @Override
  public void highscoreUpdated(@NonNull Game game, @NonNull Highscore highscore) {
    //not used
  }
  //----------------------------------- Player Listener ----------------------------------------------------------------

  @Override
  public void playerCreated(@NonNull Player player) {
    notifyPlayerHooks(player, WebhookEventType.create);
  }

  @Override
  public void playerUpdated(@NonNull Player player) {
    notifyPlayerHooks(player, WebhookEventType.update);
  }

  @Override
  public void playerDeleted(@NonNull Player player) {
    notifyPlayerHooks(player, WebhookEventType.delete);
  }
  //----------------------------------- Games Listener  ----------------------------------------------------------------

  @Override
  public void gameCreated(int gameId) {
    notifyGameHooks(gameId, WebhookEventType.create);
  }

  /**
   * Internal updates (event logs, VPS update flags, launches, ...) are not sent, only the user's edits, see
   * {@link #gameEdited(int)}.
   */
  @Override
  public void gameUpdated(int gameId) {
    //ignore
  }

  @Override
  public void gameEdited(int gameId) {
    notifyGameHooks(gameId, WebhookEventType.update);
  }

  @Override
  public void gameDeleted(int gameId) {
    notifyGameHooks(gameId, WebhookEventType.delete);
  }
  //----------------------------------- Table Status Listener  ---------------------------------------------------------

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    lastLaunchedGameId = event.getGame().getId();
    notifyTableLaunchHooks(event.getGame(), WebhookEventType.update);
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    lastLaunchedGameId = -1;
    notifyTableExitHooks(event.getGame(), WebhookEventType.update);
  }

  //----------------------------------- lifecycle ----------------------------------------------------------------------

  /**
   * For tests.
   */
  void setWebhooksRestClient(@NonNull WebhooksRestClient webhooksRestClient) {
    this.webhooksRestClient = webhooksRestClient;
  }

  /**
   * For tests: waits until all queued calls are sent.
   */
  boolean awaitIdle(long timeoutMs) throws InterruptedException {
    long end = System.currentTimeMillis() + timeoutMs;
    while (System.currentTimeMillis() < end) {
      boolean idle = executors.values().stream().allMatch(e -> e.getQueue().isEmpty() && e.getActiveCount() == 0);
      if (idle) {
        return true;
      }
      Thread.sleep(10);
    }
    return false;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    preferencesService.addChangeListener(this);
    gameLifecycleService.addGameLifecycleListener(this);
    frontendStatusService.addTableStatusChangeListener(this);
    highscoreService.addHighscoreChangeListener(this);
    playerService.addPlayerLifecycleListener(this);

    assignMissingUuids();
    preferenceChanged(PreferenceNames.WEBHOOK_SETTINGS, null, null);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }

  @Override
  public void destroy() {
    executors.values().forEach(ThreadPoolExecutor::shutdownNow);
    executors.clear();
  }
}
