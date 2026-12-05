# TODO

## Java runtime update

Implemented 2026-11-30 (concept: https://claude.ai/artifact/3njrvECdPVi8FYeWys3F5K, how-to in CLAUDE.md "Java Runtime
Updates"): `runtime.json` manifest, `RuntimeUpdater`, swap in all update scripts, REST, "Java Runtime" card in
Preferences → Help & Support, `bump-jre.yml`, Linux `jre/` launchers, defects fixed. `runtime.json` still pins
Zulu 25.34.17, so the update buttons stay disabled until a bump is released.

- [ ] Test before the first bump: Windows full install (server + local client + VPin-Studio-App.exe), Windows client,
  Linux client/server (incl. legacy `zulu*-linux_x64/` symlink path), macOS DMG x64 + arm64 (Azul `zulu-25.jre/Contents`
  vs. jpackage `Contents/runtime/Contents`, re-sign)
- [ ] Update dialog: server/client runtime rows when an app update also brings a runtime
- [ ] Toolbar badge for a recommended runtime update
- [ ] Open: Azul CDN only, or re-host runtimes as release assets (~400 MB per release)?

## Exporter (`server/exporter`)

Analysis + fixes done 2026-11-30 (31 tests in `server/exporter/*Test`): `filepath` file write removed, request state
in the `ExportOptions` record, RFC 4180 CSV, rows always match the headers, self-contained HTML export
(`ExportWriter.toHtml`), proper status codes and i18n error keys, all emulators for highscores.
The endpoints (`GET /api/v1/export/{tables,highscores,backglasses,media}[/plain]`) have no caller in the UI, REST client,
MCP server or documentation.

- [ ] Performance: the export still runs synchronously in the request thread (one `getTableDetails` per game, every
  `.directb2s` parsed). Make it a job with progress if large installations time out
- [ ] Keep the reflection-based "all columns" export (every new Game getter becomes a column), or switch to a fixed,
  versioned column set?
- [ ] Breaking changes for possible external users: `filepath` removed, CSV now RFC 4180 (no `\` escaping), column
  names `…Exists` / `frontend.…`, downloads are `.csv` instead of `.xls` → mention in the release notes

## Active player

Planned 2026-12-05, nothing implemented yet. The default player (`Player.administrative`) stays the cabinet owner,
can't be deleted and is the fallback. New: the **active player**, the one player who is currently playing. It gets
anonymous `???` scores and the achievements. Switching needs ≥ 2 built-in players; the order is by name, "next" wraps.

Decisions:
- "Remember the active player" is a setting, **default off**
- A switch while a table runs applies to the **current game** (the player active at game end gets the credit)
- Players with "Track achievements" off can be active: they get the `???` scores, no achievements are recorded
- The pause menu entry depends only on its pause menu setting, not on a bound switch key

### Server
- [ ] New JSON settings `PlayerSettings` (`PreferenceNames.PLAYER_SETTINGS`): `rememberActivePlayer = false`,
  `activePlayerId`. Also needs the String field + getter/setter in the server `Preferences` entity
- [ ] `PlayerService`: `getActivePlayer()` (falls back to the default player), `setActivePlayer(id)`,
  `switchToNextPlayer()`, `ActivePlayerChangeListener`; `playerDeleted` of the active player → default player
- [ ] Remember off: the active player is reset to the default player on server start and on every frontend
  (re)start (`FrontendStatusService.notifyFrontendRestart` / frontend launch). So a cabinet that is switched on starts
  with the default player; a switch lasts until the next restart. Remember on: kept until someone switches
- [ ] REST `PlayersResource`: `GET /api/v1/players/active`, `PUT /api/v1/players/active/{id}`,
  `POST /api/v1/players/active/next` + `PlayersServiceClient`
- [ ] Notification on every switch: `showNotificationNow` (also during a game), player name, avatar as round badge via
  `Notification.setGraphic` (initials badge without avatar), texts in `ServerMessages`
- [ ] MCP: `get_active_player`, `set_active_player` in `McpPlayerTools`

### Preferences
- [ ] Rename nav item `preferences.nav.rankings` "Player Ranking" → "Players" (all bundles), page
  `preference-player_rankings.fxml` (`PreferencesController:285`)
- [ ] New `sm-tile` card "Active player" on that page: checkbox "Remember the active player" + description of the
  off behaviour (reset to the default player when the server or the frontend starts)
- [ ] Pause menu preferences: checkbox "Show player switcher" (`PauseMenuSettings.showPlayerSwitcher = true`)

### Key binding
- [ ] `PauseMenuSettings`: `playerSwitchButton`, `playerSwitchButtonDoublePress`
- [ ] `KeyBindingsDialogController` + FXML: row "Switch player" with double press checkbox (like the VR toggle)
- [ ] `InputEventService.onPlayerSwitch()` (own thread, frontend or emulator running, ignored with < 2 players):
  `switchToNextPlayer()` + notification

### Window toolbar
- [ ] `scene-header-resizeable.fxml`: player switcher before `maniaBtn` (`MenuButton`: avatar + name of the active
  player, menu lists all players, active one checked), hidden with < 2 players, styleguide tokens only
- [ ] Sync without push channel: reload on window focus, on player changes in the UI and by a light poll (~10 s)

### Pause menu
- [ ] `PauseMenuItemTypes.playerSwitch`, added by `PauseMenuItemsFactory` directly after "Continue" if
  `showPlayerSwitcher` and ≥ 2 players; title "Player", description = active player name, avatar as image
- [ ] `MenuItemSelectionState.enter()`: "Start" switches to the next player, updates the item in place, shows the
  notification, the menu stays open
- [ ] `AchievementsMenuItemController.trackedPlayer()` → active player (null if not tracked → item hidden)
- [ ] `WovpMenuItemController`: preselect the active player's WOVP account (instead of default player first)

### Highscores (`???` scores)
`parseScores` runs again for history, versions, summaries, Discord and offline competitions, so resolving `???` to
the *current* active player would re-credit all old anonymous scores on every switch.
- [ ] `HighscoreService.updateHighscore`: for a changed position with `???`, record the active player in a new nullable
  JSON column on `Highscore` (+ `HighscoreVersion`): score value → player id (value, because entries move positions)
- [ ] `HighscoreParsingService.parseScores` uses that mapping; without an entry (old data) the default player as today
- [ ] `PlayerService.validateInitials`, `ScoreFilter` ("no default player" → "no active player"),
  `ScreenshotService.writeScore` → active player
- [ ] A switch during a running game: the score is detected after the exit, so it already gets the new player

### Achievements
- [ ] `AchievementsService.evaluateGame` / `evaluateLive`: only the active player instead of all tracked players;
  player kept on `ActiveSession`, a switch during the game updates it and moves the live unlocks of that game
  (`round.liveUnlocks`) to the new player. Active player not tracked → nothing recorded, log message
- [ ] Multiplayer games: only the active player (global tallies still count)
- [ ] Notifications: single player, no "who" lists any more
- [ ] `getTrackedPlayers()` stays for cloud sync/restore (`AchievementsCloudService`) and the "no tracked player" check
- [ ] "Track achievements" wording in the player dialog and achievements preferences: "may be tracked when active"
- [ ] UI: `AchievementsController` starts on the active player; `TableOverviewController` achievements column uses
  the active player and reloads after a switch
- [ ] CLAUDE.md "Attribution" design decision → credited to the active player

### Other
- [ ] Players view (`BuiltInPlayersController`): "active" marker next to "default", context action "Make active"
- [ ] Renamed/deleted players: switcher and pause item reload
- [ ] Tests: `PlayerServiceTest` (active, next, wrap, delete fallback, reset on start when not remembered), input key
  test, `???` mapping in the highscore parser, `AchievementsServiceIntegrationTest` (only active player, mid-game
  switch); restore `testsystem/` afterwards
- [ ] i18n: all UI, commons and server bundles (literal characters, `…`)
- [ ] Wiki: Achievements attribution, Players, Key bindings, Pause menu
