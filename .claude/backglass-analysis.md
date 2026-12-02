# Backglass Management – Functional Analysis (2026-11-29)

> **Status 2026-11-29: all findings below are fixed** (server, REST client, UI). New tests:
> `B2STableSettingsTest` (Animations kept, invalid value tolerated), `BackglassServiceTest` (set-as-default data,
> rename re-key + conflict), `BackglassImageSizeTest`, `BackglassNamingHelperGameFilesTest`.
> Decisions made while fixing:
> - Rename moves `<name>.res` only when no table of the former name exists. Frames are not renamed because
>   `.res` files reference them by absolute path.
> - `/frame/{emuId}/{file}` now serves existing image files only.
> - The version suffix accepts ` (1)`…` (999)`, a 4-digit year stays part of the name.
> - In standalone mode, saving B2S table settings creates the table `.ini` when it is missing.
> - The res generator keeps the table's own DMD position and only falls back to the global ScreenRes DMD.

Scope: what the code does, not the layout. Covers server `server/directb2s/*`, `BackglassNamingHelper`,
the upload, rename and delete paths in `games/*`, the REST client `BackglassServiceClient`, and the UI in
`ui/backglassmanager/**`.

## How it works

| Area | Mechanism |
|------|-----------|
| Inventory | `BackglassService.reloadDirectB2SAndVersions()` walks every enabled VPX games folder (recursive) and every Zen DOFLinx backglass folder. It groups files by `emulatorId@baseUniqueFile` into `DirectB2S` (versions = `X.directb2s`, `X.B2SPro`, `X (n).*`). It runs once at startup and again on every `clearCache()`. |
| Active version | A *main* file (no ` (n)` suffix) means the backglass is enabled. When both main types exist, `.B2SPro` wins (`DirectB2S.addVersion`, `BackglassFileType` order). Disabling renames the main files to unique ` (n)` names; "set as default" swaps through a `.tmp` file. |
| Game link | `addGameInfo`: VPX matches `<base>.<gameExt>` by file name, Zen matches by display name. `Game.getDirectB2SFile()` resolves the other way round (`BackglassNamingHelper`): table name first, then the folder name (VPX 10.8.1), Zen through JSON mappings. |
| Data | `DirectB2SDataExtractor` (SAX) reads the meta data plus base64 images. `cacheDirectB2SData` is unbounded and keyed by path; the images cache keeps the last 2 files, keyed by path, size and mtime. |
| Detail and validation | `/detail` → `getBackglassDetail` → `BackglassValidationService` (NO_GAME, NOT_RUN_AS_EXE, NO_FULLDMD, WRONG_FULLDMD_RATIO), always `findFirst=true`. |
| B2S settings | `B2STableSettings.xml` (DOM parse, full rewrite under a static lock) on Windows, `VPinballX.ini [Standalone]` in standalone mode. The server settings also write the registry key `B2STableSettingsExtendedPath`. |
| ScreenRes | Lookup order `<table>.res` → `ScreenRes.txt` next to the table → `<table>/ScreenRes.txt` → B2S server folder → first VPX tables folder. The editor rewrites the file line by line. There is also a bulk scaler, frame generation and frame upload into `_Frames`. |
| Edits inside the file | `DirectB2SDataUpdater` (SAX filter → tmp → delete + rename): DMD image set/remove, score display toggle. |
| UI | The list loads `GET /directb2s`, then **every** row loads `/detail` in the background (10 threads) for the status pills. The sidebar loads the data and table settings for the selection and saves each control change straight away. |

---

## Findings

Severity: **H** = data loss or a broken main feature, **M** = wrong behaviour in common setups, **L** = edge case, cleanup.

### H1 – Saving any table setting deletes the ROM's `<Animations>` node
`B2STableSettingsSerializer.java:33,304` – `"Animations"` is in `tableEntries` and its getter returns `""`.
`appendChild` removes every node whose new value is empty, so each save from the sidebar (any checkbox or
spinner) drops the animation on/off settings the user made in the B2S Server settings dialog for that ROM.
**Fix:** remove `"Animations"` from `tableEntries` (Studio never edits it).

### H2 – "Set as default" leaves stale data cached for the main file
`BackglassService.setAsDefault` (l.835-866): in the swap branch only the *version* path and the `.tmp`
path are evicted from `cacheDirectB2SData`. The main path now holds different content but still serves
the old `DirectB2SData` (DMD present?, dimensions, scores, grill, name). The UI reloads `/detail` for
`version(0)` (the main path) right away and shows the old backglass's properties until "Reload".
**Fix:** `cacheRemove(emulatorId, mainFile)` after the swap. Better: key `cacheDirectB2SData` by path, size
and mtime, like the images cache, which also covers H4.

### H3 – A failed swap in "set as default" can strand a version as `*.tmp`
Same method: if `b2sFile.renameTo(tempFile)` succeeds and `mainFile.renameTo(b2sFile)` then fails (file
locked by a running B2S server, a common case on cabinets), `b2sFile` still points at the original name.
`b2sFile.renameTo(mainFile)` then fails and the method throws. The version stays as `X (2).directb2s.tmp`,
which the scanner ignores, so it disappears from the UI.
**Fix:** roll back `tempFile → b2sFile` in the error branch, or use `Files.move` with explicit rollback.

### H4 – An external replace or a VPS/table upload never invalidates the data cache for that path
`cacheDirectB2SData` is keyed by path only. `/directb2s/upload` calls `clearCache()`, but these do not:
table uploads with a bundled backglass (`UniversalUploadService.processGameAssets`), restores, game
copy/move (`GameMoveCopyService`, `GameMediaService.clone`), and files replaced in Explorer. Afterwards the
manager and validation show the old file's DMD, scores and full-DMD state.
**Fix:** as in H2, put size and mtime in the key.

### H5 – Rename does not re-key the version cache; a second rename silently does nothing
`BackglassService.rename` (l.782-815) changes the cached `DirectB2S` in place but leaves it under the
**old** key `emuId@oldBase`. Results:
- `getCacheDirectB2SAndVersions(game)` (used by `GameCachingService` for `directB2SVersions`) misses the new name.
- Renaming the same row again looks up `emuId@newBase`, gets `null`, and the UI shows nothing (`b2s == null` branch).
- `getBackglasses()` still returns it, so the list looks correct until the next scan.

Also: no collision check. If the target base name already exists, `renameTo` fails for those files, but
`clearVersions()` already ran, so those versions vanish from the model. Two groups can also merge.
Associated `.res` files and `_Frames/<name> *.png` are not renamed, so the table loses its screen setup.
The game link is recomputed for the new name, but the *old* game is never notified (the resource and the
UI notify `directb2s.getGameId()`, which is now `-1`).
**Fix:** remove the old key, put the new one, check for conflicts before touching files, move the `.res`
and frames, notify both game ids.

### H6 – Rename, activate/deactivate, delete version and ScreenRes are broken for Zen emulators
For Zen, `getBackglassDirectory()` is the DOFLinx folder, but these use `emulator.getGamesDirectory()`:
`rename` (l.800), `duplicate`, `setAsDefault` (l.837), `disable` (l.871), `deleteVersion` (l.923),
`getScreenRes(int,…)` (l.954), `saveScreenRes` (l.1183), `setScreenResFrame`, `getPreviewBackgroundImage`
(frame), and the UI `onOpen`. Scanning, `getB2sFile` and `deleteBackglass` use the right folder, so the
rows show up but every file operation fails with "Cannot rename/delete" (or a RuntimeException for disable).
**Fix:** go through one `resolveBackglassFile(emuId, name)` (= `getB2sFile`) everywhere.

### M1 – Endpoints keyed by game id break for tables in subfolders (VPX 10.8.1 layout)
`BackglassNamingHelper.getBackglassFileName(game)` returns a bare name. These callers resolve it against
the games folder root without the table's subfolder:
- `GET /directb2s/background/{gameId}` and `/dmdimage/{gameId}` (`DirectB2SResource.java:145,164`) return 404
- `grabFrontendFullDMDMedia` → `setDmdImage(...)` silently returns false
- `getScreenRes(Game)` and `upddateScoresDisplayState` pass `game.getDirectB2SFile()` correctly but report the bare name

`getDirectB2SData(Game)` already fixes this through `getRelativeBackglassFileName`. Use that helper in the
places above.

### M2 – Backglasses named after the folder (VPX 10.8.1 fallback) show as "no game"
`Game` resolves `Folder/Folder.directb2s` for `Folder/table.vpx`, but the manager links in the opposite
direction by file name (`addGameInfo`: `Folder/Folder.vpx`), and `BackglassValidationService` checks the
same name. The row therefore gets `gameId=-1` and `CODE_NO_GAME`. It shows up under "missing table" and
invites deletion, even though the backglass is in use. `GameService.getGameByDirectB2S` fails the same way,
so DMD, frame and res actions lose their game too.
**Fix:** if no table with that name exists, try the single `.vpx` in the folder (mirror `getBackglassFileName`).

### M3 – Game cache is not invalidated after activate, deactivate or delete of a version
`GameCachingService` (case DIRECTB2S, ~l.689) matches `FilenameUtils.getBaseName(asset)` against the table
base name. The resource sends the *version* file name (`X (2).directb2s`), and `X (2)` ≠ `X`, so the cached
`Game.directB2SVersions` (and anything derived from it in the Tables view) stays stale. The folder-named
case from M2 misses as well.
**Fix:** compare `FileUtils.baseUniqueFile(asset)`, or have the resource call `gameCachingService.invalidate`
in all branches, as it already does for `delete`.

### M4 – Opening the manager parses every backglass in full, 10 at a time
`BackglassManagerController.doReload` → `models.forEach(DirectB2SModel::isLoaded)` → one `/detail` per row
on a 10-thread pool. Each detail does a full SAX parse, holds the 30 MB+ base64 strings, decodes the
background **twice** (base64 validation in the extractor, then `extractBackgroundData`) and decodes the
whole image with `ImageIO.read` just to get width and height. With 10 in parallel that is several hundred
MB of heap on the server per wave. All of it is thrown away because the images cache holds 2 entries.
"Reload" (`clearCache`) repeats everything.
**Fix:** read the dimensions from the image header (`ImageReader.getWidth(0)` on an `ImageInputStream`),
skip the extra base64 validation, and only keep the images when a preview is requested. Optionally persist
`DirectB2SData` keyed by mtime.

### M5 – `getBackglassServerFolder()` may walk the whole VPX install tree on every call
If the registry gives no B2S folder, each call does a `Files.walk` over every VPX installation folder.
It is called from `getB2STableSettingsXml()` (every table-settings save), `readScreenRes` (every
`/detail`, M4 × N) and `saveScreenRes`. If nothing is found, `getB2STableSettingsXml` creates
`C:/B2SServer/B2STableSettings.xml`, or throws a RuntimeException from `afterPropertiesSet`, which stops
the server from starting when it cannot create that folder.
**Fix:** cache the resolved folder, recompute it in `clearCache`, and never throw at startup.

### M6 – Crash on short or malformed `.res` files
`getScreenRes(File,…)` (l.982-997) reads `lines.get(0..10)` without a size check. A truncated or hand-edited
`.res` throws `IndexOutOfBoundsException`, which fails `/detail` for that row (status never resolves) and the
res editor.

### M7 – The ScreenRes writer drops the frame when the file has comment lines
`saveScreenRes` pads `lines` to 17 entries **including comments**, but `currentLine` counts only value
lines. With, for example, 5 comment lines and 12 value lines nothing is padded, the loop stops at value
index 11, and background X/Y/W/H plus the frame path are never written. The final
`currentLine == 16` fallback does not trigger either. The editor reports success, but the frame is gone.
**Fix:** pad until the *value* count is ≥ 17.

### M8 – ScreenRes save can overwrite the global `ScreenRes.txt`
`saveScreenRes` (l.1192) treats the template as table-specific when its path *contains* the table base name
(`Strings.CI.contains(templateName, baseName)`). A short table name that appears in the folder path
(e.g. table "Pinball", "Tables" or "Visual" with `C:\Visual Pinball\Tables\ScreenRes.txt`) makes it delete
and rewrite the **global** file with this table's values. There is no backup and the write is not atomic.
**Fix:** decide by the lookup step that matched (return it from `readScreenRes`), and write via temp file + move.

### M9 – A new table entry copies server values instead of "standard"
`getTableSettings` creates `new DirectB2STableSettings(serverSettings)` for ROMs without an entry, which copies
the server's `hideGrill`/`hideDMD` (0/1) and the other values. On the first sidebar save these are written
explicitly into the table entry, so the table no longer follows later global changes (2 = standard is lost).
Start from `new DirectB2STableSettings()` instead.

### M10 – One bad value in `B2STableSettings.xml` hides the settings of all later ROMs
`B2STableSettingsParser.setTableValue` calls `Integer.parseInt` without guards. One empty or invalid element
(`<HideGrill/>`) aborts `parseSettingsXml`, so the cache keeps only the ROMs parsed before it. Every later
ROM shows defaults in the sidebar and is then pinned to those defaults on the next save (M9).
**Fix:** a per-value try/catch, like `StartAsEXE` already has.

### M11 – Table settings not found or deleted through the ROM alias
`getTableSettings` prefers `romAlias`, but `deleteB2STableSettings` only uses `rom`. Deleting a table with an
alias leaves its entry behind. In standalone mode `saveTableSettings` silently does nothing when the table
`.ini` does not exist, yet returns success.

### M12 – Sidebar robustness
`BackglassManagerSidebarController`:
- `refreshTableSettings`: `.findFirst().get()` on `START_AS_EXE` and `GLOWINGS`. An unexpected XML value
  throws inside `thenAcceptLater`, after `refreshingCounter++`, so the counter stays > 0 and the
  version-combo listener ignores changes until the next selection.
- Version combo listener (l.609) and `onBackglassDelete`, `onBackglassReload`, `onRename` make synchronous REST
  calls on the FX thread. `getDirectB2SData` is a full parse, so the UI freezes on large `.B2SPro` files.
- `onBackglassReload`: NPE when nothing is selected or the server returns `null` (file gone).
- `setData` async callback: NPE when `getSelectedVersion()` became null, or when `data` is null.
- Debounced spinner saves (100 ms) run `modifications.run()` against whatever `this.tableSettings` and
  `game` are at fire time. A quick change followed by selecting another row applies the spinner value to the
  *new* table, or NPEs while its settings are loading.

### M13 – Validation uses `findFirst`, so secondary states are hidden
`getBackglassDetail` calls `validate(..., true)`. When NO_GAME or NOT_RUN_AS_EXE fails first,
WRONG_FULLDMD_RATIO is never computed, so the Full-DMD column (`hasWrongFullDMDRatioError`) shows a
warning instead of an error and the "not full DMD ratio" information is incomplete. Use `false` for the
detail (the status only needs `getFirst()`).

### L – Smaller items
- **Arbitrary file read:** `GET /directb2s/frame/{emuId}/{filename}` serves `new File(filename)` for any
  absolute path. That matches the unauthenticated-LAN trust model of the API, but it is an easy fix: only allow
  files referenced by the table's `.res` or located in `_Frames`. `generateFrame(USE_FRAME)` NPEs when no
  screenres or frame exists.
- **XML hardening:** `DirectB2SDataExtractor` and `DirectB2SDataUpdater` use default SAX factories (external
  entities on) on files downloaded from the internet. Set `FEATURE_SECURE_PROCESSING` and disallow DOCTYPE,
  as `B2STableSettingsParser` already does.
- **Updater safety and encoding:** `updateBackglass` (backupOrigin=false everywhere) deletes the original
  before the rename, so if the rename fails the backglass exists only as `.tmp`. Use
  `Files.move(REPLACE_EXISTING)`. It reads through `FileReader`, which ignores the declared XML encoding,
  so non-UTF-8 files with non-ASCII author or name text get mangled. Pass an `InputStream`.
- **Extractor aborts the parse:** `DualBackglass` → unguarded `parseInt`; `Name`/`Author`/`Artwork` → `.trim()`
  on a missing attribute. Either aborts the whole parse, so the images end up "not available".
  `BackglassOffImage`-only files are reported without a background.
- **Extractor path heuristic:** `getRelativeDirectb2sFileName` looks for the literal, case-sensitive `/Tables/`
  segment instead of the emulator's games folder.
- **Zen mapping:** `findBackglassName` uses `displayName.contains(gameDisplayName)`, so a short or empty
  display name matches the wrong backglass (an empty one matches the first mapping).
- **Leftover versions:** game delete and game rename only handle the main file and its sibling type. Versions
  `X (n).*` stay behind as orphans and show up in the manager as "no game".
- **Version suffix limit:** `filePattern` only matches ` (1)`…` (99)`. `uniqueFile` can create ` (100)`,
  which then counts as its own backglass.
- **Pointless re-scans:** `/directb2s/upload` runs a full `clearCache()` re-scan per upload (bulk VPS imports
  scan N times). A targeted `reloadDirectB2SAndVersions(emu, name)` is enough.
- **UI selection:** `BackglassManagerController.selectGame` matches with `startsWith(fileName, gameBaseName)`.
  It picks the wrong row for prefix names ("Jaws" → "Jaws 2…") and never matches subfolder tables. Match by
  `model.getGameId()` instead.
- **Res generator:** `onGenerateClick` NPEs when `getGlobalScreenRes()` is null or `backglassImg` has not
  loaded yet. Each generate starts from the global ScreenRes, so a per-table DMD position set with the
  DMD-position tool is reset.
- **Disabled backglasses:** `getDirectB2SData(Game)` falls back to an arbitrary `version(0)` (directory
  order), and bulk image import then pulls images from that version.
- **Dead code and log noise:** `DirectB2sScreenRes.global` is computed wrongly (it compares the name *with*
  extension) and is never read. `generateAndSaveFrame` logs a WARN for every normal non-centered save.
  The rename error uses the "failed to duplicate" message.

---

## Suggested order
1. H1, H3: data loss, one-line fixes.
2. H2, H4: cache key with size and mtime for `cacheDirectB2SData`.
3. H5, H6, M1, M2: route all file operations through one resolver that knows backglass folder + subfolder.
4. M7, M8, M6: ScreenRes writer.
5. M4, M5: performance of opening the manager.
6. The rest.
