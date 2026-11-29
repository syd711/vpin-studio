# VR Mode – Functional Analysis (2026-11-29)

Scope: functionality only (no layout). Branch `aw-port`.

## Fix status (2026-11-29)

| # | Status | Fix |
|---|---|---|
| H1 | fixed | `vrEnabled` is server-owned (`VRService.preferenceChanged` ignores and re-saves it); prefs page reloads before saving; enable never backs up a script equal to the VR script, disable only restores while the VR script is applied |
| H2 | fixed | disabling the feature while VR is on leaves VR (async thread); startup `reconcile()` repairs the old stuck state |
| H3 | fixed | `vpxService.getVPXFile(emulator)` |
| H4 | fixed | new `VRFileSwapper` (journal `resources/vr/active-file-swaps.txt`): swap-out writes the active file back to `resources/vr/<id>/`; upload while active applies immediately |
| H5 | fixed | swap-out is driven by the journal, restores the parked file even if the active one is missing |
| M1 | fixed | Emulators view: start script read-only while VR is on (tab tooltip), VR script edits go live |
| M2 | documented | Studio launch can't run Popper launch scripts; logs a warning in VR mode |
| M3 | fixed | toggle lock, per-emulator try/catch, journal + startup reconcile (files only, scripts untouched on startup) |
| M4 | fixed | `VRService.restoreTableIni()` before rename/delete/clone (`GameMediaService`), move/copy (`GameMoveCopyService`), ini upload (`UniversalUploadService`) |
| M5 | fixed | sidebar toggle tooltip says when the desktop ini comes back |
| M6 | unchanged | covered by the dangling-swap restore on frontend events and server start |
| L1 | fixed | upload only accepts the emulator's config file names (case-insensitive), stored under the runtime name; errors reach the UI |
| L2 | fixed | prefs show "(not uploaded)" / "(active)", Edit opens the current VR version in the text editor |
| L3 | fixed | parked desktop file is now `<file>.desktop`, legacy `<file>.vr` backups are still restored |
| L4 | partly | cabinet toggle shows a notification; toolbar re-syncs on toggle/prefs change (no server push); Popper restart behaviour not verified |
| L5 | fixed | `CODE_VR_DISABLED` only when the VR support is enabled |
| L6 | fixed via journal | shared config files: the journal records which emulator's VR file is applied |
| L7 | fixed | dead `EmulatorChangeListener` removed |

Tests: `VRFileSwapperTest` (new), `VRServiceTest` (rewritten), `VRServiceTableIniTest`, `VRTableIniSwapperTest` – 52 green.
`FrontendStatusServiceTest` has 2 pre-existing failures (listener exceptions in `notifyFrontendLaunch/Exit`), unrelated.

## 1. How it works

Two settings in `VRSettings` (`PreferenceNames.VR_SETTINGS`):
- `enabled` – feature switch (Preferences → VR). Shows the toolbar button, the VR script tab, the VR ini rows.
- `vrEnabled` – the actual mode. `VRService.isVRModeActive()` = `enabled && vrEnabled`.

Toggle entry points → `VRService.toggleVRMode()`:
- Toolbar button (`ToolbarController.onVrToggle` → `GET /api/v1/vr/toggle`)
- Cabinet key `PauseMenuSettings.vrToggleButton` (`InputEventService.onVrToggle`, new thread per press, only while frontend or emulator runs)

The toggle flips and **saves `vrEnabled` first**, then `onVRToggle()` runs for every VPX emulator:

| What | VR on | VR off |
|---|---|---|
| Launch script (`toggleEmulatorScripts`) | current script → `EmulatorDetails.originalLaunchScript`, VR script → emulator, `emulatorService.save()` | `originalLaunchScript` → emulator |
| DMDDevice.ini / VPinballX.ini (`toggleVRFiles`) | `<file>` → `<file>.vr` (backup), copy of `resources/vr/<emuId>/<file>` → `<file>` | delete `<file>`, `<file>.vr` → `<file>` |
| Table inis | — | `tableIniSwapper.restoreAll()` |

Per table ini (`VRTableIniSwapper`, journal `resources/vr/active-table-ini-swaps.txt`):
- At rest `<t>.ini` (desktop) + `<t>.vr.ini`; swapped `<t>.ini` (VR) + `<t>.ini.desktop` (parked).
- Swap in: `tableLaunching` (synchronous, before the emulator starts; Popper launch event and all Studio launch paths), only if VR mode is active, VPX table and a `.vr.ini` exists. Other open swaps are reverted first.
- Swap out: `tableExited` (always, priority 1000 = first listener), `frontendLaunched/Exited/Restarted` when no game is active, server start, VR off.
- Swap out moves the active file back to `.vr.ini`, so **changes made in VR are kept**.
- Manual toggle in the table sidebar (`PUT vr/tableini/{id}/toggle`), refused while the table is running.
- Integrations: rename (`GameMediaService`), clone/copy (`cloneVRIniFile`), delete, VPA backup (picks the right files while swapped), upload of `*.vr.ini`.

The table ini part is solid and well tested (`VRTableIniSwapperTest`, `VRServiceTableIniTest`). Almost all problems are in the **global toggle** (scripts + global ini files), which has no tests for the file and script paths.

## 2. Findings

### High

**H1 – A stale settings write can permanently destroy the desktop launch script.**
`VRPreferencesController.initialize()` loads `VRSettings` once; the `enabled` checkbox listener saves the whole object, including the stale `vrEnabled`. The same happens through the MCP settings tool (`McpSettingsTools`, `VR_SETTINGS` is writable). `VRService.preferenceChanged()` just takes over the new flag, nothing gets toggled.
Scenario: open the VR preferences → toggle VR on (toolbar or cabinet key) → click the checkbox → `vrEnabled=false` is saved while scripts/files are still in the VR state. The next toggle goes down the *enable* path: `toggleEmulatorScripts` saves the current launch script (the VR one) as `originalLaunchScript`. The desktop script is gone and VR off now "restores" the VR script. `enableVRFile` does not have this problem (it stops when `.vr` exists), so only the scripts get corrupted.
Fix: `vrEnabled` should belong to the server only. `preferenceChanged` keeps the current `vrEnabled` (or runs `onVRToggle` when the value changes); the UI never sends it. Also, don't overwrite `originalLaunchScript` when the emulator's current script already equals the VR script, or keep an "applied" marker.

**H2 – Turning the VR feature off while VR mode is on gets you stuck in VR.**
`toggleVRMode()` returns early when `!enabled` and the toolbar hides the button. The VR scripts, VR ini files and `vrEnabled=true` stay. Table swaps stop because `isVRModeActive()` is false, but the emulator still launches with the VR script and VR global inis. The only way back is turning the feature on again.
Fix: when `enabled` goes true → false while `vrEnabled`, toggle off first (server side in `preferenceChanged`).

**H3 – The VPinballX.ini swap targets the wrong file for VPX 10.8.1+.**
`VRService.getVRFiles()` uses `vpxService.getVPXFile()`, which on Windows is always `%APPDATA%/VPinballX/VPinballX.ini`. VPX 10.8.1+ reads `%APPDATA%/VPinballX/<major.minor>/VPinballX.ini` or the ini next to the exe (`VpxIni.find`, already used by `getVPXFile(GameEmulator)` and `TextEditService`). On such installs the old file usually doesn't exist, so `toggleFile` logs "Skipped" and the VR VPinballX.ini is never applied. If it does exist, the wrong file gets replaced. The preferences page also shows this wrong path as "original".
Fix: `vpxService.getVPXFile(gameEmulator)`.

**H4 – The global ini swap loses changes and never picks up updates.**
- VR off deletes the active file. Everything written during the VR session is lost: VPX saves VPinballX.ini on exit, and Studio writes DMDDevice.ini (DMD positioning) and VPinballX.ini (plugin installer, text editor). The stored VR file never changes, so VR settings can't be adjusted "in VR".
- Uploading a new VR file while VR is on has no effect until you toggle off and on again (`enableVRFile` stops on "backup already exists").
- This is the opposite of the table ini swapper, which keeps changes.
Fix: on VR off, move the active file back to `resources/vr/<emuId>/` (same as `VRTableIniSwapper.restore`), and re-apply on upload while VR is active.

**H5 – The desktop backup is never restored if the active file is missing.**
`toggleFile` skips when `originalFile == null`, and `VRFilesInfo` only sets the field if the file exists. `disableVRFile` also requires `originalFile.exists()`. When `enableVRFile` has already renamed the original to `.vr` but the copy fails, or the active file gets deleted during the session, the desktop config stays as `<file>.vr` for good. Each VR off logs "Skipped".
Fix: when disabling, use the backup's presence as the trigger, not the active file.

### Medium

**M1 – Script edits in the Emulators view while VR is on get lost.**
While VR is on, the "Start script" tab shows and saves the active script, which is the VR one. VR off restores `originalLaunchScript`, so those edits disappear without notice. Edits in the "VR script" tab are only stored in `EmulatorDetails` and don't take effect until the next re-toggle. Either show a warning while VR is on, or route the edits (start tab → `originalLaunchScript`, VR tab → also apply to the emulator).

**M2 – A Studio launch in VR mode is only half VR.**
`GamesResource` → `vpxService.play()` starts the exe directly, so the VR launch script is never used. Only the table ini swap (and the global inis) apply. If the VR script picks another exe or other parameters, a Studio launch is not real VR. Decide whether a Studio launch should use the VR exe/params, or document it.

**M3 – The global toggle is neither atomic, synchronized nor recoverable.**
- The preference is saved before the work. If one emulator throws, the loop stops and the rest stay in the old state, with no rollback.
- No journal and no startup reconciliation (unlike the ini swapper), so a crash mid-toggle leaves a mixed state.
- `toggleVRMode` is not `synchronized`, and the cabinet key starts a new thread on every press. Two fast presses, or key plus toolbar, can interleave. `vrSettings` is also swapped from the listener thread without `volatile`.

**M4 – Rename/delete/move while a table ini is swapped corrupts the files.**
A swap can last a while (manual toggle). Rename then renames `<old>.ini` (VR content) to `<new>.ini` as the desktop ini. `<old>.ini.desktop` stays behind, and the journal still points to `<old>.ini`. The next restore turns the parked file back into `<old>.ini`, an orphan. Delete removes the VR content and keeps `.ini.desktop`, which the next restore turns back into a `<old>.ini` for a table that no longer exists. A `<t>.ini` upload while swapped lands in the VR slot.
Fix: call `vrService` swap-out before rename, delete, move and ini upload (or refuse them), the way `VpaService` already handles backups.

**M5 – The manual "active ini" toggle silently reverts itself.**
It is reverted by every frontend launch/exit/restart event, a server restart, VR off, or a VR launch of another table. With VR mode off, a manually swapped table still launches with the VR ini and is reverted on exit. The UI doesn't say any of this. Decide what it's for (test/edit aid vs. persistent choice) and make the UI say so.

**M6 – Things that silently disable the table ini mechanism.** With `eventsEnabled=false`, `notifyTableLaunching` is skipped, so there is no swap at all. `onGameExit` skips `tableExited` when the game status isn't active. The leftover swap is caught by the dangling restore on the next frontend event, which mitigates it, but only then.

### Low

- **L1** – `POST vr/files/{emuId}` writes to `new File(vrFolder, file.getOriginalFilename())` without checks: any name is accepted and `../` is possible. Only the UI file chooser restricts it. Lookup goes by the *runtime* file name, so on Linux a case mismatch (e.g. `dmddevice.ini` vs. `DmdDevice.ini`) is never found.
- **L2** – VR preferences: the VR paths are shown whether or not a file has been uploaded (no indicator), there's no remove action, and both "Edit" buttons are empty stubs (`onEditDmdDeviceIni`, `onEditVPinballXIni`).
- **L3** – Naming is backwards: `<file>.vr` holds the **desktop** file, while the table inis use `.ini.desktop` for the same role. Confusing when browsing folders and for support.
- **L4** – A toggle from the cabinet key doesn't reach the UI (stale toolbar state) and gives no on-cabinet feedback (overlay/notification). It also needs checking whether Popper picks up the changed launch script without a restart.
- **L5** – `CODE_VR_DISABLED` ("VR room setting found, but is disabled") runs regardless of `VRSettings`. For desktop/cabinet users a disabled VR room is the correct setup, so this is noise. Gate it on `VRSettings.enabled`.
- **L6** – Several VPX emulators often share one DMDDevice.ini/VPinballX.ini, but VR files are uploaded per emulator. The first emulator that has a file wins. The toggle also processes disabled/ignored emulators that the preferences combo hides.
- **L7** – `VRService.emulatorChanged` is dead code (body commented out), but the listener is still registered and re-registered around every `save()`.

## 3. Test coverage

- Good: `VRTableIniSwapperTest`, `VRServiceTableIniTest` (swap, restore, journal, refusals, launch/exit).
- Missing: `toggleEmulatorScripts` (backup/restore, H1 scenario), `enableVRFile`/`disableVRFile` (H4/H5), toggle while the feature is disabled (H2), rename/delete while swapped (M4).

## 4. Suggested order

1. H1 + H2 (server-owned `vrEnabled`, toggle off when the feature gets disabled, guard the script backup) – data loss.
2. H3 (one-liner) + H5.
3. H4: give the global files the swap-back semantics of `VRTableIniSwapper` (could reuse it with a journal), which also covers M3 recovery.
4. M4 guards in rename/delete/move/upload; M1 UI hint; decide M2/M5.
5. Tests for the above.
