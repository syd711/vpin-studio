## Release Notes 6.1.1

- **Animated Wheels and Logos**: WebM videos downloaded for the wheel or logo screen are converted into animated PNGs
  (`.apng`), as the frontends only support images there. The transparency is kept, larger videos are scaled down to
  512 pixels and 30 frames per second.
- **Table Importer**: Tables without a table information file (`.info`) or without a known VPS id in it are matched
  with VPS automatically, like the **Auto-Match** action. Tables with one keep using its values and VPS id.
- **Table Upload**: The VPS id of the `.info` file of an archive in the VPX 10.8.1/10.9 file layout is no longer
  replaced by the auto-match of the file name. The table is linked with it, the auto-match only adds the table version
  and the table data is filled from this VPS table.
- **Bulk Importer**: Media in table folders of VPX 10.8.1/10.9 (e.g. `Twister (Sega 1996)/medias/bg.png`) is matched by
  the `.info` file of the folder: its VPS id is an exact match, otherwise its title is compared like a file name.
- **Nixie and ScoreView Layouts**: The `.nix` and `.scv` layout files of the VPX 10.8.1/10.9 Nixie and ScoreView plugins
  are installed from table archives (named after the table file) and included in table backups. They are restored with
  the table file. They can also be uploaded on their own: by drag and drop or, for VPX 10.9 emulators, with the new
  **Upload .nix File** and **Upload .scv File** entries of the upload menu.
- **ScoreView Media**: VPX 10.9 has a single score window and its frontend only shows `(ScoreView)` media there, the
  `(DMD)` and `(FullDMD)` types are ignored. Copies into the `medias` folder of a table write the FullDMD media as
  `(ScoreView)` (the DMD media if there is no FullDMD media). In Standalone mode the DMD screen is the score view: it
  also lists the `(FullDMD)` and `(DMD)` files, recordings of the full DMD and the FullDMD media of restored backups are
  saved as `(ScoreView)` media.
- **Standalone Recordings**: The playfield, backglass, DMD and topper are recorded at the position of the Playfield and
  the floating Backglass, ScoreView and Topper windows of VPX 10.9 (display, fullscreen mode, position and size of
  `VPinballX.ini`). The `screenres.txt` of B2S is still used for VPX 10.8 and the older settings of VPX 10.8.1 builds,
  and for windows that are disabled or embedded in the playfield. The topper can be recorded in Standalone mode now.
  The full DMD is recorded as DMD screen, its recorder settings have to be set again for this screen.
- **Fixes**:
  - **Server Update**: The update failed with "Server update failed, restart the server and client and try again." when
    the archive of an earlier update attempt was still in the installation folder.
  - **VPS Updates**: Every VPS database update reported all tutorials of the tables as "Tutorial Added" again.
  - **VPS Updates**: The VPS tables view showed the update indicator for asset types that are switched off in the VPS
    preferences (e.g. tutorials) and for tables with "Ignore VPS Updates". It also showed the asset columns of these
    preferences instead of the "Visible Table Columns" selection. Sorting the VPS column of the table overview only counts
    the updates that are shown.
  - **Missing Assets Filter**: The filter of the table overview and the media recorder did not list tables with missing
    media if they had another validation issue first (e.g. a missing ROM or backglass).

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

