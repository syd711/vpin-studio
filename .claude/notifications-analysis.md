# Notifications – Functional Analysis (2026-11-29)

Scope: the on-screen cabinet notifications. Server `server/notifications/` (`NotificationService`,
`NotificationsResource`), the FX part in commons `commons/fx/notifications/` (`NotificationStageService`,
`NotificationStage`, `NotificationController`, `Notification`, `NotificationFactory`), the settings
`restclient/notifications/NotificationSettings`, all event producers and the UI logic of
`NotificationsPreferencesController`. Not in scope: the layout/positioning maths, highscore cards (`ServerFX.showHighscoreCard`,
separate feature), Discord/webhook messages themselves.

## 1. How it works today

**Settings** (`notificationSettings` JSON): `durationSec` (0 = off, default 5), `notificationsScreenId` (-1 = primary),
`desktopMode`, `margin`, `textboxMargin`, `rotation` (auto/0/90/180/270) and one flag per event type:
`startup`, `highscoreUpdated`, `highscoreChecked`, `iscored`, `discord`, `competition`, `recordingStart`,
`recordingEnd`, `achievements`. The UI writes the whole object on every single change. Menu entry hidden in standalone.

**Producers → entry point:**

| Producer | Trigger | Flag | Entry |
|---|---|---|---|
| `NotificationService.fxInitialized` | JavaFX ready (server start) | startup | `showNotification` |
| `NotificationService.highscoreChanged` | one event per changed position, origin TABLE_EXIT / TABLE_LAUNCH / FRONTEND_LAUNCH | highscoreUpdated | `showNotification` |
| `NotificationService.discordHighscorePublished` (from `HighscoreChangeListenerImpl`, *new in working tree*) | Discord post succeeded | discord | `showNotification` |
| `DefaultTableAndFrontendStatusChangeListenerImpl.tableExited` | after exit delay + scan, VPX games only | highscoreChecked | `showNotification` |
| `IScoredService.submitScore` | score sent | iscored | `showNotification` |
| `CompetitionNotificationsListener` | competition started/finished | competition | `showNotification` |
| `AchievementsService.notifyPlayer` | live unlock (score server) and end of session, **per tracked player** | achievements | `showNotification` |
| `RecorderService` / `InGameRecorderJob` | in-game recording start/end/skip/busy | recordingStart/End | `showNotificationNow` |
| `InputEventService.onVrToggle` | VR toggle button | – (always) | `showNotificationNow` |
| `NotificationsResource GET /notifications/test` | UI test button | – | `showNotificationNow` |

**Dispatch** (`NotificationService.showNotification`): skip in standalone, if `NOTIFICATIONS_ENABLED` is false or
`durationSec == 0`. Copies duration/margin/rotation/desktop mode from the *server's cached settings* onto the
notification, clears the ServerFX REST client cache for the settings and calls
`NotificationStageService.queueNotification(n, poll)`:
- `showNotification`: `poll = !SystemService.isPinballEmulatorRunning()` – while a table runs the item is only queued
- `showNotificationNow`: `poll = true`

**Queue** (`NotificationStageService`, static singleton): `ConcurrentLinkedQueue` of notifications, max 3 visible
stages, an `AtomicBoolean` lock that serializes the in-transitions. `pollNotifications` → `Platform.runLater(pollQueue)`.
A shown stage releases the lock when its in-transition ends, sleeps `durationSec` on a new thread, plays the
out-transition, closes; `onHiding` releases the lock, removes the head of `stages` and polls again. Headless: the queue
is cleared on poll.

**Display** (`NotificationStage` constructor, FX thread): reads the settings and the monitor *again* through
`ServerFX.client` (HTTP loopback to the own server), picks the JavaFX screen nearest to the monitor, loads the FXML,
`NotificationController` reads settings + monitor a third time.

**Queue release points:** any later `poll=true` notification, `frontendExited`, `frontendRestarted`. Nothing listens
to `tableExited`.

## 2. Findings (most severe first)

### N1 – One failing stage blocks all notifications until restart
`pollQueue` sets the lock **before** the stage is built (`NotificationStageService:78`). The lock is only released by
the stage's in-transition or its `onHiding`. Any of these leaves it set forever:
- `NotificationStage` constructor catches every exception (`NotificationStage:163`) and returns a stage without scene
  and with `inTransition/outTransition == null` → `startTransitions` NPEs inside `runLater`, `stage.show()` shows an
  empty window or throws; lock never released, `stages` keeps a dead entry.
- `screenBounds == null` (REST call to the own server failed, `system/info` without primary monitor) → NPE in
  the log line `screenBounds.getId()` (`NotificationStageService:89`) *after* `stages.offer` and before `setOnHiding`.
- FXML load/snapshot error in `setNotification`.

Result: silent, permanent loss of every following notification (including the test button, which still reports
success). *Fix:* build the stage first, only lock/offer on success; on failure log, drop the item and poll on; release
the lock in a `finally`/timeout; guard `screenBounds` and fall back to `Screen.getPrimary()`.

### N2 – Queued notifications are not released when the table exits
While an emulator runs, `showNotification` only enqueues. The queue is drained by the next `poll=true` call or by a
**frontend** exit/restart – `NotificationService` does not implement `TableStatusChangeListener`. Consequences:
- Live achievement unlocks (score server, `AchievementsService:497`) never show during the game (expected) but also not
  right after it – they wait for whatever notification comes next. If "highscore checked" is off and no score changed,
  they show up at the next table launch (on top of the loading table, see N7) or hours later.
- `Notification.showOnEmulatorExit` exists for exactly this and is never read.
*Fix:* `tableExited` → `pollNotifications()` (after the exit delay / when `isPinballEmulatorRunning()` is false);
remove or use `showOnEmulatorExit`.

### N3 – "New highscore" flood on the first scan of a table
On the first scan `HighscoreService.updateHighscore` stores an artificial `??? 0` list, so every position of the real
list is "changed" and an event with `initialScore = true` is fired per position. Discord skips
`isInitialScore() || isEventReplay()`; `NotificationService.isPlayEvent` does not. The first play of every table (or the
first play after a highscore reset / new installation) produces up to 10 "New Highscore" notifications for the factory
defaults (and the same for `discordHighscorePublished`, which is protected only because Discord already filtered).
*Fix:* skip `initialScore` and `eventReplay` in `isPlayEvent`.

### N4 – Recording start notification: countdown duration is overwritten
`InGameRecorderJob.showStartNotification` sets `durationSec = countdown - 1` so the notification is gone before the
screen recorder starts. `showNotification` unconditionally overwrites it with the settings value
(`NotificationService:76`). With `durationSec = 5` the toast is visible 300 ms in + 5 s + 300 ms out, while the job only
waits 5 s + 300 ms → it ends up in the first frames of the recording when the screen's initial delay is 0. The wait is
also time based: if up to 3 other toasts are visible or the lock is held, the start toast is shown *later* and lands
in the middle of the recording.
*Fix:* only apply the settings duration when the notification has none (`durationSec <= 0`); for the recorder wait for
the stage's `onHidden` (callback/latch on `Notification`) instead of sleeping.

### N5 – Achievements: one set of toasts per tracked player
Design: every game is credited to all players with "Track achievements". `notifyPlayer` runs per player, so 3 tracked
players produce 3 × (unlock + each badge + level-up) toasts for the same game, all identical except the name. With the
3-stage limit and duration 5 s this is 30+ seconds of toasts after one game.
*Fix:* aggregate per game: one toast "Achievements unlocked: A, B, +n" listing players, badges/levels in one or two
toasts; or only notify for the first/default player.

### N6 – Settings resolved in three places, with three different freshness rules
- Duration/margins/rotation/desktop mode: server `PreferencesService` cache, copied when *queued*.
- Screen id: read via HTTP (`ServerFX.client.getJsonPreference`) when *displayed*, twice (stage + controller); the cache
  is cleared on every `showNotification` to make this work.
- Monitor list: `getSystemSummary()` is a cached REST call that is never reloaded → after adding/re-ordering a monitor
  the configured screen id resolves against stale data until restart (falls back to primary only if the id is missing).
Each displayed toast costs 2–4 loopback HTTP requests on the FX thread, and depends on `ServerFX.client` being set
(only after `ApplicationReadyEvent`; an earlier `showNotification` NPEs on `ServerFX.client.getPreferenceService()`).
*Fix:* resolve everything once on the server when queuing – put the `MonitorInfo` (from `SystemService` directly)
on the `Notification`; drop the REST client from stage and controller.

### N7 – Highscore toasts can appear on top of a starting table
`isPlayEvent` accepts `TABLE_LAUNCH_EVENT`. `tableLaunched` scans the launched game *and* re-scans the previous game
with `TABLE_EXIT_EVENT` while VPX is starting; the emulator check is false for the first seconds, so toasts (plus the
backlog of N2) pop up over the loading table. `HighscoreMonitoringService` also uses `TABLE_EXIT_EVENT` for every
highscore file change detected while no emulator runs (e.g. NVRAM copied/restored, other tools) – these are announced
as freshly played scores.
*Fix:* for launch-origin events always queue (`poll=false`) and release on exit; give the file monitor its own origin
(`HIGHSCORE_FILE_CHANGE`) and decide explicitly whether it notifies.

### N8 – Test button reports success when nothing is shown
`testNotification` always returns `true`. With `durationSec == 0` (the documented "off" value), in standalone, with the
lock stuck (N1) or headless, nothing appears and the user gets no hint. The UI ignores the return value anyway.
*Fix:* return a result (shown / disabled because duration 0 / not supported / error) and display it in the preference
page.

### N9 – Duration 0 handling is inconsistent
`durationSec == 0` disables everything centrally, but the producers still do their work first (wheel image loading,
REST calls), `IScoredService` checks `NOTIFICATIONS_ENABLED` itself, `fxInitialized` checks the duration twice, and
`isPlayEvent` logs "duration is not set" for every changed position. Cosmetic, but it hides the single rule
"0 = off". *Fix:* one `isEnabled(type)` on `NotificationService` that producers ask before building the notification.

### N10 – Smaller defects
- `IScoredService.submitScore`: `gameService.getGame(...)` can return null (game deleted meanwhile) → NPE after a
  successful post; score shown as raw `getScore()` while the highscore toast uses `getFormattedScore()`.
- `notificationSettings` fields in `NotificationService`, `IScoredService`, `DefaultTableAndFrontendStatusChangeListenerImpl`
  are written by the preference thread and read by event threads without `volatile`; three services cache the same
  object, two others (`AchievementsService`, `CompetitionNotificationsListener`, `RecorderService`) read it on demand.
- Every toast spawns an unnamed non-daemon thread only to sleep (`NotificationStage:195`); an interrupt throws a
  `RuntimeException` and the toast never closes (→ N1). A `PauseTransition` on the FX thread does the same without a
  thread.
- `stages.poll()` in `onHiding` removes the *head*, not the stage that closed; correct only while all toasts have the
  same duration (not true once N4 is fixed).
- Headless + emulator running: `queueNotification(…, false)` never clears the queue (only `pollNotifications` does).
- `LOG.info("Queued {} (Queue size: {})…", queue.size(), notification, …)` – arguments swapped.
- `NotificationStage`: `screenBounds == null` fallback duplicated; `private static double scaling` is shared mutable
  state between stages.
- UI: duration spinner debounces under the key `PreferenceNames.IDLE_TIMEOUT` (copy/paste); every control saves the
  whole object loaded at `initialize`, so a change made meanwhile (MCP `update_settings`, second client) is overwritten.

### N11 – Dead code
`Notification.showOnEmulatorExit`, `Notification.equals/hashCode` (no de-duplication uses them),
`NotificationService.highscoreUpdated/frontendLaunched` (empty), `NotificationStageService extends Application` with
`main`/`start` demo code in the production class, `NotificationFactory` image loader comment "copied from Game".

## 3. Already changed in the working tree

The Discord toast used to be shown on every highscore change as soon as a guild and channel id were configured,
regardless of whether the bot was enabled or the post succeeded. It is now raised by
`HighscoreChangeListenerImpl` via `NotificationService.discordHighscorePublished` after a successful post (uncommitted).
It inherits N3 only indirectly (Discord already skips initial scores).

## 4. Suggested order

1. N1 (robust queue: lock/stage only on success, `finally`, primary-screen fallback, `PauseTransition`)
2. N2 + N7 (release queue on table exit, launch events queue only, own origin for file monitor)
3. N3 (skip initial/replay events)
4. N4 (respect explicit duration, hidden-callback for the recorder)
5. N5 (aggregate achievement toasts per game)
6. N6 (resolve settings + monitor on the server, no REST from the FX stage)
7. N8/N9/N10/N11 cleanup, tests for `NotificationStageService` queue logic (currently untested).

## 5. Fix status (2026-11-29)

All findings fixed.

- **N1** `NotificationStageService` rewritten: the window is built first, a failing build/show drops the notification
  (and fires its `onHidden`) without taking the lock; stale lock released after 3 s; closed windows removed by
  identity; no longer an `Application` (demo `main/start` removed). `NotificationStage` throws instead of returning a
  half-built stage and uses a `PauseTransition` instead of a sleeper thread. Queue logic is injectable (window factory,
  FX executor, headless check) and covered by `NotificationStageServiceTest` (commons).
- **N2/N7** `NotificationService` is a `TableStatusChangeListener` with priority 2000 (runs before the scan
  listeners): a launched table counts as played for 60 s (or while the emulator runs), so launch-time scans are kept
  back; `tableExited` polls the queue. File-monitor scans use the new origin `HIGHSCORE_FILE_CHANGE` (still a play
  event, also sent as `origin` in webhook payloads).
- **N3** `isPlayEvent` skips `initialScore` and `eventReplay`.
- **N4** an explicit `Notification.durationSec` is kept; the recorder waits for the countdown **and** the
  notification's `onHidden` (max. 30 s extra if it is queued behind others).
- **N5** `AchievementsService.notifyPlayers` combines all players: one unlock notification (union of titles), one per
  badge, one for all level-ups.
- **N6** screen and settings are resolved on the server when queuing (`Notification.screen`), no REST calls from the
  stage/controller, no `ServerFX.client` dependency.
- **N8** `GET /notifications/test` returns `NotificationTestResult` (SHOWN/QUEUED/DISABLED/NOT_SUPPORTED/FAILED);
  the preference page shows a hint for everything but SHOWN.
- **N9** `NotificationService.isEnabled()` / `isEnabled(NotificationSettings::isXyz)`; the settings caches in
  `IScoredService` and `DefaultTableAndFrontendStatusChangeListenerImpl` are gone.
- **N10** iScored null game + formatted score, `volatile` settings, log arguments, headless queue drop, UI debounce key,
  UI saves re-read the current settings before applying a change.
- **N11** dead code removed (`showOnEmulatorExit`, `equals/hashCode`, demo code).

Remaining limitation: the monitor list (`MonitorInfoUtil`) is read once at server start, a newly connected monitor
still needs a server restart (server-wide, not notification specific).
