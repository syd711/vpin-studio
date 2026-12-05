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

Implemented 2026-12-05 (uncommitted), details in CLAUDE.md "Active player". Decisions: "Remember the active player"
default off (reset on server and frontend start), a switch during a game applies to that game, players without
achievement tracking can be active (scores only), the pause menu entry depends only on its pause menu setting.

Done: `ActivePlayerService` + REST + MCP (`get_active_player`, `set_active_player`), cabinet notification with avatar,
"Switch Player" key, window header switcher, pause menu entry after "Continue", Players view marker + "Make Active
Player", "Preferences → Players" (renamed from "Player Ranking") with the remember option, `???` scores credited per game
(`Highscore.anonymousPlayers`), achievements only for the active player (live unlocks moved on a mid-game switch),
Achievements view without its own player selection (shows the active player), i18n (6 languages), wiki (Players, Achievements, Preferences), unit + integration tests.

- [ ] Test on the cabinet: key switch + notification (avatar and initials badge), pause menu entry (Start switches,
  image/label update in place), header switcher follows a cabinet switch (10 s poll / window focus), frontend restart
  resets the player when not remembered
- [ ] Mid-game switch with live tracking (score-server plugin): live unlocks are moved to the new player — no
  automated test (needs a running `LiveTable`)
- [ ] Studio clients connected to the same cabinet only see a switch after the poll (no push channel)
- [ ] Header switcher avatars don't follow the Ctrl +/- font size (fixed 18px, the round clip doesn't scale)
