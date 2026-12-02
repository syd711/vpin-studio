# VPXZ Management: Functional Analysis (2026-11-29)

Scope: what the VPXZ feature does, not how it looks. Covers server `server/vpxz/*`, the REST client `restclient/vpxz/*`
(`VPXZServiceClient`, `VPXMobileClient`, `VpxzArchiveUtil`, DTOs), `VPXZSettings`, `GithubFileDownloader`, the UI
`ui/vpxz/*` (+ dialogs), `VPXZRepositoriesPreferencesController` and the hooks in `TableOverviewController` /
`TablesController` / `NavigationController`.

## 1. How it works

```
Table overview "VPXZ" btn ─► TablesVPXZDialog (source + optional standalone .vbs) ─POST /vpxz/create─►
   VPXZResource (new Thread) ─► VPXZService.createVpxz ─► JobService.offer(VPXZCreationJob)
       calculateTotalSize ─► zip4j into %TEMP%/<name>.vpxz*.bak ─► copy to <source>/<name>.vpxz.bak ─► rename
       content: rom (pinmame/roms), nvram (pinmame/nvram), cfg (pinmame/cfg), .pov, .res, .vbs, .ini, .vpx,
                standalone .vbs (renamed to <vpx base>.vbs), table-details.json, <base>.png (wheel, 300px), package-info.json

VPXZ tab ─GET /vpxz/{sourceId}─► VPXZSourceAdapterFolder (lists *.vpxz, reads 2 json entries from every zip, cached)
         ─ upload (multipart → <source>/<originalFilename>), download (stream), delete (TrashBin)
         ─ every 5 s: /vpxz/device/ping + /device/tables  (VPX standalone web server, default port 2112)
         ─ "Install": POST /device/install ─► server thread: folder?q= ─► chunked upload?offset= ─► extract?q= ─► refresh_tables
                       UI polls /device/progressinstall every 600 ms (0..100, -1 = done/failed/cancelled)
         ─ "Delete from device": match device table by name == vpxz base name ─► delete?q=<name>
Standalone scripts: GithubFileDownloader pulls jsm174/vpx-standalone-scripts master.zip, extracts all *.vbs flat into
                    resources/vpxscripts.
```

- **Sources**: DB table `VPXZSources`; `Folder` is the only working type. A "Default VPXZ Folder" (`resources/vpxz`) is
  created when the table is empty. `Http` adapter exists but returns no files (code commented out), its dialog and
  "add" action are disabled.
- **Settings** (`VPXZ_SETTINGS`): include flags rom/nvRam/res/vbs/pov/ini/vpx, `overwriteFile`, device host/port,
  `enabled`. Only `enabled`, host, port and `overwriteFile` have a UI; the include flags are only reachable via MCP.

## 2. Findings

Severity: **High** = loses data, breaks the feature or the server. **Medium** = wrong behaviour in realistic setups.
**Low** = edge cases, cleanup.

### High

| # | Where | Problem | Effect |
|---|-------|---------|--------|
| H1 | `VPXZCreationJob.java:131-187` | Cancel only stops adding files. The code then still copies the partial temp zip to `.bak`, **deletes the existing target** (`overwriteFile` is on by default), renames the `.bak` and finally deletes the target because `cancelled`. | Cancelling a re-export of a table **destroys the existing, good .vpxz**. Same root cause: when `copyFile` fails (disk full is realistic for 300 MB+ files) the IOException is only logged, the existing target is deleted and the rename fails. Fix: `return` right after the zip phase when cancelled; abort before touching `target` when the copy failed; only delete the old file after the new one is in place (`Files.move(…, REPLACE_EXISTING)`). |
| H2 | `VPXZCreationJob.java:117-121` | `IOException` from `ZipUtil.zipFileUnencrypted` is caught inside the lambda and only logged. | A file that can't be read/added (locked .vpx, `.nv` held by VPinMAME, AV scanner) produces an **incomplete .vpxz that is reported as success** and, with overwrite, replaces the good one. The package-info even lists the missing file. Propagate the error (unchecked wrapper) and fail the job. |
| H3 | `VPXZFileService.java:112` | `folderLookupService.getNvRamFile(game)` returns `null` when the game has no emulator or the emulator has no MAME directory; the code calls `nvRamFile.exists()` without null check (the ROM branch has one). | NPE → the whole export fails ("create failed"). Plausible on setups without a configured MAME dir (Standalone / Linux / non-VPinMAME installs). Combined with M6 the temp file is leaked. |
| H4 | `VPXZSourceAdapterHttpServer.disableSslVerification` (constructor) | Creating an `Http` adapter installs a trust-all `SSLSocketFactory` + host verifier **JVM-wide** and overwrites `javax.net.ssl.trustStore*` system properties. The adapter is created at startup for every `Http` row in `VPXZSources`. | One legacy/MCP/REST-created Http row disables certificate validation for every HTTPS call of the server (GitHub updates, Mania, Discord, VPS …). The adapter itself is non-functional (always empty list). Recommendation: delete the Http type (adapter, dialog, `onHttpAdd`) or at least make the trust manager per connection. |

### Medium

| # | Where | Problem | Effect |
|---|-------|---------|--------|
| M1 | `VPXZService.install` + `VPXZInstallationProgressModel` | Install is not a job. One global `progress` field: `0..100` while uploading, `-1` for finished **and** failed **and** cancelled. `install()` always returns `null`. | The UI can't tell success from failure: a WiFi drop, an HTTP error of the device or a failed extract all end with the dialog closing silently. Two installs (two clients, or a second click) overwrite each other's progress. Return a status object (state + message) or run it as a `JobDescriptor`. |
| M2 | `VPXZService.cancelInstall` | Only sets `progress = -1`; the upload thread keeps running (a new `VPXMobileClient` per call, `cancelUpload()` is never reachable). | "Cancel" closes the dialog but the upload, extract and `refresh_tables` continue — the table appears on the device anyway. Keep the running client and call `cancelUpload()`, skip extract when cancelled. |
| M3 | `VPXMobileClient` ctor (`initRestClientWithTimeoutMs(2000)`) used for `extract` | `extract?q=` uses the same 2 s timeout as ping. Extracting a several-hundred-MB zip on a phone takes longer. The timeout exception is swallowed (`LOG.warn("File extracted…")`) and `refresh_tables` is sent immediately. | Plausible: the table list is refreshed before the extraction finished → the new table is missing on the device until the next manual refresh, and Studio shows it as "not installed". Use a long timeout for `extract` (and `uploadFile` already has its own). |
| M4 | Device matching: `VPXZController.isInstalled` / `onVpxzDeviceDelete`, `VPXZService.deleteFromDevice` | The device folder is the vpxz base name, but "installed" compares the device `Table.name` (derived from the **.vpx** name) to the vpxz base name, and delete sends `delete?q=<Table.name>`. | Whenever the names differ — `overwriteFile=false` creates `foo (1).vpxz`, or a user uploads/renames a vpxz — the table never shows as installed, "delete from device" says "no installation found", or deletes the wrong/no folder. Match on `Table.path`'s parent folder instead. |
| M5 | `VPXMobileClient.createFolder/extract/deleteTable` | Query values are concatenated **unencoded** (`"folder?q=" + name`), whereas `uploadFile` URL-encodes (`URLEncoder` → `+` for space). RestTemplate template-expands the string: `&`, `#`, `+` break the query, `{…}` throws. | Table names with `&` (e.g. "Rock & Roll…") create/extract/delete a truncated path while the upload goes into the correctly named folder. Encode consistently (`UriComponentsBuilder` / `%20`). |
| M6 | `VPXZCreationJob.create` | The `%TEMP%` file is created before packing but deleted only in the copy `finally`. Any exception thrown while packing (H3, wheel errors other than in `zipWheel`, …) skips it; no `deleteOnExit`. | Hundreds of MB leaked in `%TEMP%` per failed export. Wrap in try/finally. Also: packing in `%TEMP%` and then *copying* doubles the I/O — write directly to `<target>.bak` in the target folder and rename. |
| M7 | `VPXZCreationJob.java:107-111`, `VPXZFileService.calculateTotalSize` | Progress = `tempFile.length() * 100 / total / 100` in `long` arithmetic → always `0`. `total` additionally sums media of all screens, the PUP pack folder, music folder, directb2s and DMD package — none of which go into a vpxz. | The progress bar sits at 0 % until it jumps to done; the "calculating" step walks entire PUP pack folders (GBs, thousands of files) for nothing. Sum only the files that are packed, use `double`. |
| M8 | `VPXZResource.createVPXZ` (new Thread) + `VPXZCreationJob.resolveLocale` | The job is constructed on the "VPXZ Runner" thread, not the request thread (the comment in the job assumes the opposite). `RequestContextHolder` is empty there. | Job title and status texts are always English. Drop the extra thread (it only offers one job) or resolve the locale in the resource and pass it down. |
| M9 | `VPXZResource.uploadArchive` | `new File(location, file.getOriginalFilename())`: no sanitising, no extension check, silent overwrite, no validation of the zip. | Path traversal via the filename (`..\..\x`). A file without `table-details.json` is "uploaded successfully" but never listed (the adapter skips it silently). Use `FilenameUtils.getName`, require `.vpxz`, validate the manifest and report. |
| M10 | `VPXZCreationJob.java:85-88` | If the source folder doesn't exist, the export silently goes to `resources/vpxz`. The default source can be deleted from the preferences as long as another one exists. | The new file lands in a folder that may not be a listed source → the export "succeeds" and is invisible. Fail with an error, or create the folder. |
| M11 | `VPXZSourceAdapterFolder` | `getVPXZDescriptors()` is `synchronized` and returns the live `cache` list; `invalidate()` is not synchronized and clears it. `VPXZService.vpxMobileSourcesCache` is a plain `LinkedHashMap` mutated by REST threads. `cache.isEmpty()` doubles as "not loaded". | `ConcurrentModificationException` / missing rows when a listing and an invalidate overlap (invalidate is triggered after every download, every export and every delete). Folders without valid vpxz files are re-scanned on each call. Return a copy, use a `loaded` flag, `ConcurrentHashMap`. |
| M12 | Rescan cost: `VPXZResource.downloadVPXZFile` → `invalidateCache()`, `VPXZController.jobFinished` → `onReload()` (invalidate=true) | Each download and each finished export invalidates **all** sources; the next listing opens every `.vpxz` twice (two `extractFile` to temp files). | With 100+ vpxz files every download/export costs seconds of zip I/O. Only add/remove the affected descriptor; no invalidate after a download at all. |
| M13 | `VPXZController.refreshConnection` | `client.getVpxzService().getTables()` runs inside `thenAcceptLater` (FX thread) every 5 s. On disconnect `installedTables` is not reset. | The UI can freeze up to the 2 s device timeout every 5 s while the device is slow. Stale "installed" ticks after the phone went offline. Fetch tables in the async part; clear on `null`. |
| M14 | `TableOverviewController.java:2317` | `vpxzBtn.setVisible(vpxEmulator)` ignores `vpxzSettings.isEnabled()` and `Features.VPXZ_ENABLED` (lines 2080/2383 check it). | Switching the emulator combo shows the VPXZ button although the feature is disabled. |
| M15 | Package content (`VPXZFileService.createVpxz`) | Not packaged: directb2s, altcolor/Serum (`pinmame/altcolor`), altsound, music folder, PUP-independent `.ini` of VPinMAME (`pinmame/ini`). VPX standalone supports B2S, Serum and music. | Tables relying on these play without backglass/colour DMD/music on the device. Product decision; at least B2S and altcolor are cheap to add (with include flags). |
| M16 | `GithubFileDownloader.downloadVbsFiles` | Every `*.vbs` of the repo is flattened into one folder; the repo is organised one folder per table version. Same file names overwrite each other silently, old scripts are never removed, the Javadoc's "numeric prefix stripping" isn't implemented. | The user picks a script by bare file name, possibly the wrong table version (a mismatched standalone script breaks the table). Keep the folder structure (show "folder / file"); consider auto-suggesting the script by table name/hash. |

### Low

- **L1** `VPXZInstallationProgressModel.waitForInstallation`: recursive polling (one stack frame per 600 ms), ends on `progress == 1` (= 1 %, not "done"), sets the bar to `-0.01` at the end, and loops forever when the server never started an upload (vpxz file missing → `install()` returns without a thread, progress stays 0). Use a loop with a timeout and an explicit state.
- **L2** `VPXZService.install`: `createFolder` is called before checking that the file exists; "upload finished" is logged at ERROR; progress is logged at INFO per 512 KB chunk in two places (≈2000 lines per 500 MB). `progress` is not `volatile`.
- **L3** `VPXZService.getVPXZDescriptorForGame` compares `manifest.gameName` with `game.gameDisplayName`; NPE when the game doesn't exist. The endpoint `/vpxz/game/{id}` has no caller in the UI (and `VPXZServiceClient.getVPXZ()` with its cache is unused).
- **L4** `VPXZService.deleteVPXZ` / `downloadVPXZFile`: unknown source id or filename → NPE → HTTP 500 instead of `false`/404. Download sets neither `Content-Length` nor `Content-Disposition`.
- **L5** `VPXZSourceAdapterFolder.delete`: if the TrashBin move fails but `delete()` succeeds, the descriptor stays in the cache (hidden by the UI's invalidate).
- **L6** Source `enabled` flag is mostly cosmetic: the VPXZ tab lists files of a disabled source (`getVPXZDescriptors(sourceId)` doesn't check it), the export dialog offers disabled (and Http) sources.
- **L7** `VPXZSettings` include flags (rom, nvRam, res, vbs, pov, ini) have no UI; `vpx` is never read (the .vpx is always included). `nvRam` defaults to `true`, so the cabinet's highscores/settings go to the device — fine, but should be visible.
- **L8** `TablesVPXZDialogController`: the overwrite checkbox writes the global setting immediately, also when the dialog is cancelled; only one table at a time (the resource comment talks about "hundreds of jobs"); `createVpxzFile` result ignored (an invalid game or a missing source is only logged on the server, the user sees nothing).
- **L9** `VPXZUploadController.setFile(file)` fills the text field but not `selection` → the upload button is enabled and does nothing (no caller today). File names are joined without a separator.
- **L10** `VPXZController.onFolder` opens the `.vpxz` file itself with the associated application (not the folder) and uses the combo's source instead of the descriptor's.
- **L11** `VPXZCreationJob`: the `VPXZDescriptor` it builds is never used (`setSize(target.length())` is read before the file exists); `VPXZFileService.createVpxz` re-reads `VPXZSettings` instead of the snapshot passed to the job; zip4j `ZipFile` is never closed.
- **L12** `VPXMobileClient.post(…, String.class, String.class)` sends the `Class` object as JSON body; harmless, but `null` is meant. `uploadCancelled` not `volatile`.
- **L13** Dead code: `StudioVPXZDescriptor`, `VPXZMameData`, `VPXZPackageInfo.thumbnail` (no accessor), `VPXZSourceAdapter.export`, `VPXZSourceImpl` (only `FOLDER` is used), `VPXZSourceHttpDialogController` (never opened), the commented double-click restore.
- **L14** `getVPXZDescriptors()` sort comparator falls back to `tableDetails.gameDisplayName` without null checks.
- **L15** Search in the VPXZ tab only matches the file name, not the table display name from the manifest.

## 3. Suggested order

1. H1, H2, M6 (data safety of the export) – one rewrite of the tail of `VPXZCreationJob.create`.
2. H3, M7, M8 (export correctness/progress/i18n).
3. M1–M5 (device install/delete: status object, real cancel, long extract timeout, path-based matching, encoding).
4. H4 + L13: remove the Http source type.
5. M9–M14, then the Low items.

## 4. Status (2026-11-29)

All findings fixed except where noted:

- H1/H2/M6/M10: `VPXZCreationJob` packs into `<target>.tmp` in the target folder, fails on unreadable files, keeps the
  existing file on cancel/error, moves with `REPLACE_EXISTING`, errors when the folder is missing.
- H3/M7/L11: `VPXZFileService.collectEntries` (null-safe lookups, settings snapshot) is the single source for packing and
  progress (input bytes of packed files). Standalone script replaces the table's `.vbs` (was a duplicate zip entry).
- H4/L13: Http type, adapter, dialog, dead DTOs removed; existing Http rows are deleted at startup.
- M1/M2/M3/L1/L2: install status object (`VPXZInstallStatus`, `/device/installstatus`), one install at a time, real
  cancel of the upload, 30 min extract timeout, UI shows failures. `VPXMobileClient` uses HttpURLConnection directly.
- M4/M5: "installed" and delete match the device folder (`Tables.findByVpxzFilename`, `Table.getDeletePath`); all query
  values encoded the same way (%20, `/` kept).
- M8/M9/M11/M12/M13/M14, L3–L10, L14, L15 as suggested. Upload validates the manifest and deletes invalid files.
- M15: backglass (`<table>.directb2s`) and colorization (`pinmame/altcolor/<rom>/`) added with include flags; music and
  altsound are still not packaged. Include flags now have a UI (preferences, "Package Content").
- M16: scripts keep the repository folders, stale ones are removed; the export dialog preselects a script only on an
  exact `<table>.vbs` name match.
