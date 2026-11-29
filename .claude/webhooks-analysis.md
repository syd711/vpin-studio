# Webhooks – Functional Analysis (2026-11-29)

Scope: `server/webhooks/` (`WebhooksService`, `WebhooksRestClient`, `WebhooksResource`), the model in
`restclient/webhooks/` (`WebhookSettings`, `WebhookSet`, `Webhook`, `WebhookType`, `WebhookEventType`), the event
sources (game lifecycle, highscores, players, table status, pause menu) and the UI logic
(`WebhooksPreferencesController`, `WebhooksDialogController`, `WebhookConfigPanelController`).
Not in scope: the Discord webhook (`DiscordWebhook`, separate feature) and the layout.

## 1. How it works today

**Model:** preference key `webhookSettings` (JSON) → `WebhookSettings.sets: List<WebhookSet>`.
A `WebhookSet` has `uuid`, `name`, `enabled` and 7 fixed `Webhook` slots: `games`, `scores`, `players`, `pause`,
`unpause`, `launch`, `exit`. A `Webhook` has `endpoint` (@Secret), `subscribe: List<WebhookEventType>`
(default create/update/delete) and `parameters: Map<String,Object>` (@Secret, edited as `k=v;k=v;`).

**Event sources → webhook slot / event type:**

| Source | Slot | Event | `id` sent |
|---|---|---|---|
| `GameLifecycleListener.gameCreated` (`GameCachingService` new-game drain, `UniversalUploadService`) | games | create | game id |
| `gameUpdated` (`GameService.save/saveEventLog/vpsLink/fixVersion/resetUpdate`, `GamesResource` launch `finally`, `VpsService.applyVPSDiff`, `AltColorService`) | games | update | game id |
| `gameDeleted` (`GameMediaService.deleteFromFrontend`) | games | delete | game id |
| `HighscoreChangeListener.highscoreChanged` (one event **per changed position**) | scores | update | **game id** |
| `PlayerLifecycleListener` created/updated/deleted | players | create/update/delete | player id |
| `InputEventService.pauseMenuShow/Hide` (not headless only) | pause / unpause | update | `GameStatus.gameId` (may be -1) |
| `TableStatusChangeListener.tableLaunched/Exited` | launch / exit | update | game id |

**Delivery** (`handleWebhookSet`): skip if `NetworkUtil.isValidUrl(endpoint)` fails; otherwise a new
`Thread("WebHook Executer")` per set and event:
- `update` → `PUT endpoint` with JSON body `{...parameters, "id": <id>}`
- `create` → `POST endpoint` with the same body
- `delete` → `DELETE endpoint/<id>`, no body (custom parameters are **not** sent)

`WebhooksRestClient` creates a new `RestClient` per call and deserializes the response into `Map`. Failures are
logged as WARN, nothing else (no retry, no status).

**Persistence:** UI saves the complete `WebhookSettings` through the generic preference endpoint. The server reloads
its copy in `preferenceChanged`. `WebhooksResource` (`POST /api/v1/webhooks`, `DELETE /api/v1/webhooks/{uuid}`) is
meant for external integrations and is not used by Studio. MCP masks endpoints/parameters (@Secret).

## 2. Findings (most severe first)

### W1 – Player webhooks never fire
`WebhooksService implements PlayerLifecycleListener`, but `afterPropertiesSet` never calls
`playerService.addPlayerLifecycleListener(this)` (only `AchievementsService` registers). `playerCreated/Updated/Deleted`
are dead code; the "Players Webhook" panel has no effect at all.
*Fix:* inject `PlayerService` and register.

### W2 – The "Enabled" flag of a set is ignored
`WebhookSet.isEnabled()` is never read on the server. A set disabled in the UI (exclamation icon in the list) keeps
firing all its hooks. *Fix:* `if (!set.isEnabled()) continue;` in one central dispatch method.

### W3 – The event-type checkboxes (`subscribe`) are ignored
`Webhook.getSubscribe()` is never read on the server. Unchecking "create", "update" or "delete" changes nothing.
*Fix:* check `webhook.getSubscribe().contains(eventType)` before dispatching. Watch the migration: existing hooks
have the default list create/update/delete, so score/pause/launch/exit (update only) keep working.

### W4 – Shared, mutable parameter map: wrong ids under load, polluted settings
`webhook.getParameters().put("id", entityId)` mutates the **shared** settings object inside the worker thread:
- Two events on the same hook in quick succession (e.g. `VpsService.applyVPSDiff` looping over many games,
  `GameService.resetUpdate(rom)`, several changed score positions) run concurrently on one non-thread-safe
  `HashMap`. Thread A can serialize the `id` written by thread B → **the receiver gets the wrong id / the same id
  twice**, and an update is silently lost. (The copy in `onCreate` is made after the `put`, so it does not help.)
- The `id` stays in the in-memory settings. `WebhooksService.save()`/`delete()` (REST) persist that object →
  `id=<last id>` is stored as a custom parameter and shows up in the UI's "Custom Parameters" field.
*Fix:* build a fresh map per call: `Map body = new HashMap<>(webhook.getParameters()); body.put("id", id);`
(and take a snapshot of the settings list when dispatching).

### W5 – Unbounded threads, no timeouts, no ordering
- One raw `Thread` per set and event. A VPS diff over hundreds of games, or a bulk reload, starts hundreds of
  threads at once.
- `RestClient` sets **no connect/read timeout** for these URLs (only `initRestClientWithTimeoutMs` would, it is not
  used). A receiver that accepts but never answers keeps threads alive for a long time (Apache HC 5 defaults);
  combined with the burst above this leaks threads.
- Separate threads → no ordering: `create` → `update` → `delete` of one entity can arrive out of order.
*Fix:* one single-thread (per set, or per endpoint) executor queue with bounded size, and a dedicated `RestTemplate`
with e.g. 5 s connect / 10 s read timeout.

### W6 – Successful calls are reported as failures
`put/post(..., Map.class)` deserialize the response as JSON (the converter accepts `MediaType.ALL`). A receiver
answering `200 OK` with a plain-text body ("OK", "Accepted", HTML) causes a parse exception → WARN
"Webhook update call failed" although the call was delivered. Typical targets (Home Assistant, Node-RED, IFTTT,
n8n) do exactly that. *Fix:* use `exchange(..., Void.class)` / `String.class` and evaluate only the status code.

### W7 – Endpoint secrets in the log
`RestClient.delete()` logs `HTTP DELETE <full url>`. Webhook URLs often carry the token (Home Assistant webhook id,
IFTTT key, Discord-like `…/<id>/<token>`), and the field is `@Secret` for exactly that reason. The URL ends up in
`vpin-studio-server.log` (and in log bundles users upload). PUT/POST log only the empty path. *Fix:* log a masked
URL (scheme + host) in the webhook client.

### W8 – Payload carries almost no information
The body is only `{id, <custom params>}`:
- no event type and no entity type: launch, exit, pause, unpause and score all send an identical `PUT {id}`; a
  receiver can only tell them apart by using different endpoint URLs. Configuring one URL for all slots (common for
  automation tools) makes the events indistinguishable.
- the score hook sends the **game id** (`notifyScoreHooks(int scoreId …)` is called with `event.getGame().getId()`),
  but no score, position, initials or player. The receiver has to call back the Studio REST API, which is often not
  reachable from cloud services.
- no game name/ROM, no player name, no timestamp.
- `delete` sends neither body nor custom parameters, so a token passed as a parameter (the documented way of adding
  "additional parameters") is missing exactly for deletes.
*Proposal (backward compatible):* keep `id` and the custom parameters, add `type` (`game|score|player|pause|…`),
`event` (`create|update|delete`), `timestamp` and a small `data` object (game: name, rom, emulator; score:
position, score, initials, player name, old score; player: name, initials). Send the custom parameters on DELETE as
query parameters (or as JSON body).

### W9 – Noisy / imprecise "game update" semantics
`gameUpdated` is fired for internal bookkeeping, not only for user changes:
- every highscore change writes the event log (`GameService.saveEventLog`) → one game `update` per score event;
- every launch through Studio (`GamesResource` `finally`, also on failure);
- every VPS diff per linked game (bulk), version fixes, update-flag resets.
At the same time the real metadata edits of a table (`notifyGameDataChanged`, asset changes) do **not** fire a game
webhook. A receiver gets many updates that changed nothing visible and misses the ones that did.
Score hooks fire once per changed position (two positions beaten in one game → two calls).
*Decision needed:* what should "game update" mean? Suggestion: fire on `GameService.save` and on game data/asset
changes, not on event-log writes and launches; debounce per game id (e.g. 2 s).

### W10 – Deleting a set in the UI deletes all sets with the same name
`WebhookSettings.remove()` compares by `name`, not `uuid`. New sets are pre-filled with the name "Webhooks", so two
sets with the default name are both removed by one delete. *Fix:* compare `uuid` (as `WebhookSet.equals` already
does) and use `sets.remove(item)`.

### W11 – External REST API is incomplete and fragile
- `POST /api/v1/webhooks` with a set without `uuid` stores a set with `uuid == null`; every later
  `save`/`delete` then throws an NPE in `s.getUuid().equals(...)` and the endpoint is broken until the preference is
  fixed by hand. *Fix:* generate a uuid when missing, use `Objects.equals`.
- No `GET` to list sets, no validation (name, URL), `delete` returns `true` for unknown uuids.
- `save/delete` write the server's in-memory copy (see W4 pollution) instead of re-reading the stored settings.

### W12 – No way to test a hook, no delivery feedback
No "send test" action (the Discord webhook page has one), no last-status / last-error per hook. The only feedback is
a WARN line in the server log. *Proposal:* `POST /api/v1/webhooks/{uuid}/test/{type}` sending a sample payload, and
keep the last result (time, HTTP status, error) per hook in memory for the UI.

### W13 – Missing request options
No custom headers (e.g. `Authorization: Bearer …`, required by Home Assistant's REST API and many others), no
HMAC signature, no choice of HTTP method (POST-only receivers such as Home Assistant webhooks or IFTTT reject the
`PUT` used for update/launch/exit/pause), no retry. At least "method per hook" (or "always POST") and headers would
make the feature usable with common automation tools.

### W14 – Minor
- `isValidUrl` accepts any scheme (`file:`, `ftp:`, `mailto:` …); these fail later in the HTTP call. Restrict to
  http/https and validate in the dialog (the dialog saves anything).
- Pause/unpause send `id = -1` when no game is tracked as running.
- Pause/unpause hooks only exist when the server is not headless (`PauseMenu` listener); on a Linux standalone
  server they never fire.
- `WebhooksRestClient` creates a new `RestClient`/`RestTemplate`/HTTP client for every call (no connection reuse);
  the shared interceptor adds `Accept-Language` / `Accept-Encoding: br` headers meant for Studio.
- The endpoint URL is used as a URI template by `RestTemplate`: `{`/`}` in a URL break the call.
- Endpoints are stored in plain text in the preference (CredentialSettings passwords are encrypted). Consistent
  with other webhook URLs (Discord), but worth a note since they are @Secret.
- UI dialog: name/enabled are written into the live set object while typing; cancel relies on the following
  `reload()` to undo it (works, but fragile).
- The recorder start/stop script pickers (`RecorderSettings`) live on the webhooks preference page. Functionally
  unrelated to webhooks; they belong to the recorder preferences.
- `WebhooksServiceTest.delete_keepsOnlyMatchingUuid_dueToFilterBug` **fails**: the filter bug it documents was fixed
  in `5ffee0798`, the test still asserts the old behavior (`expected: <keep-me> but was: <other>`).
- The help link points to the GitHub wiki page "Webhooks"; it could not be checked here (the local Studio server
  was not running). It should be updated with the payload contract once W8 is decided.

## 3. Suggested order of work
1. W1, W2, W3, W10 – one-line fixes each, make the existing UI do what it shows. Fix the failing test.
2. W4 + W5 + W6 + W7 – rewrite the dispatch: snapshot settings, fresh body per call, single executor queue,
   dedicated client with timeouts, status-code-only result, masked logging.
3. W11 (uuid/NPE) and W14 URL validation.
4. Decide W8/W9/W13 (payload contract, update semantics, method/headers), then W12 (test + last status).

Tests to add (`WebhooksServiceTest`, with a mocked `WebhooksRestClient` or a local `HttpServer`):
disabled set does not fire; unsubscribed event does not fire; concurrent dispatch on one hook sends each id once;
settings are not mutated by dispatch; player listener registered; `remove` by uuid; save with null uuid.

## 4. Decisions (2026-11-29)
- W8: payload extended (type, event, timestamp, webhookSet, data, test); `id` and custom parameters unchanged.
- W9: game "update" only for user edits (new `GameLifecycleListener.gameEdited`).
- W13: HTTP method of update events selectable per hook (PUT default, POST); create stays POST, delete stays DELETE.
- Everything stays compatible with the previous calls, new payload fields are acceptable.

## 5. Fix status (2026-11-29)

| # | Status | Change |
|---|---|---|
| W1 | fixed | `WebhooksService` registers at `PlayerService` |
| W2 | fixed | disabled sets are skipped in the central `dispatch` |
| W3 | fixed | `Webhook.isSubscribed(eventType)` checked before sending |
| W4 | fixed | payload built per call (`buildPayload`), settings never mutated; hook copied when queued |
| W5 | fixed | one bounded (200) single-thread queue per endpoint (event order kept, daemon, idle timeout); JDK `HttpClient` with 5 s connect / 10 s request timeout, HTTP/1.1; one retry on `ConnectException` only; executors shut down on `destroy` |
| W6 | fixed | success = 2xx status, response body discarded |
| W7 | fixed | only `WebhookUtil.maskUrl` (scheme://host:port/***) is logged, error messages are masked too |
| W8 | fixed | `type`, `event`, `timestamp`, `webhookSet`, `data`, `test`; custom parameters win over added fields, `id` wins over all; score `data` has position/score/initials/player/old score + game; DELETE sends the custom parameters as query parameters (no body, as before). Contract in `documentation/webhooks/README.md` |
| W9 | fixed | `gameUpdated` ignored by webhooks; `notifyGameEdited` fired by `GamesResource.save`, `FrontendResource` (table details save, VPS link, fix version) and the MCP write tools (enable, update, tags) |
| W10 | fixed | `WebhookSettings.remove` matches the uuid |
| W11 | fixed | uuid generated when missing, name required (400), `Objects.equals`, fresh read of the stored settings, `delete` returns false for unknown uuids, `GET /webhooks`; missing uuids of stored sets are assigned at startup |
| W12 | fixed | `POST /webhooks/test` (synchronous sample call) and `GET /webhooks/status` (last result per set/type); UI: "Send Test" button + status pill per hook (`WebhooksServiceClient`) |
| W13 | fixed (partly) | update method PUT/POST and custom headers per hook. **Not added:** HMAC signatures |
| W14 | mostly fixed | http/https-only validation (`WebhookUtil.isValidEndpoint`, dialog shows `sm-field-error` and blocks saving); pause/unpause fall back to the last launched game; shared HTTP client, no Studio headers; dialog edits a copy (`WebhookSet.copy`); `key=value` parsing keeps `=` in values; failing test replaced. **Not changed:** endpoints stay unencrypted in the preference (as the Discord webhook), recorder script pickers stay on the webhooks page (no recorder preference page exists), pause hooks need the pause menu (not available on a headless server) |

Tests: `WebhooksServiceTest` (26 tests, incl. a local `HttpServer` for the client).
