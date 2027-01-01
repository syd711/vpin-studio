- review the cabinet monitor

## Bug reports

Reports are sent to the VPin Mania server (see CLAUDE.md "Bug reports"), done 2026-12-27.

- [ ] Send a test report from the app, local and from a remote client
- [ ] Email about new reports: run the `ALTER TABLE … NotifiedDate` of `create_schema.sql`, check `BUG_REPORT_EMAIL`, deploy, send a test report
- [ ] Global `UncaughtExceptionHandler` in the Studio that offers the dialog (none found so far)
- [ ] Optional: daily run (read only), GitHub issue drafts for confirmed bugs (public: no logs, no personal data)
- [ ] Replace `.github/ISSUE_TEMPLATE/bug_report.md` (asks for browser/smartphone) with an issue form

## VPX 10.9 migration

Two features of the [VPX Migration Wizard](https://github.com/Ltek/vpx-migration-wizard) (MIT) that are still missing, compared 2027-01-01
(v2027.01.01.109). Gaps 1–5 are done, see `RELEASE_NOTES.md` 6.5.1.

### Gap 6: "Can VPX 10.8 be removed?"

Read-only report for an old emulator: what would be lost or break if its folder is deleted. Nothing is moved or deleted.
Wizard: `vpx109_finish.py`.

- [ ] Tables that have not been moved or copied to the new emulator
- [ ] Files that only exist in the old installation, by folder with number, size and examples (ROMs, nvram, ALT sound, ALT color, music, `User`, …)
- [ ] Settings that still point to the old folder: `VPinballX.ini`, table inis, Popper emulators and launch scripts, DOF config, junctions and symlinks
- [ ] VPinMAME (and B2S server) registered in Windows from the old folder
- [ ] Folders inside the old one that are still needed, e.g. `PinUPSystem`, `POPMedia`, `PUPVideos`, `DirectOutput`
- [ ] Reuse `LegacyAssetsService` (missing assets per table) and `TablesFolderCheckService`; the "Tables" tab of the VPX settings may be the place for it

### Gap 7: Table audit

Runs the check of VPX 10.9 for all or selected tables (`VPinballX… -PrefPath <folder> -Audit "<table>.vpx"`) and groups the findings by cause.
It does not play the table: ROM, B2S, PUP and DOF problems are not found. Wizard: `vpx109_audit.py`, `vpx109_audit_report.py`.

Checked in the VPX sources (builds 7447 to 7546, `AppCommands.cpp`, `main.cpp`, `TableAudit.cpp`), not run yet:

- VPX loads the table, writes the findings to the log and exits by itself. No player or editor window, the script is only parsed, the table is not saved.
- If loading fails (damaged file, newer file format) or the command line is wrong, the Windows build shows a message box and waits for OK.
- The exit code is always 0 after an audit, also if the table could not be loaded. VPX then audits what it has, so "No issue identified." is not proof.
- The log is `vpinball.log` in the `-PrefPath` folder, only with `[Global] EnableLog` (default on). It is not reset for an audit. The findings are one log
  entry: `Table audit:` in the line with the time stamp, then one line per finding: `. Error: …`, `. Warning: …`, `. …` (info). "No issue identified." has no prefix.
- Without a `VPinballX.ini` in the `-PrefPath` folder, VPX uses the one next to its executable and saves it.
- It decodes all sounds and opens the sound devices for it, nothing is played.

- [ ] Measure on a cabinet: time per table (large ones), does it work while the frontend is running
- [ ] Job with progress and cancel, one table at a time, not while VPX is running. Timeout that ends the own process: a message box blocks it forever
- [ ] Own settings folder with a copy of the `VPinballX.ini` (`EnableLog = 1`), so the settings and the log of the user are not touched. Delete the log before each table
- [ ] Parse the entry up to the next time stamp and group the findings: may fail, may stutter, can be ignored on a cabinet. `ERROR` entries before `Table audit:` = not loaded correctly
- [ ] Skip tables that have not changed since the last audit (file and VPX version)
- [ ] Extend the watchlist of `/upstream-changes` (`src/core/TableAudit.cpp`), the texts can change with every VPX release
