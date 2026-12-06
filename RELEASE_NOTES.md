## Release Notes 6.0.1

- **Windows Snap**: The VPin Studio window now works with the native Windows window management: dragging the title bar
  to a screen edge or corner snaps it (maximized at the top edge), Win + Arrow keys, Snap Layouts on the maximize button
  (Windows 11), a double click on the title bar and tools like FancyZones.
- **Table Upload**: The upload dialog can now be resized (minimum width 1000 px) and remembers its size.
- **WOVP**: Fixed the challenge sync failing on the new "KO Battle Royale" challenges, they are shown as KO tournaments.
- **Move/Copy Table**: The dialog can now be resized and remembers its size, its content scrolls when it does not fit.
- **VPX 10.9 Support** The **Move/Copy Table** dialog has been extended based on the [Transitioning to 10.9 guide](https://github.com/dekay/vpinball-wiki/wiki/Transitioning-to-10.9-from-a-10.8-Install),
see the [VPX 10.8.1 Migration](https://github.com/syd711/vpin-studio/wiki/VPX-10.8.1-Migration) wiki page.
  - **Highscores**: Highscores of tables that save them via the script are now also read from the `user/VPReg.ini` file
    of VPX 10.9 (successor of `VPReg.stg`), including reset, backup and restore. Highscore text files of EM tables are
    also found in the `user` folder next to the table and in the tables folder.
  - **ROM aliases**: VPX 10.9 ignores `VPMAlias.txt`. A moved or copied table gets its alias written into
    `pinmame/alias.txt` of its table folder, and VPin Studio resolves the aliases of this file too.
  - **Script override kept**: The `.vbs` file of a table was deleted when the table was moved. It is now moved along,
    like the Nixie (`.nix`) and ScoreView (`.scv`) layouts.
  - **Complete table folders**: When a table in the VPX 10.8.1 layout is moved, all other files of its folder (rule
    sheets, scripts, PinMAME memory maps and game definitions, …) are taken over before the folder is deleted.
  - **New option "Copy the media into the medias folder of the table"**: Copies the frontend media as
    `medias/(Type) name.ext` for the built-in frontend of VPX 10.9 (PinUP Popper keeps using its own media folders).
  - **New option "Copy the coin door settings"**: Shown when the `VPMKeys.vbs` of the target installation differs.
    VPX 10.9 still reads the coin door switches only from this file.
  - **Setup hints**: The dialog lists what has to be done by hand on the target: VPX plugins that are not enabled in the
    `VPinballX.ini` (PinMAME, B2S, PUP, Serum, VNI, AltSound), PUP pack screen setup, adding the DMD to the backglasses
    in the B2S plugin, PAC colorizations (not supported by the plugins), `DmdDevice.ini` positions and the PINemHi
    leaderboard (not supported by VPX 10.9).
  - **ALT sound**: ALT sound packages in `pinmame/altsound` of a table folder are found too.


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
