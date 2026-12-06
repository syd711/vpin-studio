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

## VPX 10.9 transition / move & copy to the 10.8.1 layout

Done 2026-12-06 (checked against the "Transitioning to 10.9 from a 10.8 Install" wiki and vpinball `docs/FileLayout.md`,
release notes 6.0.1, wiki `VPX-10.8.1-Migration#vpx-109`): `.vbs`/`.nix`/`.scv` moved along, ROM alias →
`pinmame/alias.txt` (+ lookup in `VPinMameRomAliasService#getRomForAlias(emulator, gameFolder, alias)`), remaining files
of a per table source folder copied, `VPReg.ini` support (`VPRegIni` maps it onto an in-memory POIFS for the
adapters), EM text file / `pinmame/altsound` fallbacks, `<tables>/user` watched. Dialog: options "Copy the media into
the medias folder" and "Copy the coin door settings (VPMKeys.vbs)", setup hints from `POST games/moveOrCopy/check`
(`GameMoveCopyService#check`). B2S table settings need no copy (`B2STableSettings.xml` is keyed by ROM).

- [ ] App check: dialog with a 10.9 target (hints, coin door option only when the files differ, medias export),
  move of a per table table with alias, `VPReg.ini` highscores of a real 10.9 table
- [ ] Plugin ids of the `[Plugin.<id>]` sections (PinMAME, B2S, PUP, Serum, VNI, AltSound) verified against a real 10.9
  `VPinballX.ini`? Only `PinMAME` is confirmed (score-server installer)
- [ ] `mINI` value quoting in `VPReg.ini` is unverified (values are read/written raw, separator style is kept)
- [ ] Per table `user` folders are not watched by `HighscoreMonitoringService` (only the installation and tables
  `user` folders); highscores are still read when the game ends
- [ ] Open: bulk migration of a whole installation — the dialog already takes a multi-selection, so probably not needed
