# VPX 10.9 gap analysis: move/copy and backup restore (2026-12-20)

Checked against vpinball `cbc29530e` (2026-12-20): `src/core/FileLocator.cpp`, `ScriptGlobalTable.cpp`
(VPReg, UserDirectory, PlayMusic), `parts/pintable.cpp` (`GetCompanionFileName`), plugins `pinmame`, `altsound`,
`serum`, `vni`, `pup`, `b2s`, `flexdmd`. Also libpinmame `C:\workspace\pinmame` `89873f69` (2026-06-21).
Studio: `GameMoveCopyService`, `UniversalUploadService`, `GameMediaService` (upload/restore), `VpaService` (backup),
`HighscoreBackupService`, `BackupMatcher`, `BackupInstallerJob`, `FolderLookupService`, `BackglassService`.

## VPX 10.9 facts that matter here

- **User folder:** `FileLocator::GetTablePath(User)`. In AppPrefData mode (the normal case, `VPinballX.ini` in
  AppData) it is **always `<table folder>/user`**. `UserDirectory` and `SaveValue` create it. Reads fall back to
  `<app>/user` only while `<table folder>/user` does not exist. `LoadValue` reads `user/VPReg.ini`, then
  `user/VPReg.stg`, both from that same folder.
- **Music:** `<table folder>/music`, then the legacy folders (`<app>/music`, the table folder, `C:\Visual Pinball\music`,
  `%AppData%\VPinballX\music`).
- **PinMAME:** uses `<table>/pinmame` only if `pinmame/roms` exists. Otherwise it uses `[Plugin.PinMAME] PinMAMEPath`.
  On Windows it then falls back to the VPinMAME install folder plus the registry folders (rompath, nvram, samples, cfg,
  hiscore). libpinmame reads the alias from **`<pinmamePath>/alias.txt`** (`CheckGameAlias`). The VPX source has a
  comment saying "install folder (also holding VPMAlias.txt)", which does not match the local libpinmame. A newer
  libpinmame needs a check.
- **AltSound:** `<table>/altsound/<rom>` → `<table>/pinmame/altsound/<rom>` → `[Plugin.AltSound] Folder`.
  **VPinMAME/altsound is never read.**
- **Serum:** loads a `.cROMc` only. A `.cRZ` is not loaded and only produces a warning. Lookup order:
  `serum/pinmame/<rom>` → `serum/<rom>` → `pinmame/altcolor/<rom>` → `SerumPath` (also `/pinmame`).
  **VNI:** `vni/pinmame/<rom>` → `vni/<rom>` → `pinmame/altcolor/<rom>` → `VniPath`.
- **PUP:** `<table>/pupvideos` → `[Plugin.PUP] PUPFolder/pupvideos`. If `PUPFolder` is empty, the table folder is the
  only place.
- **B2S plugin:** only `<table>.directb2s`, then `<folder>.directb2s`. There is no `.B2SPro`.
- **Companion files** (`.ini`, `.info`): `<table><profile>.ini` → `<table>.ini` → `<folder><profile>.ini` →
  `<folder>.ini` (`[Global] ProfileName`). A `.vbs` override is looked up with `SearchScript`, so a `<table>.vbs` in
  `user/`, `scripts/` or the app/pref folders also counts, and so does `<folder>.vbs`.
- **Script search:** table folder, `user`, `scripts`, then the app folder (`user`, `scripts`, `tables`), then the
  **pref folder** (`%AppData%\VPinballX\10.9`, plus `user` and `scripts`).
- **Plugin ids** (plugin.cfg): `PinMAME`, `B2S`, `PUP`, `Serum`, `VNI`, `AltSound`, `DOF`, `FlexDMD`, `Nixie`,
  `DMDUtil`. This settles the TODO item "plugin ids verified".
- **FlexDMD plugin** overrides `FlexDMD.FlexDMD` and `UltraDMD.DMDObject`.

## Findings

### High (all fixed 2026-12-20, uncommitted, unit tests green; app/cabinet check pending)

Fix notes:
- 1: `BackupInstallerJob` gives a root backup its own folder (table file name) on every per table emulator
  (10.8.1+, also fixes the old failure of `BackupRestoreTableInfoFileTest.restoredAsNewTable`).
  `GameMediaService.uploadAndImport` creates the `pinmame` structure for restores on 10.9 only and writes
  `pinmame/alias.txt` before the scan (`restoreTableAlias`). `completePerTableInstallation` also runs for 10.9 restores.
  `UniversalUploadService.copyPupPackToTableFolder` copies the restored pack into `pupvideos` (10.9, own folder, no
  `PUPFolder`).
- 2: `BackupMatcher.isBackupOfMovedTable` matches the same file name + display name on another emulator (a copy is
  " (copy)"). `BackupInstallerJob.findExistingGame` replaces a moved table only if exactly one matches.
- 3: The B2S restore moved from `GameMediaService.restoreBackupData` to `UniversalUploadService.restoreTableIniSettings`,
  after the INI import. It adds `BackglassService.restoreAnimationSlowDowns` / `B2SPluginSettings.addAnimationSlowDowns`
  (only if the ini has none) and the cheat (`VPinMameService.isCheatEnabled`, `GameMoveCopyService.writePinMameCheat`).
- 4: `FolderLookupService.getUserFolder`: `<table folder>/user` for VPX 10.9 unless
  `VpxSettingsService.isAppOnlyFileLayout`. `getLegacyUserFolder` is the installation `User` VPX still reads; it is used
  by `getHighscoreTextFile`, `HighscoreResolver`, `HighscoreService.getHighscoreFiles`, `copyUserFiles` and
  `copyVPRegEntries`.


1. **A backup restore never creates the 10.9 layout.** `GameMediaService.uploadAndImport` excludes
   `isBackupRestoreMode()` from `createPerTableFileStructure`. `UniversalUploadService.process` also skips
   `completePerTableInstallation` and `installMediasFolder` for restores. As a result, a 10.8 backup restored to a 10.9
   emulator:
   - lands in the root of the Tables folder (the backup's `gameFileName` has no subfolder) or in its old subfolder,
     without a `pinmame` folder;
   - puts the ROM, NVRAM and cfg into the shared VPinMAME folders, which works only through the plugin's VPinMAME
     fallback;
   - puts AltSound and ALT color into the VPinMAME folders, which 10.9 does not read without `Folder`, `SerumPath` or
     `VniPath`;
   - puts the PUP pack into PinUPSystem, which 10.9 reads only with `PUPFolder`;
   - puts the EM highscore text file into `<install>/User`, while VPX uses `<table>/user` (see finding 4).

   A round trip (backing up a 10.9 table that was moved, then restoring it as a new table) also loses its layout.
2. **Backups do not follow a moved table.** `BackupMatcher.isBackupOf` compares `gameFileName` and `emulatorId`, and
   the move changes both (it adds a subfolder and changes the emulator). Old backups no longer show up for the moved
   table. "Replace existing" in `BackupInstallerJob` (`getGameByFilename(10.9 emulator, old file name)`) finds nothing,
   so it creates a **second table**.
3. **The B2S settings of a restore are overwritten.** `restoreBackupData` runs inside `importGame` and writes
   `[Plugin.B2S]` into the table ini (`saveTableSettings` → `writePluginSettings`). After that, `processGameAssets`
   imports the backup's INI with `copyGameFileAsset`, which deletes the ini and copies it again. For a 10.8 backup
   that has an ini, the settings are lost. The animation slowdowns are never migrated on a restore (`migrate` is
   only called by the move).
4. **Wrong user folder on 10.9 without a `pinmame` folder.** This covers the move option "skip VPinMAME files",
   restored tables and tables in the root folder. `FolderLookupService.getUserFolder` returns `<install>/User`, but
   VPX 10.9 uses `<table folder>/user`. `copyHighscoreFiles`, `copyUserFiles`, `copyVPRegEntries` and
   `HighscoreBackupService.restoreBackupFile(EM)` write there. Reading has fallbacks (`getVpx109UserFolders`,
   `findVPRegIni`), writing does not. EM tables (text file via `UserDirectory`) start with empty highscores. VPReg
   values work only until the first `SaveValue` creates `<table>/user`. After that, the `.stg` in the app folder is no
   longer read.

### Medium

5. **Alias for 10.9 tables without `pinmame/roms`.** libpinmame reads `<VPinMAME folder or PinMAMEPath>/alias.txt`.
   Studio writes only `VPMAlias.txt` (`writeAlias`), plus `pinmame/alias.txt` for the per-table layout. On a restore,
   the alias is only written when "Registry data" is selected.
6. **PUP packs:** `PupPacksService.installPupPack` (upload and restore) always installs into PinUPSystem/PUPVideos and
   never into `<table>/pupvideos`, even for 10.9 tables that have their own folder. `copyPupPack` in the move also
   depends on the `pinmame` folder, so it does not copy with the "skip VPinMAME" option.
7. **Root cause of 4 and 6:** Studio treats "per table" as one switch (`isPerTableFileStructure` = the `pinmame` folder
   exists). VPX decides per component: PinMAME by `pinmame/roms`, user/music/cache always by the table folder,
   altsound/serum/vni/pupvideos always by the table folder first. With the skip option, AltSound and ALT color stay in
   VPinMAME, and 10.9 does not read them there. The move check (`check`) does not warn about this (only
   `PLUGIN_DISABLED`).
8. **Backups of 10.9 tables are incomplete** (`VpaService.backup`). Missing:
   - the split parent ROM, alternate ROMs and samples;
   - ALT color from the second folder (`getAltColorFolder` takes the first existing one, so a table with both `serum/`
     and `vni/` loses VNI);
   - included scripts, `scripts/`, user files except the highscore, `memmaps`/`gamedefs`;
   - `<folder>.ini`/`.vbs`, profile inis and `medias/`;
   - VPReg values of tables that do not keep their highscore in VPReg (settings only).
9. **Companion files by folder name or profile.** `Game.getIniFile()` and `getVBSFile()` only know `<table>.ini/.vbs`.
   Studio writes the B2S plugin settings and the cheat migration into a new `<table>.ini`, and VPX then prefers it over
   an existing `<folder>.ini`. **All overrides of the folder ini are silently ignored.** Backup, VR swap and editing
   miss the folder ini. `[Global] ProfileName` is unknown to Studio.
10. **The restore dialog has no 10.9 check.** There is no equivalent of `MoveCopyCheck`: no cheat migration
    (`migratePinMameSettings`), no PinSound, DMDDevice or VPinSPA hints. The target emulator defaults to the last one
    used.

### Low

11. Serum/VNI in `serum/pinmame/<rom>`, `vni/pinmame/<rom>` or `pinmame/altcolor/<rom>` are not detected
    (`getSerumFolder`/`getVniFolder`), which affects validation, backup and the move check.
12. The move check does not list `FlexDMD` among the needed plugins for tables with FlexDMD/UltraDMD.
13. `findScriptFile` does not search the pref folder (`%AppData%\VPinballX\10.9`, `user`, `scripts`). A `.vbs`
    override in `user`/`scripts` or `<folder>.vbs` is not detected.
14. The `<rom>.cfg` is copied, but `pinmame/cfg/default.cfg` is not.
15. A 10.8.x table ini with window keys (`PlayfieldDisplay` as an index, `WndX` on the desktop) is copied unchanged,
    although 10.9 uses "SDL name [x, y]". Not checked yet.
16. All 10.9 logic depends on the exe file version (`EmulatorVersion.resolve`). If it cannot be read, everything runs
    as 10.8.

## Already covered (no action)

The move/copy handles:
- the ROM with its split parent, alternate ROMs, NVRAM, cfg and samples into `pinmame/`;
- `pinmame/alias.txt`, VPReg storages and the EM text file into `<table>/user`;
- AltSound into `altsound/`, ALT color split into `serum/` and `vni/`;
- the remaining files of a source folder, `.vbs`, `.nix`, `.scv`, `.res` with its frame, and backglass versions plus
  parked ones;
- `[Plugin.B2S]` from B2STableSettings.xml, the cheat, `.info`, the medias folder with `(ScoreView)`, VPMKeys.vbs and
  included scripts.

Hints exist for: plugins disabled, PUP setup, B2S DMD, B2SPro, DMDDevice.ini, PinSound, CustomPos loops, VPinSPA,
AltRunMode, `.res`, paths over 259 characters and PINemHi. VPReg restore on 10.9 → `user/VPReg.ini` (`getVPRegFileForGame`).

## Suggested order

1. Restore onto a VPX 10.8.1+ emulator:
   - put the table into its own folder, create the `pinmame` structure and call `completePerTableInstallation`;
   - restore B2S settings and cheat after the INI import (`migrateTableSettingsToPlugin` style);
   - write the alias into the table alias;
   - install the PUP pack into `<table>/pupvideos` when `PUPFolder` is empty.
2. Move: also move or relink the backups (manifest `gameFileName`/`emulatorId`), or let `BackupMatcher` match by
   VPS id / ROM + table name.
3. `getUserFolder` for 10.9 (AppPrefData): always `<table folder>/user`.
4. Ini lookup like `GetCompanionFileName`, including folder name and profile. When writing, use the existing ini.
5. Backup: the whole table folder for 10.9 per-table tables (or at least the parent ROM, alternate ROMs, samples, all
   ALT color folders, scripts and user files).

## Medium findings: status (all done 2026-12-20, uncommitted, unit tests green; app/cabinet check pending)

- 5: `FolderLookupService.getPinMamePluginFolder`, `VPinMameRomAliasService.getPluginAliasFile` / `writePluginAlias`
  (only appends, `appendAliasLine`), lookup in `getRomForAlias`; written by the move (`writeRomAlias`) and the restore.
- 6/7: `PupPacksService.installPupPack(..., tablePupVideosFolder)` → `PupPackInstallerJob.copyToTableFolder`,
  `UniversalUploadService.getTablePupVideosFolder` (10.9, own folder, no `PUPFolder`). Move `copyPupPack`: own folder on
  10.8.1+. Hint `skip_pinmame_plugin_folders`. 10.8.1 / `PUPFolder` set: by design no copy.
- 9: `Game.getEffectiveIniFile` / `findEffectiveIniFile` (B2S settings, cheat, move target ini, backup, IniService, MCP,
  `getIniPath`). Open: profile ini (`[Global] ProfileName`).
- 8: all ALT color folders are backed up. Nested `table-folder.tfz` (`BackupPackageInfo.TABLE_FOLDER_ARCHIVE`):
  `VpaService.zipTableFolderFiles` / `collectTableFolderFiles` / `isTableFolderFileEnabled` (settings per folder; cache,
  autosave, medias and *.vpx never), restore `UniversalUploadService.restoreTableFolderFiles` / `extractTableFolderFiles`
  (no overwrite, folder-named files renamed, alias.txt merged, paths outside the folder skipped), and
  `GameMediaService.isPerTableBackup` creates the pinmame folder on restore also on 10.8.1.
- 10: `BackupService.checkRestore` + `POST backups/restore/check` (`BackupRestoreCheckDescriptor`, reuses
  `MoveCopyCheck`/hint texts); restore dialog `hintsBox`, refreshed on emulator change.
- Tests: `TableFolderBackupTest`, `PupPackInstallerJobTest`, `BackupServiceTest.checkRestore_*`,
  `UniversalUploadServiceTest`; IniServiceTest stubs moved to `getEffectiveIniFile`. Full suite: only
  `ComponentServiceTest` (fails alone too) and `VpsServiceTest` (order dependent) fail.

## Low findings: status (all done 2026-12-20, uncommitted, unit tests green)

- 11: `FolderLookupService.findColorizationFolder` (serum/pinmame/<rom> → serum/<rom> → pinmame/altcolor/<rom>; SerumPath
  and VniPath also with /pinmame).
- 12: `PLUGIN_FLEXDMD` in the move check (DMD package or `FlexDMD.FlexDMD`/`UltraDMD.DMDObject` in the script), restore check
  (package info dmd).
- 13: `VpxSettingsService.getPrefFolder` in `findScriptFile`; `Game.findEffectiveVBSFile` (table, user, scripts, <folder>.vbs)
  for `getVbsPath`, backup, MCP.
- 14: `default.cfg` copied into pinmame/cfg of per table targets (no overwrite).
- 15: verified: VPX 10.9 builds windows from the table settings and matches `<W>Display` by its id only (fallback primary).
  `VpxTableIniWindows.removeLegacyDisplayKeys` on move (10.9 target) and restore (10.9), table ini + VR ini.
- 16: `EmulatorVersion.getRenamedVpxExes` (VPinballX*.exe, 64 bit first).
- Tests: `Vpx109LowFindingsTest`, `FolderLookupServiceTest.vpx109_scriptsAreAlsoSearchedInThePreferenceFolder`. Full suite:
  only ComponentServiceTest + VpsServiceTest (both unrelated, see above).
- Still open: profile ini (`[Global] ProfileName`).

## Upload of a VPX file / VPX 10.9 bundle (analysis 2026-12-20, nothing fixed)

Probe: UploaderAnalysis on a zip in the per table layout (`Twister (Sega 1996)/...`).
- BUG: `getFileNamesForAssetType(INI)` = [<folder>.ini, user/VPReg.ini, altsound/<rom>/altsound.ini]; `importFileBasedAssets`
  copies each onto `<table>.ini`, the last one wins (altsound.ini). The singular `getFileNameForAssetType` skips
  altsound.ini, the plural does not; paths are ignored.
- BUG: `getFileNamesForAssetType(VBS)` = [scripts/helper.vbs] → installed as `<table>.vbs`, the script override.
- ROM/NV/CFG: `installMameFile` installs only the first match (`getFileNameForAssetType`): the parent ROM may be installed
  instead of the table ROM, alternate ROMs / their nvram are dropped, `default.cfg` may be taken as the cfg.
- Not installed at all: `pinmame/alias.txt`, samples (excluded), memmaps, gamedefs, `scripts/`, `user/` (VPReg.ini,
  highscore texts), rule sheets, other folders, profile inis, `serum/pinmame/<rom>`, `pinmame/altcolor/<rom>`.
- `.vpz` table packs and folder packs (folder with manifest.json, docs/VPZ File Format.md, preliminary) are tables for
  VPX (TableCatalog) but unknown to Studio (upload, scan, import).
- VPX alone: per table structure only with an own folder; `completePerTableInstallation` copies ROM (+parent), AltSound,
  ALT color from VPinMAME, not the alias (VPMAlias → pinmame/alias.txt), samples, alternate ROMs, nvram/cfg, included
  scripts missing in the installation.
Suggested fix: for a per table archive, extract the table folder of the archive as a whole into the new table folder
(like the restore of table-folder.tfz: no overwrite, rename folder-named files), and restrict the file based assets
(INI, VBS, ...) to files next to the table file.

### Upload fixes (2026-12-20, uncommitted, .vpz ignored on purpose by the user)

- `UploaderAnalysis.getFileNamesForAssetType`: INI/VBS/POV/RES/NIX/SCV/DIRECTB2S only next to the table file;
  `selectCompanionFiles`: `<table>.ini` → `<folder>.ini` (+ `.vr.ini`), other ini only as fallback; VBS only table/folder name.
- `getFileNameForAssetType(type, preferredBaseName)` used by `VPinMameService.installMameFile` (ROM/NV/CFG of the table first).
- `UniversalUploadService.installTableFolderFiles` (uploads, not restores): rest of the table folder, no overwrite, folder
  name rename, skips table files/medias/cache/autosave and pupvideos when copied by the PUP installer.
- `GameMoveCopyService.copySharedPinMameFiles` from `GameMediaService.completePerTableInstallation`: alias, alternate
  ROMs, nvram, cfg, default.cfg, samples.
- Tests: `UploaderAnalysisBundleTest` (rest-client), `UniversalUploadServiceTest.installTableFolderFiles_*`,
  `GameMoveCopyServiceMigrationTest.copySharedPinMameFiles_*`.
- Not done: file asset extraction is still by file name (`ZipUtil.unzipTargetFile` matches `endsWith(name)`, first hit).

### Profile ini (done 2026-12-20, uncommitted)

- `Game.findEffectiveIniFile(gameFile, profile)`: `<table><profile>.ini` → `<table>.ini` → `<folder><profile>.ini` →
  `<folder>.ini`, default `<table><profile>.ini` (vpinball `PinTable::GetCompanionFileName`). `Game.getEffectiveIniFile()`
  gets the profile through a static resolver registered by `VpxSettingsService.afterPropertiesSet`
  (`getProfileName`, `[Global] ProfileName`, cached by ini path + lastModified; VPX has no command line option for it).
- Move: `copyProfileIni` (shared source, profile of the source emulator), target ini with the target's profile, window
  keys removed from the profile and the plain ini. Restore/upload: window keys likewise.
- Backup: the plain ini (no profile) is the INI asset, the profile ini goes into `ProfileIni/` (`VpaService.PROFILE_INI_FOLDER`),
  restored by `UniversalUploadService.restoreProfileInis` (renamed after table/folder, no overwrite). Uploads: profile
  inis next to the table are extracted by `installTableFolderFiles` under their own name.

## Code review fixes (2026-12-20)

- Folder ini (`<folder>.ini`) is never deleted or written for one table: `IniService#delete` refuses it, writes go through
  `Game#updateTableIni` (copy of the folder ini as table ini, removed again if nothing changed) or
  `Game#prepareTableIniFile` (ini editor save, B2S table settings). Folder/profile fallback only for VPX 10.8.1+ (or unknown version).
- `Game.findFileIgnoreCase`: `isFile()` checks first, folder listing only on case-sensitive file systems.
- Backup: root files of the table folder follow their asset setting (ini, vbs, backglass, pov, res); the
  `pupvideos/<pack>` copy is not packed again when the PUP pack is in the backup.
- `BackupMatcher#isBackupOf(manifest, game, sourceTableExists)`: moved-table match only if the source table is gone
  (overwrite + backup list).
- `UploaderAnalysis`: backglass/POV/res/... fall back to the whole archive; ini/vbs stay next to the table file.
- `installTableFolderFiles`: no classic-layout folders (VPinMAME, PUPVideos, ...) and nothing below the archive root
  for archives not in the per table layout.
- `copyIncludedScripts`: targets outside the table folder are skipped.
- `EmulatorVersion`: renamed VPX exes, the newest version wins.

## Code review fixes, round 2 (2026-12-20)

- Restore (`BackupInstallerJob#findExistingGame`) uses the moved-table match only if the backed up table is gone.
- `BackupMatcher`: same path on another emulator is matched as moved table (display name check) too.
- `FolderLookupService#getLegacyUserFolder`: null once the table has its own user folder (VPX `GetTablePath`).
- Move/copy from a shared folder: `copyFolderCompanionFiles` copies the used `<folder>.ini`, `<folder><profile>.ini`
  and script override (`user/`, `scripts/`, `<folder>.vbs`) named after the target table.
- Rename: also `<table><profile>.ini` and `user/` / `scripts/` `<table>.vbs`.
- `renameProfileIni`: the longer of table/folder prefix wins.
- Restore check: DmdDevice.ini hint without VPinMAME registry data too.
- `Game.findFileIgnoreCase`: folder listings cached by folder modification time on case-sensitive file systems.

## Table upload review (2026-12-24, all ten findings fixed, uncommitted, app/cabinet check pending)

- Clone into an own folder on 10.8.1+: `GameMoveCopyService.prepareClone` (structure + alias, before the scan) and
  `copyCloneFiles`; highscores are copied on purpose (user decision). Script overrides of the original are left out, they
  would replace the uploaded script. `copyCloneSidecarFiles` (.nix/.scv/profile ini) for every VPX clone.
- `UploadDescriptor.isKeepTableState()` (replace/clone, no restore): existing NVRAM/.cfg win over the archive, also the ones
  still in a shared folder or in the legacy user folder (`installTableFolderFiles`, `VPinMameService.installMameFile`).
- `UploaderAnalysis.isPerTableLayout`: also without `pinmame` (info file, medias, serum, vni; user/scripts only in an own
  archive folder), not with `CLASSIC_LAYOUT_MARKERS`. `hasPinmameFolder` is the old check. `pinmame/samples/*.zip` are kept
  and never taken as ROM.
- Excluded folders were ignored (`setExclusions(files, files)`), also in `PatchingResource`.
- `.info` renamed after the installed table or its folder; `alias.txt` merged; replaced ini saved to "Tables (Backups)";
  legacy window keys removed from uploaded inis (10.9).
- Dialog: plugin checkbox (`getRequiredVpxPlugins`, 10.9 only, archives only: a bare .vpx does not show what it needs),
  .vbs/.nix/.scv pills. `process()` enables the plugins first and fails before anything is installed if VPX is running.
- DMD placement for uploaded backglasses: `UniversalUploadService.placeScoreViewDmd`.
