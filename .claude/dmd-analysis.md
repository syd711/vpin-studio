# server/dmd – Functional Analysis (2026-12-04)

Scope: `vpin-studio-server/.../server/dmd` (8 classes, 1850 lines) plus its callers. Branch `main`.

**[R]** = reproduced by running the package's classes with mocked dependencies and temporary ini files.
**[C]** = found by reading the code, not executed.

## Fix status (2026-12-04)

All findings are fixed. The text below describes the state before the fixes.

| # | Fix |
|---|---|
| H1, H2, H4, M1, L2-L4, L6, L11, L12 | new `DmdDeviceIni`: line based, always read from disk, only changed lines are written (temp file + move). No cache, no `INIConfiguration` |
| H3 | no backup data without an own position; empty sizes are skipped on restore and ignored when reading |
| H4 (UI) | `DMDPreferencesController`: showing the values no longer saves them |
| M2, L10 | `DMDInstallationUtil` removed, all formats use `PackageUtil`; errors reach the upload dialog. `ZipUtil`/`RarUtil`/`VpaArchiveUtil` refuse entries outside of the target folder, zip/rar release the archive after errors |
| M3, L9 | cast to double, null check |
| M4 | one section per table: the store name (also for the registry position and the entry deletion) |
| M5 | "Save globally" removes the position of the table |
| M6 | AlphaNumericDMD only with backglass scores |
| M7, L7, L8 | failed saves return an error, VPinMAME options are changed after the ini was written; unknown games: 404 |
| M8 | hidden scores are shown again for every other DMD type |
| M9 | `DMDDEVICE_CONFIG` is used everywhere, entries are deleted in the ini of the emulator. The editor of the table sidebar opens the ini of the emulator, the Freezy summary lists every ini; the edit buttons of the component tabs open the one of the shared VPinMAME folder |
| L1 | plugins are listed |
| L5 | default false, like dmdext |
| L13 | debug code and the `dmd/clearcache` endpoint with its callers removed |

Checked in the dmdext source (`Configuration.cs`, `DmdDevice.cs`): section names match exactly, the position of the table in the ini wins over
the registry, the registry key is the store name, `virtualdmd` and `alphanumeric` are enabled by default.

Tests: `DmdDeviceIniTest` (new), `DMDPositionServiceTest` (rewritten), `DMDServiceTest` (install). Full server suite: only
`GameServiceTest.testGames` fails, also without these changes.

## 1. How it works

| Class | Purpose |
|---|---|
| `DMDDeviceIniService` | reads/writes `DmdDevice.ini` (Commons Configuration `INIConfiguration`), cached per emulator id |
| `DMDPositionService` | DMD position dialog: load, switch type, auto position, save (ini, registry, backglass scores) |
| `DMDPositionDetector` | BoofCV detection of the DMD frame in the backglass image |
| `DMDService` / `DMDInstallationUtil` | FlexDMD/UltraDMD package folders: list, delete, install |
| `FreezySummarizer` | component summary of `DmdDevice.ini` |

The cache is only re-read by `getDmdDeviceIni()`. Fresh: preferences GET, VirtualDMD save, `restore()`.
Possibly stale: dialog load, NoDMD save, alphanumeric save, preferences POST, `getBackupData()`.

## 2. Findings

### High – data loss

**H1 – Saving a DMD position can wipe the whole `DmdDevice.ini`. [R]**
`DMDDeviceIniService:288-289`. With a null or empty ROM, `getSection(rom)` returns the root node and `conf.clear()` deletes
every section. The file is saved right after that, before `saveDmdPosition(null)` fails with an NPE (`VPinMameService:229`).
Needs: `useregistry = true`, type "Virtual Ext. DMD", table without ROM. FlexDMD/UltraDMD originals without a ROM still
get a store name, so the dialog offers "Save" for them.
Fix: never call `getSection` with a blank name; use the store name; remove single keys instead of `clear()`.

**H2 – Stale cache overwrites other changes. [R]**
`DMDDeviceIniService:354`, `:113`. Two emulators that share one ini have separate cached copies: a NoDMD save for emulator 2
removed the section just written for emulator 1. The same happens to every external change: text editor, dmdext saving its
own position, `deleteDMDDeviceIniEntry`, and the VR swap (desktop content would be written into the active VR file [C]).
Fix: drop the cache, or key it by file and check the last modified date.

**H3 – Backup/restore and table copy write a 0x0 DMD. [R]**
`DMDDeviceIniService:310-317`. `getSection` never returns null, so a table without its own entry is backed up as 0/0 0x0.
`restore()` then writes `virtualdmd left/top/width/height = 0`, overriding the global position. Affects VPA restore (on by
default) and `GameMoveCopyService:521`. If source and copy share ROM and ini, the original table is affected too.
Fix: return null without position keys, and skip 0x0 on restore because existing backups already contain it.

**H4 – Every save removes all comments. [R]**
`saveDmdDeviceIni:361`. The test system's ini goes from 69 comment lines to 0 (values are unchanged). The file is also
truncated in place, with no backup. Viewing is enough: selecting another emulator in the DMD preferences fires the checkbox
listeners, which save (`DMDPreferencesController:82-117`) [C].
Fix: line based updates (`FileUpdateWriter` exists), written to a temp file and moved.

### Medium – wrong result

**M1 – Registry mode loses settings. [R]** `DMDDeviceIniService:289-297`. `clear()` detaches the section, so the following
`setProperty` calls have no effect: "virtualdmd enabled" and the scaling options are never written. All other keys of the
ROM section (e.g. `pin2dmd enabled`, `colorize`) are deleted.

**M2 – 7z/RAR DMD packs install incompletely. [R]** `DMDInstallationUtil:51-57`. Subfolders are not created: the first file in
one aborts the installation, the rest is missing, the archive stays locked and the upload still reports success. Reinstalling
a smaller file over a bigger one keeps the old tail (corrupt file). Entry paths are not checked for `../` [C].
Fix: use `PackageUtil.unpackTargetFolder` for all formats, as for zip, and delete the class.

**M3 – Opening the dialog changes custom sizes. [R]** `DMDPositionService:165`: integer division. With `ignorear = false`,
490x100 is detected as 4:1 and becomes 400x100 (saved with the next save). 383x128 is not detected as 3:1.
Fix: cast to double.

**M4 – "No DMD" via ini does nothing for FlexDMD/UltraDMD. [R]** Written to `[rom]`, read from `[store name]`
(`DMDPositionService:440` vs. `:125`); the dialog shows "Virtual Ext. DMD" again. Alphanumeric saves have the same mismatch,
and `VPinMameService:578` deletes `[rom]`/`[tableName]`, never the store name.

**M5 – "Save globally" does not move a table that has its own position. [R]** The table keys are kept and still win
(`DMDDeviceIniService:179-185`).

**M6 – Wrong type if `[virtualdmd]` and `[alphanumeric]` are both enabled. [R]** `DMDPositionService:128` picks
AlphaNumericDMD even without backglass scores: no frame, and the type is not in the combo.

**M7 – Failed saves look successful. [R/C]** Without `DmdDevice.ini` the VirtualDMD save returns false, but has already switched
VPinMAME to the external DMD (`DMDPositionService:476`) [R]. The dialog ignores the result (`DMDPositionController:312`) [C].

**M8 – Backglass scores stay hidden. [C]** The alphanumeric save can hide them; only "No DMD" shows them again, not a switch to
VirtualDMD or VPinMAME DMD.

**M9 – Different ini files. [C]** `DMDDeviceIniService` uses `DMDDEVICE_CONFIG` → emulator → VPinMAME folder. The text editor, the
Freezy summary and the entry deletion only use the VPinMAME folder.

### Low

- **L1 [R]** Freezy summary never lists plugins: the keys are in `[global]`, but looked up at the root. The second one would also
  fail (`:93`, single dots).
- **L2 [R]** Store names ending in a plain number in parentheses, "Game (2019)", are parsed as an index: four `[Game ]` sections,
  position not found again. "Game (Original 2019)" works.
- **L3 [R]** ROM with a dot and no section yet: alphanumeric/NoDMD saves create `[a..b]`.
- **L4 [R]** `getSection` creates missing sections, which are saved as empty `[networkstream]`, `[<rom>]`. A null store name creates `[null]`.
- **L5 [R]** Missing `useregistry`: the dialog assumes true (`DMDPositionService:544`), the save false (`DMDDeviceIniService:103`).
- **L6 [R]** An empty boolean (`useregistry =`) throws a ConversionException; `IniUtil.safeGetBoolean` is not safe either [C].
- **L7 [R]** `saveVirtualDMDInfoInIni` throws an NPE without an ini (the dialog path checks before).
- **L8 [C]** VPinMAME DMD without a ROM: NPE in `saveDmdPosition`. Unknown game ids: NPE in most position endpoints.
- **L9 [C]** `autoPositionDMDInfo:380`: `ImageIO.read` may return null → NPE.
- **L10 [C]** Invalid DMD project folder: the upload is skipped with "no DMD path found in archive" and reports success.
- **L11 [C]** A parse error still caches the partly read ini (`:424-428`); the next save would write it back.
- **L12 [C]** `dmdDeviceIniFiles` is an unsynchronized HashMap, its configurations are changed by parallel requests.
- **L13 [C]** Dead code: `DMDInstallationUtil.unzip`, debug/`main` methods with `c:/temp` in `DMDPositionDetector`. `DMDService.clearCache` is a no-op the UI still calls.

## 3. What is fine

Deleting DMD packages is well guarded (`isStrictlyBelow`, refuses folders with `.vpx`) and tested.

## 4. Test coverage

`DMDServiceTest` is good, except for `installDMDPackage`. `DMDDeviceIniServiceTest` covers path and store name only: **no test writes an
ini through the service**. `DMDPositionServiceTest` does not test `DMDPositionService` at all.

## 5. Suggested order

1. H1 and H3: small guards that stop data loss.
2. M2 and M3: small, isolated.
3. Rework the ini access: no cache, line based writing, one file lookup, one section name (store name). Solves H2, H4, M1, M4, M9,
   L2–L4, L11, L12. `FileUpdateWriter` needs work first: BOM on line 1, strict UTF-8, unescaped regex keys, case-sensitive `removeSection`.
4. M5–M8, then the rest. Add ini write tests with step 1.
