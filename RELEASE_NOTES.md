## Release Notes 6.0.6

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

### B2S Pro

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

### Fixes

- Table upload: audio files of a `medias` folder were installed as music, `.webp` and `.f4v` files were ignored.
- Table upload: cloning a table located in a subfolder without creating a new one lost the folder in the game file name.
- Standalone mode: media captured with the built-in frontend of VPX was not found if the table file and its folder have
  different names.
- B2S Pro server: `.res` files created by the Studio had the wrong version header, so the backglass and background
  positions were swapped when the background was active. Save the screen settings of affected tables again to repair them.
- Percentages in `ScreenRes.txt` and `.res` files (e.g. `100%`) were read as 0 and overwritten with 0 on save. They are
  converted to pixels now and kept for unchanged values. The bulk conversion skips them, as they adapt to the screen.

---


## Release Notes 6.0.5

- **Move/Copy Table**: The `medias` folder option copies all frontend media of the table. Without a frontend media folder
  on the target emulator, a move removes the original media afterwards.
- **Table Importer**: Media of a table's `medias` folder can be imported into the frontend together with the table.
- **Rename Table Folders**: The **Table Data** dialog can rename the folder of a VPX table, including the files named
  after it.
- **Table Upload**: The dialog shows the full target path and suggests subfolder names.
- **VPX 10.8.1/10.9 Table Folders**: The `pinmame` folder of a table is always created with `roms` and `nvram`.
- **Media Recorder**: Screen previews are only paused while the screens are captured.
- **Wake-on-LAN**: The server reports its MAC address, so Wake-on-LAN also works on macOS and across subnets.
- **macOS Startup**: Saved connections are checked before localhost.
- **Fixes**:
  - Connection manager: the stored MAC address of a cabinet was removed again.
  - macOS update: the Studio was not restarted after the update.
  - VPS auto-fill: tags were duplicated when a VPS match was applied again.
  - Table upload: Future Pinball tables were put into the subfolder configured for VPX tables.
  - PinballX, PinballY and Standalone: a renamed table lost its Studio data on the next server start.

---


## Release Notes 6.0.4

- **VPX 10.8.1/10.9 Table Files**: The `.info` file and the Nixie/ScoreView layouts (`.nix`, `.scv`) of a table are
  deleted together with the table and removed from the source after **Move/Copy Table**; a `.info` file named after the
  table folder is kept while other tables of the folder still use it. Renaming the table file renames its `.nix` and
  `.scv` files too.
- **Connection Manager**: Faster refresh, each cabinet is listed once and **This PC** is always shown when its server runs.
- **Wake-on-LAN**: A woken cabinet is shown as online as soon as it has started.
- **Cabinet Switch**: The settings menu offers **This PC** to switch back from a remote cabinet.
- **New Emulator Table Import**: When a VPX or Future Pinball emulator is created, or its games folder is changed, and
  the folder contains tables that are not imported yet, the **Table Importer** opens right away.
- **VPX 10.9 Settings & Folders**: The **Visual Pinball** tab of the **System Manager** shows which `VPinballX.ini` VPX
  reads, where it looks for ROMs, ALT sound, colorization, PUP packs and DOF config, and the tables whose files VPX
  10.9 does not find (e.g. ALT sound only in `VPinMAME/altsound` without `[Plugin.AltSound] Folder`). Invalid PinMAME
  and PUP folders are also shown in the **Emulators** tab.

  <img src="https://github.com/syd711/vpin-studio/blob/main/documentation/components/vpx-settings-check.png?raw=true" width="800" />

- **VPX 10.9 Settings Location**: The `-PrefPath` and `-Ini` options of the launch script are respected, as are the
  plugin folders of `VPinballX.ini` (`PinMAMEPath`, AltSound `Folder`, `SerumPath`, `VniPath`) when looking for ROMs,
  NVRAM, ALT sound and colorization files.
- **Fixes**:
  - Table importer: Future Pinball emulators were missing in the emulator selection.
  - Connection manager: the delete button could show up on the wrong connection.
  - Connection manager: connecting to an offline cabinet did nothing.
  - Server installation: waited forever if the server did not start.

---


## Release Notes 6.0.3

- **VPX 10.9 Emulator Template**: New **Visual Pinball X 10.9** option in the **New Emulator** dialog, following the
  [PinUP Popper VPX 10.9 setup](https://www.nailbuster.com/wikipinup/doku.php?id=vpinball109): `VisualPinball109` folder
  next to the existing VPX installation, `VPinballX_BGFX64.exe` launched with just `-play`, the same media folder as the
  existing VPX emulator, no "Keep Displays" and no ROM folder (10.9 reads ROMs from the table folder).
- **Table Data Manager Read-Only Mode**: While PinUP Popper is running, the **Table Data Manager** opens read-only
  everywhere (e.g. **Statistics**, competitions). From **Library → Tables** the "frontend is running" warning offers
  **Open Read-Only** besides stopping the frontend, so the data of a table can be checked without interrupting Popper.
- **Release Notes**: New release notes dialog with a version list, the changes as cards and the fixes as check list.
  Older release notes, including their screenshots, are still shown.
- **Alternate Backglasses**: **Move/Copy Table** copies all backglass versions of a table (`.directb2s` and `.B2SPro`,
  incl. alternates like `Table (1).directb2s`), named after the target table. Before, only the active backglass was
  copied, while a move deleted all versions at the source. Backups already contained all versions; a restore now
  installs all of them instead of keeping only one.
- **VPinPlay Media Source**: The media library of [media.vpinplay.com](https://media.vpinplay.com) can be searched in the
  **Asset Manager** (wheels, logos, info, help, audio, topper and loading media). Enter your personal API key under
  **Preferences → Media Sources → VPinPlay Media** to enable it.
- **VPS Auto-Match**: The table script is used too (ROM, VR room, physics, credited authors and version), so tables with
  the same name and the version of a table are detected more reliably, especially if the filename contains no version.
  Already imported tables do not have to be scanned again, their script is read with the next auto-match.
- **Asset Manager**: Disabled media sources are no longer listed in the source selection.
- **Fixes**:
  - A failed media download deleted the existing media file and was not reported.

---

## Release Notes 6.0.2

- **Table Upload**: The VPS match of a new table is marked as guessed; replace/clone shows the mapping of the existing table.
- **Backglass Frames**: The `.res` frame (`_Frames` folder) is handled together with the table (move, copy, clone, rename, delete, backup).
- **Standalone Mode Media**: Table media support for the VPX "zero install" layout (`medias/` next to the table, thanks to @bca3244, #1134).
- **Highscore Cards in Standalone Mode**: The "Highscore Cards" preferences are now available, so the cards can be saved.
- **Disabled Emulators**: Emulators disabled in the frontend and their tables are listed (marked as disabled), highscores are tracked too.
- **VPX 10.8.1/10.9 Uploads**: Tables uploaded into their own folder get a per table `pinmame` folder for ROM and NVRAM.
- **VPX Crash Report**: If VPX crashes after a launch from Studio, an alert shows the reason, the crashed module and the `crash.txt` location.
- **Achievements Live Tracking**: A score-server plugin that does not match the installed VPX version (e.g. after a 10.9 update) is uninstalled automatically, it crashed VPX on every table start.
- **Media Recorder**: Screen previews are paused while recording.
- **DOF Tester**: The test duration is set per toy and remembered per toy type (shakers and beacons default to 2000 ms).
- **Challenges**: VPin Mania and WOVP challenges sync hourly; use **Reload** for an immediate sync.
- **Logging**: VPin Mania ids and challenge sync traffic are no longer logged, recorder output only for failed recordings.
- **Fixes**:
  - Move/copy media when the target emulator has no media folder.
  - Serum `.cROMc` validation for ROM aliases.
  - Future Pinball and other non-VPX tables were missing in the MCP table tools.
  - VPin Studio froze on frontend restart.

---

## Release Notes 6.0.1

- **Windows Snap**: The VPin Studio window now works with the native Windows window management: dragging the title bar
  to a screen edge or corner snaps it (maximized at the top edge), Win + Arrow keys, Snap Layouts on the maximize button
  (Windows 11), a double click on the title bar and tools like FancyZones.
- **Table Upload**: The upload dialog can now be resized (minimum width 1000 px) and remembers its size.
- **WOVP**: Fixed the challenge sync failing on the new "KO Battle Royale" challenges, they are shown as KO tournaments.
- **Move/Copy Table**: The dialog can now be resized and remembers its size, its content scrolls when it does not fit.
- **VPX 10.9 Support**: The **Move/Copy Table** dialog follows the [Transitioning to 10.9 guide](https://github.com/dekay/vpinball-wiki/wiki/Transitioning-to-10.9-from-a-10.8-Install),
  see the [VPX 10.8.1 Migration](https://github.com/syd711/vpin-studio/wiki/VPX-10.8.1-Migration) wiki page.
  - **Highscores**: Read from `user/VPReg.ini` (incl. reset, backup, restore); EM highscore files are found in the `user` folder too.
  - **ROM aliases**: Written into `pinmame/alias.txt` of the table folder (VPX 10.9 ignores `VPMAlias.txt`) and resolved from there.
  - **Moving tables**: The `.vbs`, `.nix` and `.scv` files and all other files of 10.8.1 table folders are moved along.
  - **New options**: Copy the media into the `medias` folder of the table, copy the coin door settings (`VPMKeys.vbs`).
  - **Setup hints**: The dialog lists the steps left to do by hand on the target (plugins, PUP packs, DMD, colorizations, PINemHi).
  - **ALT sound**: Packages in `pinmame/altsound` of a table folder are found too.


--- 


## Release Notes 6.0.0

### New Design

VPin Studio comes with a completely new look. A new design system brings consistent colors, typography and
components to the whole application.

- **Revamped UI**: All dialogs, components, sections and navigations have been reworked for a cleaner and more
  consistent appearance.
- **Improved progress views**: Long-running operations show clearer and more informative progress.
- **Enhanced UX**: Many small improvements make everyday workflows faster and easier to use.
- **Scalable font size**: Make the text larger or smaller with Ctrl +/Ctrl − (Ctrl+0 resets it) or in "Preferences →
  Client Settings". Icons, the navigation and the toolbars scale along.
- **Color themes**: Choose between Dark, Midnight, OLED Black, Graphite and Light in "Preferences → Client Settings".

### Achievements

The **VPX Achievement Watcher** is now built into VPin Studio. The new **Achievements** section replaces the
Dashboard. A huge shoutout to @Solters for building the original tool and helping with this migration!

- **Tracking**: Achievements are evaluated from the NVRAM audits after every game of a ROM-based table: 120+ global
  achievements, rule sets for 1,500+ ROMs. Optional live tracking for VPX 10.8.1 (score-server plugin).
- **Views**: Overview, Tables, Badges and Leaderboards tabs with levels, 33 badges, per-table progress, rarity and
  played games with session highlights.
- **Players**: New "Track achievements" option (on by default). All tracked players are credited for a game,
  multiplayer games only count towards global achievements.
- **Notifications and Pause Menu**: Pop-ups for unlocks, badges and level-ups and a new "Achievements" pause menu
  entry (both can be switched off).
- **VPin Mania**: Achievements are synced to your VPin Mania account for the cloud rank and leaderboards.
- **Migration**: Existing Achievement Watcher data can be imported in "Preferences → Achievements", see the
  [migration guide](https://github.com/syd711/vpin-studio/wiki/Achievements#migration-from-the-achievement-watcher).

### AI Assistants (MCP)

The VPin Studio Server can offer an **MCP (Model Context Protocol)** endpoint, so AI assistants like Claude can
answer questions about your cabinet, e.g. "Which tables have no ROM?" or "Why are my scores not submitted to iScored?".

- **Setup**: Enable it in "Preferences → AI Assistants (MCP)" (off by default), the page shows the command to add
  the cabinet: `claude mcp add --transport http vpin-studio http://<cabinet>:8089/mcp`
- **Content**: Table search, details, highscores and assets, all competition types with an iScored check, and the
  VPin Studio wiki for "how do I…" questions.
- **Read-only mode**: On by default. When switched off, the assistant can also change, launch and delete tables and
  manage competitions, players (including their avatars), backglass settings and install backglasses from a download link (it asks before deleting anything).
- Like the REST API, the endpoint has no password: everyone in your network can use it while it is enabled.

### Highscores for Stern SPIKE Tables

VPin Studio can now read the highscores of **Stern SPIKE-1** tables, based on the
[PinRead](https://github.com/buffdriver/PinRead) project. Big kudos to @buffdriver for figuring out these formats and
sharing the work!

- **New tables**: Ghostbusters, Game of Thrones, KISS, Pabst Can Crusher and Whoa Nellie! Big Juicy Melons
  (ROMs `gbust_117`, `gbust_117h`, `got_137`, `got_137h`, `kiss15_141`, `kiss15_141h`, `pabst_101`, `wnbjm_155`).
- **Less dependent on PINemHi**: 23 more ROMs, e.g. The Walking Dead, AC/DC and Iron Man, can now be read without
  PINemHi, so their highscores are also available on systems other than Windows.

### DOF Tester (Experimental)

The new **DOF Tester** fires the toys of your cabinet without starting a table. This feature is **experimental**,
please report any issues.

- **Toys per table**: Shows which tables are part of your DOF config and which toys they use.
- **Test**: Fires a toy for up to 2 seconds. DOF only supports table events, so other toys may react too. They are
  listed next to the toy.
- Requires Windows and a valid DOF installation folder in the DOF settings.

### Changes

- **Backglasses**: Fixed lost animation settings, broken rename/activate/delete for Zen and subfolder tables and the
  ScreenRes writer. The Backglass Manager opens faster.
- **Competitions**: Highscore resets of WOVP and VPin Mania competitions are applied only once. The WOVP telemetry log
  of patched tables is sent along with submitted scores.
- **Controller Bindings**: The pause, overlay, screenshot, reset, recording, VR toggle and switch player keys can be
  set to "Press Twice", so they only react when pressed twice in a row, e.g. to avoid an accidental reset. The double
  press interval is configurable. An open pause menu is still closed with a single press, see the
  [wiki](https://github.com/syd711/vpin-studio/wiki/VPin-Studio-Preferences#press-twice).
- **WOVP accounts**: The WOVP API keys belong to the VPin Studio players now: enter them in "Preferences → World of
  Virtual Pinball" or in the player dialog. The pause menu shows the player names and submits with the selected player's
  key, the preferences show the WOVP account of each key. A single existing key is assigned to the default player,
  several keys to the players whose names match the WOVP accounts; keys that cannot be matched are listed in the
  preferences to be assigned manually.
- **Discord**: Fixed the ignored "Bot commands enabled" toggle and allow list, case-sensitive `/hs` and `/find`,
  dropped long replies and duplicate highscore posts. Changing the bot token keeps the server and channels.
- **DMD**: Fixed a lost or overwritten DmdDevice.ini (comments are kept now), empty DMD positions after restoring or copying
  tables, incomplete 7z/RAR DMD packs and resized DMDs in the position dialog.
- **DOF**: Fixed the ignored sync interval and lost configs after failed downloads. MSI installations are detected.
- **DOFLinx**: Fixed restarts, updates while DOFLinx is running and the "Edit DOFLinx.INI" confirmation.
- **Export API**: CSV follows RFC 4180, downloads are `.csv` instead of `.xls`, the `filepath` parameter was removed.
- **Highscore Cards**: Fixed template import, template deletion and wheel generation.
- **Java Runtime**: The bundled Java runtime can be updated without a reinstall ("Preferences → Help & Support").
- **Logs**: All log files are written into the `logs` subfolder.
- **Media Recorder**: Failed recordings are no longer saved, in-game recordings start immediately and cancelling one
  no longer kills the game.
- **Notifications**: Fixed notifications stopping after a failed one, "new highscore" floods on the first scan and
  toasts on top of a starting table.
- **Overlay**: New "Test Overlay" button. Settings apply without a server restart, the selected overlay screen is
  used, the overlay hides on table launch and frontend exit and no longer blocks the idle shutdown.
- **PinVol**: Fixed volumes saved to or deleted from the wrong table, lost and reverted volume changes and "Apply
  Defaults". Renamed tables keep their volume.
- **Players**: Removed the "Discord Players" tab.
- **Playlist Manager (PinUP Popper)**: Playlists can be nested and reordered by drag and drop. Playlists with
  children can be deleted, deleting a playlist also deletes its media.
- **System Manager**: VPX updates per emulator (new emulator selection), the overview shows the version of every VPX
  emulator, downloaded component archives are cached.
- **Table Cache**: Fixed stale highscores and race conditions, fewer full reloads.
- **Table Issues**: Clicking the status icon in the table overview opens a popover that lists the table's issues
  with a short explanation each and actions to fix them, e.g. open the asset manager, the media recorder, the script
  editor or the matching sidebar section or preferences page. Missing screen assets are grouped.
- **Table Deletion**: The dialog only offers the options that apply to the emulators of the selected tables.
- **Text Editor**: Fixed encoding and line ending losses, added conflict detection, search/replace and an
  unsaved-changes check.
- **Uploads**: Uploading and unpacking tables, media and other game assets shows the real progress.
- **VPinMAME**: ROM options changed during a game (F1 menu) now refresh the table validation.
- **VPX 10.8.1**: The table information file (`<table>.info`) is written from the table details and the VPS link.
- **VPXZ**: Packages are written safely, install progress and errors are shown, backglass and ALT color can be
  included. Removed the HTTP source.
- **VR Mode**: Fixed lost or stuck desktop launch scripts and ini files when toggling VR mode.
- **Webhooks**: Fixed player webhooks and the ignored "Enabled" flag and event types. New "Send Test" button with
  delivery status, selectable HTTP method and custom headers, more data in the payload.
