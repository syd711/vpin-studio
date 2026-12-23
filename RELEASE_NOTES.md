## Release Notes 6.2.0

### Standalone Mode

Standalone mode has its own emulator management now and supports several VPX installations side by side.

- **Emulator Management**: Emulators are added, edited and deleted in the "Emulators" view and are stored in the
  `system.properties` in the `resources` folder (Linux: `system-linux.properties`). The installer still sets up the first
  installation, which can be changed but not deleted.
- **Table Overview**: Has the emulator selection and the emulator column now.
- **Backglass Server Settings**: Changed settings are written into the `VPinballX.ini` of all installations, and tables use
  the ones of their own installation.
- **PUP Packs**: PUP packs can be uploaded, viewed and deleted. They are installed into the `pupvideos` folder in the
  `PUPFolder` of the `VPinballX.ini` or, if it is not set, next to the table.
- **VPS Links**: Tables are linked with the VPS table of their `.info` file, also tables that have been scanned before. The
  table version is found by the auto-match. The first table list after the update may take longer.
- **Competitions**: Tables of a competition are marked in the table overview and can be found with the iScored filter, like
  with PinUP Popper.

### VPX 10.9 Backglasses

- **Backglass DMD Validation**: New backglass validation for VPX 10.9: the B2S plugin shows the DMD image of a backglass on
  the ScoreView, but the DMD only if one has been placed on it. Backglasses of EM and alphanumeric games (with score
  displays) are skipped.
- **Place DMD**: Finds the DMD area on the image, like "Detect position" of the B2S plugin, and saves it in the backglass,
  for this backglass or all backglasses of the emulator.

### VPS and Table Data

- **VPS Reset**: Resetting the VPS link also removes the table data and tags that were filled from it. Values you have
  changed and your own tags are kept. The VPS id is removed from the `.info` file for all frontends, so the next upload
  does not restore the old link.
- **Auto-Fill**: With "Overwrite existing values", the VPS feature tags are replaced instead of added to the existing ones.
- **Table Upload**: The auto-match checkbox keeps its last state. Without auto-match, the VPS id of an `.info` file is not
  linked either.

### Media and Sound

- **VPinPlay Media Source**: Uses the library list of the server instead of a request for every search, so searches are
  faster and no longer limited.
- **rom2altsound 0.9.0**: The ALT sound generation supports the latest rom2altsound version. Generated packs are marked for
  the sound commands of newer VPX/PinMAME versions, and sounds without a name get a suggested one. The server installs
  the update on the next start; a newer version installed with the update button of the dialog is kept.

### Fixes

- **Standalone Mode**: Tables with the same ROM shared their backglass settings, so the settings of another table could be
  shown.
- **Standalone Mode**: PUP pack uploads were reported as successful, but nothing was installed.
- **Linux Server Update**: The configuration in `resources/system-linux.properties` was replaced with the template.
- **Linux/macOS**: Tables launched from the Studio were treated as exited after 90 seconds, so highscores were not scanned
  when the game was actually closed.
- **PUP Packs**: PUP packs uploaded on their own were not copied into the `pupvideos` folder of VPX 10.9 tables.
- **ALT Sound**: The generation with rom2altsound always failed when the factory settings were skipped.
- **Live Tracking**: The VPX plugins of an older VPX 10.9 build could be installed although newer matching ones were
  available.
- **Live Tracking**: The score-server and PinMAME plugins were enabled again after they had been disabled in VPX. They stay
  disabled now, the achievements preferences show it and "Install / Repair" enables them again.
- **Live Tracking**: VPX 10.9 could crash when a table was closed with the score-server plugin enabled.

---

## Release Notes 6.1.1

### VPX 10.9 Table Folders

VPX 10.9 reads the files of a table from its own folder (`pinmame`, `user`, `pupvideos`, …) instead of the shared
folders. Uploads, moves, copies and restores now install tables completely in this layout.

- **Table Upload**: Archives in the VPX 10.8.1/10.9 folder layout are installed completely (parent and alternate ROMs,
  samples, `alias.txt`, scripts, user files, other inis, …). Existing files are kept. A table file uploaded on its own
  also gets its alias, alternate ROMs, NVRAM, cfg files and samples from the VPinMAME folder.
- **VPS Id of Uploads**: The VPS id of the `.info` file of an archive is kept instead of being replaced by the auto-match.
- **Move/Copy Table**: Lists FlexDMD/UltraDMD tables when the FlexDMD plugin is not enabled and copies the PinMAME
  `default.cfg` along.
- **User Folder**: Highscore files and `VPReg.ini` are written into the `user` folder of the table, as VPX 10.9 expects.
- **Table Ini**: The ini editor, B2S settings and cheat option use the ini VPX uses (also the folder-named and profile
  ini) instead of creating a new one. Backups, moves and restores include the profile ini.
- **ROM Alias**: Tables without a `pinmame/roms` folder get their alias in the `alias.txt` of the PinMAME plugin folder.
- **PUP Packs**: Uploaded and restored PUP packs are also copied into the `pupvideos` folder of the table.
- **File Lookups**: Colorizations, included scripts and script overrides are found in all locations VPX 10.9 searches.
  The VPX version is also read from renamed executables.
- **Bulk Importer**: Media in VPX 10.9 table folders is matched by the `.info` file of the folder.
- **Nixie and ScoreView Layouts**: `.nix` and `.scv` files are installed from archives, backed up, restored and can be
  uploaded on their own.

### VPX 10.9 Backups

- **Backup Content**: Backups of tables with their own folder contain all files of the folder; the restore keeps the
  per table layout. All ALT color folders are included.
- **Restore as New Table**: Restored tables get their own folder and, on VPX 10.9, the per table layout incl. ROM
  alias, missing VPinMAME files and the cheat setting.
- **Restore Dialog**: Lists what has to be set up by hand for VPX 10.9, like the move/copy dialog.
- **Backups of Moved Tables**: Are listed for the moved table again; **Replace existing** replaces it.

### VPX 10.9 ScoreView and Recordings

- **ScoreView Media**: FullDMD media is written as `(ScoreView)` media into the `medias` folder of a table, as the VPX
  10.9 frontend only shows this type. In Standalone mode the DMD screen is the score view.
- **Standalone Recordings**: Screens are recorded at the positions of the VPX 10.9 windows (`VPinballX.ini`), the
  topper can be recorded now. The full DMD is recorded as DMD screen; its recorder settings have to be set again.

### Other Changes

- **Animated Wheels and Logos**: WebM videos for wheel and logo are converted into animated PNGs (`.apng`).
- **Table Importer**: Tables without `.info` file or VPS id are auto-matched with VPS.

### Fixes

- **Table Upload**: Every `.ini` of a VPX 10.9 archive was installed as table ini and helper scripts became the
  script override.
- **Move/Copy Table, Backup Restore**: VPX 10.8 window display settings put windows on the primary display in VPX 10.9.
- **Backup Restore**: B2S settings were overwritten by the table ini; `[Plugin.B2S]` settings were lost on VPX 10.9.
- **Backup Restore**: Restored tables were not shown in the table overview until a manual reload.
- **Server Update**: Failed when the archive of an earlier update attempt was still in the installation folder.
- **VPS Updates**: Tutorials were reported as "Tutorial Added" on every update.
- **VPS Updates**: The update indicator ignored switched off asset types and "Ignore VPS Updates"; the VPS tables view
  ignored the "Visible Table Columns" selection.
- **Missing Assets Filter**: Tables with another validation issue first were not listed.

--- 

## Release Notes 6.1.0

### VPX 10.8.1/10.9 Table Folders

- **Table Upload**: The subfolder is optional again for VPX 10.8.1 and newer. It is selected by default and the choice is
  remembered. Tables without a subfolder use the shared `VPinMAME` folders, which VPX 10.9 does not read by default.
  Emulators without a shared `VPinMAME` folder and archives in the VPX 10.8.1 file layout still need a subfolder.
- **ROM, NVRAM and CFG Upload**: A table can be selected for VPX 10.8.1 and newer. If it has its own `pinmame` folder, the
  files are installed there instead of the shared `VPinMAME` folder.
- **Table Folder Media**: PinUP Popper only reads its own media folders, the built-in frontend of VPX only the `medias`
  folder next to the table. The media can now be transferred in both directions:
  - **Table Upload**: The `medias` folder of an archive is installed next to the table. A new option imports the media into
    the frontend too (selected by default).
  - The new context menu **Table Folder Media** imports the media of installed tables into the frontend, e.g. media captured
    with VPX, or copies the frontend media into the table folder.
  - **Emulators**: The new option **Also copy the media into the medias folder of the tables** keeps these copies up to date.
    Files that were not created by the Studio are never changed.
- **Move/Copy Table**: Backglasses parked next to the table by other tools (e.g. `Table.BG`, `Table.directb2s.bak`,
  recognized by their content) are copied too. For a VPX 10.9 emulator the first one becomes the backglass of the table,
  or a disabled version if it already has one.
- **Move/Copy Table**: More of the table is carried over to a VPX 10.9 emulator:
  - PinMAME samples of the ROM and its parent (and `s3250u3.zip` of Gottlieb System 80 tables) are copied into
    `pinmame/samples`, as the PinMAME plugin no longer finds the shared VPinMAME samples there.
  - Every ROM the script can choose from (e.g. `Select Case RomSet`) is copied with its NVRAM and `.cfg`, not only the
    active one.
  - Scripts loaded with `ExecuteGlobal GetTextFile(..)` that the target installation does not have are copied into the
    `scripts` folder of the table.
  - The entry of the table in `B2STableSettings.xml` (grill, dual mode, LED type, animation slow downs) is written into
    `[Plugin.B2S]` of the table ini, the B2S plugin does not read the `B2STableSettings.xml`.
  - The VPinMAME cheat option of the ROM becomes `[Plugin.PinMAME] Cheat` of the table ini. Tables that use the
    PinSound sound mode, which the plugin does not have, are listed in the dialog.
  - From a folder shared by several tables, the files named after the table (`.pdf`, `.png`, `.jpg`, `.txt`) and
    the folders named after it (e.g. `Table.UltraDMD`, `Table_assets`) are copied too, as are the files of the `User`
    folder the script names.
  - The dialog warns about PUP packs whose `screens.pup` positions screens on each other in a loop, tables using
    `VPinSPA.Controller`, frontend launch settings (AltRunMode, LaunchCustomVar), B2S `.res` files the B2S plugin does
    not read, and files that would get paths longer than VPX can open (259 characters).
- **Display Windows**: The **Settings & folders** view of the VPX emulator in the **System Manager** shows which renderer
  (B2S, PUP, Nixie, frontend) fills the ScoreView, backglass and topper windows of VPX 10.9. It warns when renderers have
  the same priority, as the load order of the plugins decides then, and writes the recommended priorities on request. A
  borderless fullscreen ScoreView is reported too, it covers the overlays of the frontend.
- **Serum `.cROMc` Validation**: VPX 10.9 only loads Serum colorizations from `.cROMc` files. Tables of a VPX 10.9 emulator
  with only a `.cRZ` file get a validation warning (can be disabled in the preferences).

### B2S Pro

  <img src="https://github.com/syd711/vpin-studio/blob/main/documentation/components/b2s-pro.png?raw=true" width="600" />

- **B2S Pro Server**: The **B2S Server** tab of the **System Manager** supports the
  [B2S Pro](https://github.com/KWildman69/B2S-Pro) server, which loads `.B2SPro` files:
  - The tab and the overview show which server variant (standard or B2S Pro) and version is installed.
  - The new **Server Variant** selection switches between both servers. The server has to be registered again after a
    switch, the Studio offers to open the register app.
  - B2S Pro releases are listed with the version of the server (e.g. `3.0.18`) instead of the one of the designer.
  - Before, an update replaced an installed B2S Pro server with the standard server.
- **`.B2SPro` Validation**: The **Backglass Manager** shows a warning for `.B2SPro` files when the installed B2S server is
  the standard one, which can't load them, with a button to change the server (not for VPX 10.9, can be disabled in the
  preferences). **Move/Copy Table** to a VPX 10.9 emulator lists the tables whose `.B2SPro` file needs the B2S Pro plugin.
- **`.B2SPro` DMD Positions**: The `.B2SPro.displays.xml` file is renamed, copied, deleted and backed up with its backglass.
- **Move/Copy Table**: The hint to add the DMD to the backglass is only shown for backglasses without one.

### DOF Custom Events

The new **Custom Events** tab of the **DOF Tester** fires a DOF trigger when something happens on the cabinet, e.g. the
knocker for a new highscore.

  <img src="https://github.com/syd711/vpin-studio/blob/main/documentation/dof-tester/custom-events.png?raw=true" width="600" />

- **Server Events**: Server start, frontend launch, table exit, new highscore or first place, score posted to Discord or
  iScored, competition started or finished, achievement unlocked, badge earned, level-up and active player switch.
- **Trigger**: Table elements like `E900`, `S24` or `$Name` (several joined with `+`), or the trigger of a toy picked from
  the DOF config. The trigger is sent with the ROM of a DOF config, or with the ROM of the table the event belongs to.
  Events of a table can be limited to one table.
- **After the Game**: DOF can only be used by one application, so events that occur while a table is played are fired
  after it has been exited.
- Events can be added, duplicated, switched off and fired right away to test them.

### DOF for VPX 10.9

VPX 10.9 drives DOF with its own plugin (libdof). It reads the DOF config from the `directoutputconfig` folder next to its
`VPinballX.ini` (or in `[Plugin.DOF] DOFPath`), not from the `Config` folder of the DOF installation.

- **DOF Config Synchronization**: The synchronization with the DOF Config Tool also copies the config into the
  `directoutputconfig` folder of every VPX emulator with the DOF plugin enabled. Cabinets without a DOF installation
  can be synchronized too. The automatic synchronization also runs when one of these folders has no config yet or
  differs from the DOF installation.
- **DOF Preferences**: The new **VPX 10.9 Config Folders** section lists these folders and shows whether their config
  is up to date, missing or outdated. It warns when DirectOutput is also installed as B2S plugin while the B2S plugins
  are activated: tables that start the B2S server then drive the output controllers twice.
- **DOF Tester**: Tables of a VPX emulator with the DOF plugin enabled are tested with libdof and the config of that
  emulator, like VPX plays them. The tester shows which DOF a table is tested with. Named table elements like `$Name`
  can't be tested with libdof.

### Media

  <img src="https://github.com/syd711/vpin-studio/blob/main/documentation/preferences/vpinplay.png?raw=true" width="600" />

- **VPinPlay Media Source**: The media library of [media.vpinplay.com](https://media.vpinplay.com) can be searched in the
  **Asset Manager** (wheels, logos, info, help, audio, topper and loading media). Enter your personal API key under
  **Preferences → Media Sources → VPinPlay Media** to enable it.
- **Download Progress**: Media downloads in the **Asset Manager** show their progress instead of an endless progress bar.
- **Asset Manager**: Disabled media sources are no longer listed in the source selection.

### Other Changes

- **VPS Auto-Match**: The table script is used too (ROM, VR room, physics, credited authors and version), so tables with
  the same name and the version of a table are detected more reliably, especially if the filename contains no version.
  Already imported tables do not have to be scanned again, their script is read with the next auto-match.
- **Splash Screen**: The Studio starts with one of 16 new pinball photos, taken by Stefan Ulrich.

### Fixes

- Move/Copy table: the parent ROM of a clone ROM (e.g. `afm_113.zip` for `afm_113b.zip`) was not copied into
  `pinmame/roms`, so the table did not start. The same applies when the shared ROM is copied next to a table.
- Move/Copy table: the shared `VPReg.stg` with the scores of all tables was copied into the `user` folder of the table.
  Only the entries of the table are copied now, also for tables that only save settings with the script.
- Table scan: of several scripts a table loads with `ExecuteGlobal GetTextFile(..)` only the last one was kept, so
  the validation of missing scripts did not check the others. It now also finds scripts in the `scripts` and `user`
  folder of VPX 10.8.1/10.9 tables, as VPX does.
- Media download: a failed download deleted the existing media file and was not reported.
- Media download: an interrupted FTP transfer of PinballX media was installed as an incomplete file.
- Table upload: audio files of a `medias` folder were installed as music, `.webp` and `.f4v` files were ignored.
- Table upload: cloning a table located in a subfolder without creating a new one lost the folder in the game file name.
- Standalone mode: media captured with the built-in frontend of VPX was not found if the table file and its folder have
  different names.
- B2S Pro server: `.res` files created by the Studio had the wrong version header, so the backglass and background
  positions were swapped when the background was active. Save the screen settings of affected tables again to repair them.
- Percentages in `ScreenRes.txt` and `.res` files (e.g. `100%`) were read as 0 and overwritten with 0 on save. They are
  converted to pixels now and kept for unchanged values. The bulk conversion skips them, as they adapt to the screen.

