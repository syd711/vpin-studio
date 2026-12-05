# Overlay Integration – Functional Analysis (2026-11-29)

## Status: all fixed 2026-11-29

| # | Fix |
|---|-----|
| O1 | `ServerFX.getOverlaySettings(true)` clears the client cache on every show (and for maintenance) |
| O2 | `ServerFX.resolveFxScreen` + `placeOnScreen`: the stage moves to the selected screen on every show (JavaFX `Screen` matched like PauseMenu/NotificationStage) |
| O3 | `VPinStudioApp` sets the resource bundle, uses the same screen helpers |
| O4 | `ServerFX.resolveOverlayMonitor` falls back to the primary monitor; visibility is reset when showing fails |
| O5 | `InputEventService.tableLaunched/frontendExited` → `hideOverlay()`; the overlay key still works during a game (decided) |
| O6 | `ShutdownThread` only counts the pause menu as "UI visible" |
| O7 | No direct `Platform.runLater` in `InputEventService`: `ServerFX.showOverlay` is thread safe, `frontendLaunched` uses `showOverlay(true, 1000)` |
| O8 | `showOverlay` prepares on the "Overlay" executor; `OverlayController`, `WidgetCompetitionController` and `WidgetCompetitionSummaryController` load in the background (`JFXFuture`), outdated results are dropped |
| O9 | `ServerFX.overlayVisible` (volatile) is the only flag, `ServerFX.isOverlayShowing()`; a generation counter orders show/hide/test requests |
| O10 | External page: loaded once via `load(url)`, `about:blank` on hide/replace, `normalizeUrl` adds https:// (`WidgetExternalPageControllerTest`) |
| O11 | Player rank loads avatars once per refresh (no thread per cell); latest scores: no media request for unknown games, empty placeholder shown; competition widget's contradictory `setVisible` removed (stays visible with the "no competition" title) |
| O12 | One daemon "Overlay To Front" thread per show that stops when superseded; cursor set on the FX thread; no sleep on the FX thread; FXML load failure handled |
| O13 | Resolution bucket and latest-score limit use JavaFX (logical) screen bounds |
| Test | `GET system/overlay/test/{seconds}`, `SystemServiceClient.testOverlay`, "Test Overlay" tile in `preference-overlay.fxml` (10 s); the "restart required" hint at the screen combo was removed |

Decided behaviour: the pause button toggles the overlay while no game runs (with "pause menu instead of overlay"), and
the overlay key opens the overlay during a running game.

Scope: the full-screen cabinet overlay (dashboard with latest scores / player ranking / offline competition /
external page). The layout is out of scope. The pause menu and highscore cards share `ServerFX` but are only covered
where they interact with the overlay.

## How it works

| Step | Code |
|------|------|
| Settings (`designType`, `pageUrl`, `showOnStartup`, `overlayScreenId`) | `OverlaySettings`, key `overlaySettings`; edited in `OverlayPreferencesController`, also writable via MCP (`McpSettingsTools`) |
| Overlay key binding | `PauseMenuSettings.overlayButton` / `useOverlayKey` ("show pause menu instead of overlay"), `KeyBindingsDialogController` |
| JavaFX bootstrap inside the server | `InputEventService.onApplicationReady` → `ServerFX.main` → `ServerFX.start` creates the overlay stage (always on top, full screen, primary monitor) |
| Toggling | `InputEventService.controllerEvent` → `onToggleOverlayEvent` → `Platform.runLater` → `ServerFX.showOverlay(bool)` |
| Show on startup | `InputEventService.frontendLaunched` (if `showOnStartup`) |
| Rendering | `showOverlay` reloads `scene-overlay-<hd/wqhd/uhd><design>.fxml` on **every** show, then `OverlayController.refreshData()` refreshes the included widgets |
| Data | the server talks to itself over HTTP through `ServerFX.client` (`new VPinStudioClient("localhost")`) |
| Side effects | `ShutdownThread` resets the idle timer while `ServerFX.isOverlayVisible()` is true |
| Standalone | `vpin-studio-app` / `VPinStudioApp`: the same overlay as its own process, exits on any key |

Rule while visible: any key hides it (`controllerEvent` line 118). Otherwise the overlay key toggles it if the frontend
is running. With `useOverlayKey`, the overlay key **and** the pause key open the pause menu while an emulator runs,
and toggle the overlay while it doesn't.

---

## Findings

### High

**O1 – Overlay settings changes are never picked up by the server-side overlay**
`PreferencesServiceClient.getJsonPreference` (rest-client, lines 53-64) caches every JSON setting forever per client
instance. Saving from the Studio UI only clears the cache of the *UI's* client. `ServerFX.client` is a separate
instance in the server process, and nothing on the overlay path clears its cache. Only `PauseMenu.preparePauseMenu`
calls `clearCache()` (PauseMenu.java:324).
- Effect: changes to the design, overlay screen or external page URL (from the Studio or MCP) are ignored until the
  server restarts **or** someone happens to open the pause menu. This looks like "the setting doesn't work."
- `showOnStartup` is not affected: it is read server-side via `preferencesService` in `InputEventService.preferenceChanged`.
- Fix: in `ServerFX.showOverlay(true)`, call `client.getPreferenceService().clearCache(OVERLAY_SETTINGS)`
  (and `SYSTEM_NAME` is uncached anyway). Alternatively, clear it from `InputEventService.preferenceChanged(OVERLAY_SETTINGS)`.

**O2 – The "overlay screen" setting does not move the overlay**
`ServerFX.start` (ServerFX.java:365-375) places the stage on `MonitorInfoUtil.getPrimaryMonitor()` once, and nothing
repositions it afterwards. `overlayScreenId` is only used to pick the resolution bucket (`resolveDashboardResolution`)
and the rotation (`OverlayController.refreshData`, -90° unless the *selected* screen is portrait).
- Effect: if a non-primary screen is selected, the overlay still appears on the playfield, but with the layout size
  and rotation of the other screen (e.g. a landscape backglass gives a rotated layout sized for that screen).
- The standalone `VPinStudioApp` (lines 52-60) and the maintenance stage (ServerFX.java:254-261) both do position on
  the selected screen, so the server overlay is the odd one out.
- Fix: in `showOverlay(true)`, resolve the screen and call `setX/setY` (use `getScaledX()` like `PauseMenuUIDefaults`)
  before `setFullScreen(true)`. Full screen has to be toggled off/on to switch monitors.

**O3 – Standalone overlay app (`VPinStudioApp`) cannot load the dashboard**
`VPinStudioApp.start` (line 71) creates the `FXMLLoader` without `setResources(Messages.getBundle())`. All
`scene-overlay-*.fxml` files contain `%` keys since the i18n sweep (title label; the included widgets inherit the
parent's missing bundle). This gives a `LoadException: No resources specified` → error alert → `System.exit(-1)`.
- Only relevant if `vpin-studio-app` is still shipped. If not, consider dropping the module.

### Medium

**O4 – A stale/unknown `overlayScreenId` breaks the overlay silently**
`SystemServiceClient.getScreenInfo(id)` returns `null` when the id is no longer in the monitor list (monitor removed,
or the JNA/GDE list choice in `MonitorInfoUtil` changed the ids). `resolveDashboardResolution`
(ServerFX.java:217-219), `OverlayController.refreshData` (line 57-58) and `WidgetLatestScoresController.refresh`
(line 77, inside a thread → the loading spinner never goes away) dereference it without a check. In `showOverlay` the
NPE is outside the `IOException` catch, so it propagates out of `runLater` **after** `overlayVisible = true` was set.
The overlay never appears, and `ShutdownThread` thinks it is visible (see O6) until the next key press.
- Fix: fall back to the primary monitor in one helper (`ServerFX.resolveOverlayScreen()`) and use it everywhere.
  Set `overlayVisible` only after the stage is shown.

**O5 – The overlay is not hidden when a game starts or the frontend exits**
`tableLaunched` / `frontendExited` (InputEventService.java:329-348) close the pause menu but leave the overlay alone.
The overlay normally disappears only through a key press. Games started without a key (Studio/"launch table", MCP,
frontend autostart, the show-on-startup overlay still up when Popper launches a table from its own startup) end up
under an always-on-top full-screen window. The overlay also stays up after the frontend is closed.
- Fix: in `tableLaunched` and `frontendExited`, hide it if visible (`overlayVisible = false; runLater(showOverlay(false))`).

**O6 – "Show overlay on startup" disables the idle shutdown**
`ShutdownThread` (lines 36-42) resets `idleMinutes` every minute while `isOverlayVisible()`. The startup overlay
appears without anyone at the cabinet, so a cabinet that boots and is left alone never reaches the idle timeout.
- Fix: only count the pause menu, or reset only on input (`notifyKeyEvent` already does), or auto-hide the overlay
  after N minutes.

**O7 – `Platform.runLater` is called before the "is JavaFX available" check**
`onToggleOverlayEvent` (line 209) and `frontendLaunched` (line 314) call `Platform.runLater` first and
`ServerFX.ifAvailable` inside it. If JavaFX failed to start (the case `waitForOverlay()` explicitly handles), `runLater`
throws `IllegalStateException: Toolkit not initialized`. In `onApplicationReady` → `frontendLaunched()` (line 434, the
frontend is already running at server start) this throws **before** the table/frontend/controller listeners are
registered (lines 438-445). So pause menu, recording, screenshot, reset and VR keys and the table status hooks of this
service are all dead, and the exception escapes an `ApplicationReadyEvent` listener.
- Fix: check `ServerFX.getInstance() != null` before `runLater` (e.g. give `ServerFX.ifAvailable` a `runLater` variant).

**O8 – Blocking HTTP calls on the shared FX thread**
`showOverlay` runs on the FX thread and makes synchronous REST calls to its own server: settings, screen info, system
name, active competition. `WidgetCompetitionController.refresh` starts a thread that does nothing but `runLater`, so
`setCompetition` makes its score list, standings, avatar and asset calls on the FX thread too. It also triggers
`WidgetCompetitionSummaryController` (game lookup, the same standings again, media, wheel icon, competition background
and `getPersistentCachedUrlImage("…vpin-mania.net/wheels/…")`, an **internet** download on a cache miss).
- Effect: every overlay show freezes the one FX thread the pause menu, notifications and highscore cards also use. A
  slow or offline vpin-mania.net makes it noticeably worse.
- Fix: fetch everything in a background task and only apply the results in `runLater`. Load the standings once and pass
  them to the summary.

### Low

**O9 – Two independent visibility flags**
`InputEventService.overlayVisible` (flipped immediately, written from the input thread *and* from the FX thread in
`frontendLaunched`) and `ServerFX.overlayVisible` (flipped later in `runLater`, read by `ShutdownThread`). Neither is
volatile, and they can drift apart (O4). Use `ServerFX.isOverlayVisible()` as the single source of truth and make it
volatile.

**O10 – External page widget**
- `initialize` calls `load(pageUrl)`, then `refreshData` → `refresh()` calls `reload()` straight away: double request,
  and the first load gets aborted.
- `showOverlay(false)` only hides the stage. The WebView keeps running, so streams/videos/audio on the page keep playing.
  Every re-show creates a new WebView without unloading the old one (`root.setCenter` replaces it, but the engine lives
  until GC). Fix: `engine.load("about:blank")` on hide/replace.
- No URL validation (e.g. a missing scheme fails silently).

**O11 – Widget data loading**
- `WidgetPlayerRankController`: the `columnName` cell value factory starts **a new thread per cell evaluation**
  (line 125). Cell value factories run on every layout/refresh, and `refresh()` calls `setItems` plus `tableView.refresh()`.
  `getAssetService().getAsset(...)` returning `null` → NPE in that thread. The `loading-overlay.fxml` loaded in
  `initialize` is thrown away (dead code).
- `WidgetLatestScoresController`: 2 requests per score (`getGameCached` + `getFrontendMedia`, the media is fetched
  before the `game == null` check). The "no highscores" label is built but never added (line 96 commented out), so an
  empty cabinet shows an empty panel.
- `WidgetCompetitionController.refresh` sets `root.setVisible(true)` after `setCompetition` set it to
  `competition != null`. Without a competition this shows the "no offline competition" title with tiles left at their
  defaults. Decide which one is intended.

**O12 – Threading / focus nits in `ServerFX`**
- Every show starts a thread that calls `toFront` 4× with a 2.5 s sleep each (10 s). `toFront` sets the cursor
  **off** the FX thread (line 189). Repeated toggles stack these threads, and each `toFront` steals focus from the
  frontend/VPX while the overlay is up.
- `frontendLaunched` does `Thread.sleep(1000)` *inside* `runLater`, blocking the FX thread for a second.
- `showOverlay(true)` NPEs on `overlayController.refreshData()` if the FXML failed to load (the IOException is logged,
  then `overlayController` is null on first use).

**O13 – Resolution bucket uses physical pixels (unverified)**
`MonitorInfoUtil.gdToMonitorInfo` multiplies the width by the Windows scaling, and `resolveDashboardResolution` /
the latest-scores limit use that. JavaFX lays out in logical pixels, so a 4K screen at 150 % (2560 logical) gets the
`uhd` design meant for 3840. Check this on a scaled display before changing anything.

### Gaps / questions

- There is no way to preview or test the overlay from the Studio (the pause menu has `system/pausemenu/test`). A
  `system/overlay/test/{seconds}` endpoint and a button on the overlay preference page would make O1/O2 visible
  right away.
- With `useOverlayKey`, the **pause** button toggles the overlay while no emulator runs (line 166). Intended, or should
  it only open the pause menu in-game?
- Without `useOverlayKey`, the overlay key shows the overlay over a running game (`frontendIsRunning` stays true
  during play). Intended?

## Suggested order

1. O1 + O2 + O4 together (one `resolveOverlayScreen()` helper, clear the cache on show, reposition the stage)
2. O5, O7 (small, isolated)
3. O6 (needs a product decision)
4. O8, then the low items
5. O3: fix the one line, or remove the module
