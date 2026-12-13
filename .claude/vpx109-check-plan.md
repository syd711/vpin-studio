# VPX 10.9 settings & folders check (#1135) — plan

Status: implemented 2026-12-13 (uncommitted), app check on the cabinet open. Step 1 (the server reads `-PrefPath`/`-Ini`
and the `[Plugin.*]` folders): `VpxLaunchOptions`, `VpxPluginFolders`, `VpxSettingsService` in `server/vpx/`.

Implementation notes (deviations from the plan below):
- Server: `VpxSettingsCheckService` (sections A–C, `check(emulator, games)`, `getEmulatorFindings`), `VpxIni.locate` /
  `expected` / `existingInis`, `VpxLaunchOptions.inspect` (raw options + unresolved values), REST
  `GET /vpx/settingscheck/{emulatorId}` (one endpoint, the duration is logged: "VPX settings check of … finished in …ms").
  DTO `restclient/vpx/VpxSettingsCheck` (all types nested). `GameEmulatorValidationService` gets it `@Lazy` (cycle via
  `VPinMameService` → `EmulatorService`), only on Windows.
- Extra finding codes: `PLUGIN_FOLDER_MISSING` (AltSound/Serum/VNI/PUP folder set but missing), `SHARED_PUP_UNUSED`
  (table level: pack only in PinUPSystem/PUPVideos). Table findings require the PinMAME plugin to be on (otherwise
  VPinMAME reads its own altsound/altcolor).
- Folder rows are `sm-row`s (kind + set by + status pill, lookup order, fallback path, finding) instead of a 5-column grid.
- UI: `ComponentUpdateController#addSecondaryView` (Log | view pills in the panel header, the log comes back with a
  new action log), `VpxSettingsCheckController` + `vpx-settings-check.fxml`, summary in the left column built by
  `TabVpxController`. The check reloads on emulator change, refresh button and component refresh.
- New validation codes 7–10 (`CODE_VPX_*`), texts in `GameEmulatorValidationTexts`. i18n batch
  `.claude/i18n/batches/vpx_settings_check.py`. Wiki: System-Manager.md "VPX 10.9 Settings and Folders".

Goal: a **read-only** view that shows, for one VPX emulator, which `VPinballX.ini` VPX reads and where VPX looks for
each kind of file, and that warns where this differs from what Studio or the frontend expects. Nothing is written.
The write action ("Use a portable layout": write the ini entries and the `-PrefPath` launch line) comes later, see the end.

Background: vpinball/vpinball#4661 (jsm174 explains the custom layout), the vpinball sources (plugins/pinmame,
pup, altsound, serum, vni, dof; src/core/VPApp.cpp, AppCommands.cpp, Settings_properties.inl).

---

## 1. Placement

System Manager → **Visual Pinball** tab (`TabVpxController`, `components/tab-vpx.fxml`), for the emulator chosen in
the existing emulator combo (`VpxTarget`).

- **Left column** (`componentCustomValues`, 390px): a "SETTINGS" section (`sm-caption`) with a compact summary,
  as an `sm-inset` grid:
  - Settings file: path (shortened, full path in the tooltip) + where it came from (`sm-small`)
  - Status pill: "OK" / "N warnings" / "Not created yet"
  - `sm-button-small` "Show details" switches the right panel to the check
- **Right panel**: today it only holds the installer log. The panel header gets a view switch (two `sm-filter-pill`
  toggles, "Log" | "Settings & folders"). The log stays the default; the switch keeps its state per session. The new
  view is a `sm-transparent-scroll` with the three sections below. The header gets a refresh icon button
  (`sm-button, sm-button-icon`) and the "Open VPinballX.ini" action (the existing `openBtn` behavior).
- Shown for every VPX emulator. Emulators older than 10.8.1 only get section A plus the hint "VPX < 10.8.1 does not
  use plugins, PinMAME runs through VPinMAME."

Emulators tab (`components/emulators/EmulatorsController`): the cheap warnings (marked **[E]** in section 4) become
emulator validation codes, so they show up in the emulator list without opening the VPX tab.

## 2. What the view shows

### A. Settings file
| Row | Content |
|---|---|
| VPinballX.ini | path, exists / "created on the first start", "Open" + "Open folder" links |
| Source | `-Ini` option / `-PrefPath` option / AppData `<major.minor>` folder / next to the exe / legacy AppData |
| Launch line | the launch option as found in the launch script / PinballX parameters, or "none" |
| Ignored inis | other `VPinballX.ini` files VPX does **not** read (AppData 10.8, next to the exe, …), each with path + last change |

### B. Folders
One row per kind of file. Columns: **Kind** · **VPX looks in** (order, shortest form) · **Fallback folder**
(path + exists) · **Set by** · **Status**.

| Kind | Lookup order (VPX 10.9) | Fallback folder from |
|---|---|---|
| ROMs, NVRAM, cfg | `<table>/pinmame/` (if `pinmame/roms` exists) → PinMAMEPath → VPinMAME registry folders | `[Plugin.PinMAME] PinMAMEPath` or VPinMAME |
| AltSound | `<table>/altsound/<rom>` → `<table>/pinmame/altsound/<rom>` → Folder | `[Plugin.AltSound] Folder`, otherwise **none** |
| Serum | `<table>/serum/[<ns>/]<rom>` → `<table>/pinmame/altcolor/<rom>` → SerumPath | `[Plugin.Serum] SerumPath`, otherwise none |
| VNI / PAL | `<table>/vni/…` → `<table>/pinmame/altcolor/<rom>` → VniPath | `[Plugin.VNI] VniPath`, otherwise none |
| PUP packs | `<table>/pupvideos/<rom>` → `PUPFolder/pupvideos/<rom>` | `[Plugin.PUP] PUPFolder`, otherwise none |
| DOF config | DOFPath → preference folder | `[Plugin.DOF] DOFPath` (plugin off by default) |
| Tables (VPX frontend) | TableFolders | `[Frontend] TableFolders` vs. the frontend's games folder |

A disabled plugin shows "Plugin off" in the Status column (`sm-pill` muted) and no folder.

### C. Tables
Counts for the emulator's tables, from data Studio already has (game list + `FolderLookupService`), no file scans
in the UI thread:
- per-table layout (`pinmame/` next to the table) vs. shared folders
- tables whose files VPX will **not** find, per kind (the AltSound / Serum / VNI / PUP findings below), each count with
  an expandable list of the table names (`sm-section-header` chevron like the release notes toggle)

## 3. Server

- **DTO** (rest-client `restclient/vpx/`): `VpxSettingsCheck`
  - `emulatorId`, `vpxVersion`, `pluginsSupported` (≥ 10.8.1), `defaultsEnabled` (≥ 10.9)
  - `ini`: `path`, `exists`, `source` (enum `VpxIniSource`: INI_OPTION, PREF_PATH, APPDATA_VERSION, EXE_FOLDER,
    APPDATA_LEGACY), `launchOption` (raw text), `ignoredInis` (path + lastModified)
  - `folders`: list of `VpxFolderCheck` (`kind` enum, `pluginEnabled`, `folder`, `exists`, `setBy` (INI / VPINMAME /
    PREF_PATH / NONE), `status` (OK / INFO / WARN), `messageKey` + args)
  - `tables`: `perTable`, `shared`, list of `VpxTableFinding` (`code`, `gameIds`, `gameNames`)
  - `findings`: list of `VpxSettingsFinding` (`code`, `severity`, args) — the source of the summary pill and of the
    emulator validations
- **Service** `server/vpx/VpxSettingsCheckService` (uses `VpxSettingsService`, `FolderLookupService`,
  `VPinMameService`, `SystemService` for the Popper folder, `GameService` for the tables). `VpxSettingsService` needs
  two additions: the source of the found ini (`VpxIni.find` returns only the file → add a variant returning file +
  source) and the list of the other existing candidate inis.
- **REST** in `VPXResource`: `GET /api/v1/vpx/settingscheck/{emulatorId}` → `VpxSettingsCheck`. Client method in
  `VpxServiceClient`.
- The table part (section C) can take a few seconds on big installations: compute it with a parallel stream over the
  cached games, no extra file walks beyond `exists()` on the few folders per table. Measure on the testsystem; if it
  is slow, make the table part a second endpoint the UI loads after the rest.
- Cache: none beyond `VpxSettingsService`'s ini cache; the view is opened rarely and has a refresh button.

## 4. Findings

| Code | Severity | When | [E] |
|---|---|---|---|
| `INI_NOT_CREATED` | info | the ini does not exist yet | |
| `LAUNCH_OPTION_UNRESOLVED` | warn | `-PrefPath`/`-Ini` value with an unresolved `[…]`/`%…%` (see `VpxLaunchOptions` log) | E |
| `INI_IGNORED` | info | other inis exist that VPX does not read (typical after 10.8 → 10.9) | |
| `PINMAME_PATH_MISSING` | warn | PinMAMEPath set but the folder (or its `roms`) does not exist | E |
| `PINMAME_PLUGIN_OFF` | info | 10.9 with `[Plugin.PinMAME] Enable = 0`: VPinMAME runs instead | |
| `PUP_FOLDER_MISMATCH` | warn | PUPFolder set and not the Popper PinUPSystem folder | E |
| `PUP_FOLDER_UNSET` | warn | PUPFolder empty while PUP packs exist only in PinUPSystem/PUPVideos (10.9 then only reads `pupvideos` next to the table) | E |
| `SHARED_ALTSOUND_UNUSED` | warn | no AltSound Folder, tables without own altsound whose ROM has one in VPinMAME/altsound | |
| `SHARED_ALTCOLOR_UNUSED` | warn | same for Serum/VNI vs. VPinMAME/altcolor | |
| `TABLE_FOLDERS_MISMATCH` | info | TableFolders set and none of them contains the frontend's games folder | |
| `DOF_PATH_MISSING` | warn | DOF plugin on, DOFPath (or preference folder) without `directoutputconfig` | |

Only the [E] codes go into `GameEmulatorValidationService` (new `GameEmulatorValidationCode`s, help texts in the
validation help like the existing emulator codes); the rest need the table list and stay in the view.

Every warning text says what VPX does and what to change (ini key or launch line), e.g. "VPX 10.9 does not read
VPinMAME/altsound. Set `[Plugin.AltSound] Folder = C:\vPinball\VPinMAME\altsound` or move the folders next to the
tables." — text in the message bundles, paths as args.

## 5. UI details (follow UI-STYLEGUIDE.md "System Manager")

- New fxml `components/vpx-settings-check.fxml` + `VpxSettingsCheckController`, embedded in the right panel of the
  VPX tab (`ComponentUpdateController` gets a hook to add a second content view next to the log, or `TabVpxController`
  swaps the panel content itself — decide when reading `ComponentUpdateController`).
- Sections with `sm-caption` headings, rows as `sm-inset` grids, `sm-hint` keys / `sm-text` values, paths in `sm-text`
  with ellipsis + tooltip, status as `sm-pill` (ok/info/warn colors from the pill classes, no hard coded colors).
- "Open" / "Open folder" as `sm-link` (`SystemUtil.openFolder`, only when the Studio runs on the cabinet — check how
  `openBtn` handles remote clients).
- Loaded with `JFXFuture.supplyAsync` when the view is shown and when the emulator combo changes; a spinner row while
  loading.
- i18n: new keys `components.vpx.check.*` in all bundles (process in `.claude/i18n-progress.md`), "…" ellipsis, no
  HTML entities.

## 6. Tests

- `VpxSettingsCheckServiceTest`: temp folders for the AppData / pref / exe ini variants, plugin enable defaults per
  version, every finding code once, the PUP and AltSound cases with mocked games.
- `VpxIni` source variant: extend `VpxIniTest.findsIniOfLaunchOptions`.
- `GameEmulatorValidationService` [E] codes: extend its test.
- UI: no tests (memory: no UI retests), check in the app with the testsystem and a 10.9 emulator using `-PrefPath`.

## 7. Docs

- Wiki: new section "VPX 10.9 settings and folders" on the System Manager / Visual Pinball page
  (`C:\workspace\vpin-studio.wiki`), with the ini keys from jsm174's comment and a screenshot in `documentation/`.
- `RELEASE_NOTES.md`: entry for the check plus the step 1 changes (`-PrefPath`/`-Ini`, plugin folders).
- Reply on #1135 when released.

## 8. Order of work

1. `VpxSettingsService`: ini source + ignored inis (+ tests)
2. DTOs, `VpxSettingsCheckService` sections A + B, REST + client (+ tests)
3. UI: left summary + right view for A + B
4. Section C (tables) + the AltSound/Serum/PUP findings, measure the timing
5. [E] emulator validations
6. i18n, wiki, release notes, app check on the cabinet

## 9. Later / out of scope

- **"Use a portable layout" action**: shows the `[Plugin.*]` entries + the launch line with `-PrefPath`, writes them
  after confirmation (VPinballX.ini via `VpxIni`-style minimal edits + backup, launch script via the frontend
  connector). The "VPX 10.9" emulator template (`EmulatorFactory.VPX_109_LAUNCH_SCRIPT`) could offer `-PrefPath`.
- MCP tool `get_vpx_settings_check` (read-only group) returning the same DTO.
- Open from step 1: the global `VPXService.getVPXFile()` (no emulator) still only looks in AppData; Studio still
  treats VPinMAME altsound/altcolor as used by 10.9 legacy-layout tables (the check reports it, the lookup is unchanged
  until decided).
- Using `PUPFolder` / `DOFPath` / `TableFolders` in Studio's own lookups (PUP pack service, DOF service, table import).

## Open questions

- Right panel switch vs. a separate sub tab: depends on how `ComponentUpdateController` builds the right panel.
- Should `SHARED_ALTSOUND_UNUSED` / `SHARED_ALTCOLOR_UNUSED` also show in the table validations (per table)? Probably
  yes, as part of the later decision on the altsound/altcolor lookup.
