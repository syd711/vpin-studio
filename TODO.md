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
