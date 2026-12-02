## Release Notes 5.8.0

### New Design

VPin Studio comes with a completely new look. A new design system brings consistent colors, typography and
components to the whole application.

- **Revamped UI**: All dialogs, components, sections and navigations have been reworked for a cleaner and more
  consistent appearance.
- **Improved progress views**: Long-running operations show clearer and more informative progress.
- **Enhanced UX**: Many small improvements make everyday workflows faster and easier to use.

### Achievements

The **VPX Achievement Watcher** is now built into VPin Studio. The new **Achievements** section replaces the
Dashboard. 

A huge shoutout to @Solters for building the original tool and helping with this migration!

- **Automatic tracking**: Achievements are evaluated from the NVRAM audits after every game of a ROM-based table.
  More than 120 global achievements plus generated achievements for every supported ROM. Rule sets for more than
  1,500 ROMs ship with the release.
- **Overview, Tables, Badges and Leaderboards tabs**: player level and prestige, achievements closest to
  unlocking, per-table progress, 31 badges (one can be shown next to your name), global and per-table
  leaderboards with rarity information.
- **Players**: The player dialog has a new "Track achievements" option (on by default). All tracked players of
  the cabinet are credited for a game. Multiplayer games only count towards global achievements.
- **Played games**: Shows the tracked games of a table with session highlights and the unlocks of each game.
- **Notifications**: Pop-ups for achievements, badges and level-ups (can be switched off in the Notifications
  preferences).
- **Pause menu**: A new "Achievements" entry shows the table progress, the last game and the next achievements
  (can be switched off in the Pause Menu preferences).
- **VPin Mania**: Achievements are synced to your VPin Mania account and power the cloud rank and
  leaderboards. The cabinet must be registered for VPin Mania for the cloud features.
- **Migration**: Existing Achievement Watcher data (cloud Player ID + Recovery Key, or a local Watcher
  installation) can be imported in the new "Achievements" page of the preferences. See the
  [migration guide](https://github.com/syd711/vpin-studio/wiki/Achievements#migration-from-the-achievement-watcher).
- **Live tracking (optional, VPX 10.8.1)**: When enabled, VPin Studio installs a score-server plugin for VPX that
  checks achievements while you play and records your best ball.

### AI Assistants (MCP)

The VPin Studio Server can now offer an **MCP (Model Context Protocol)** endpoint, so AI assistants like Claude can
answer questions about your cabinet, e.g. "Which tables have no ROM?", "Which tables use the PUP pack X?",
"Why are my scores not submitted to iScored?" or "How do I set up an offline competition?".

- **Preferences**: Enable the endpoint in the new "AI Assistants (MCP)" page of the preferences. It is disabled by
  default. The page shows the endpoint URL and the command to add the cabinet to Claude Code:
  `claude mcp add --transport http vpin-studio http://<cabinet>:8089/mcp`
- **Tables**: Search tables by name, ROM, emulator, tag, PUP pack, backglass / PUP pack / ALT sound / ALT color,
  missing frontend media, validation issue, disabled state or VPS updates. Table details, highscores and all assets
  of a table (table files, ROM, NVRAM, backglass versions, PUP pack, ALT sound, ALT color, DMD, music and the frontend
  media of every screen).
- **Competitions**: All competition types (offline, iScored, World of Virtual Pinball, VPin Mania challenges) with
  their scores, plus an iScored check that shows per game room whether it accepts score entries and which games are
  linked with which tables.
- **Documentation**: The assistant searches the VPin Studio wiki to answer "how do I…" questions and links the pages.
- **Read-only mode**: On by default, the assistant can then only look up data. When switched off, it can also
  enable or disable tables, update ratings, tags and notes, launch tables, delete tables or backglasses, create,
  finish and delete offline competitions, add or remove iScored game rooms and synchronize competitions. The
  assistant is told to ask for confirmation before deleting anything.
- Like the REST API, the endpoint has no password, so everyone in your network can use it while it is enabled.

### Changes

- **Java Runtime Updates**: The Java runtime bundled with VPin Studio can now be updated without a reinstall
  (Windows, Linux and macOS). "Preferences → Help & Support" shows the runtime of the server and the client, and an
  update button becomes available as soon as a newer runtime is published. The runtime is downloaded, verified and
  installed with a restart.
- **Players**: Removed the "Discord Players" tab. The players view now only shows the built-in players.
- **System Manager**: The Visual Pinball updates tab has a new emulator selection when multiple VPX emulators are
  configured. Release checks, simulations and installations as well as the "VPinballX.ini" button work on the
  selected emulator, so every VPX installation can be updated separately.
- **System Manager**: The overview lists the installed version of every configured VPX emulator.
- **Overlay**: The overlay preferences have a new "Test Overlay" button that shows the overlay on the cabinet for
  10 seconds.
- **Overlay**: Changes to the overlay settings are applied the next time the overlay is shown, a server restart is
  no longer needed. The overlay is now shown on the selected overlay screen (it was always shown on the primary
  monitor before), and an unplugged overlay screen falls back to the primary monitor.
- **Overlay**: The overlay is hidden when a table is started without a key press (e.g. from the Studio) or when the
  frontend is closed. It can still be opened during a game with the overlay key.
- **Overlay**: The overlay shown on startup no longer prevents the idle shutdown of the cabinet.
- **Overlay**: An external page is unloaded when the overlay is hidden, so its videos or audio stop playing. URLs
  without "https://" are loaded too.
- **Text Editing**: Fixed and improved the embedded text editor.

---

## Release Notes 5.7.3

### Changes

- **Playlist Manager (PinUP Popper)**: 
  - Playlists can now be nested by drag and drop: drop a playlist onto another one to make it a child playlist, or onto the upper/lower edge of a playlist to reorder it.
  - Playlists with child playlists can now be deleted. The child playlists are deleted too, so a second confirmation is required.
  - Deleting a playlist now also deletes its media files.

---


## Release Notes 5.7.3

### Changes

- **Critical Bugfix: Deleting a table could delete the complete tables folder.**
  - **Since version 4.1.0**, the DMD folder of a table is read from the table script (FlexDMD/UltraDMD "ProjectFolder"). If a script set this to the current folder (e.g. `"."`), deleting the table with the DMD option enabled deleted the whole tables folder, and with it the other tables. Up to 5.6.x this was a permanent delete, since 5.7.0 the folder was moved to the recycle bin, but deleted permanently if that failed (e.g. because a file was in use).
  - The DMD folder is now only deleted when it is a subfolder below the table file and does not contain any table files.
  - The same protection was added for ALTSound, ALT color and music files, whose folders and file names are also derived from the table script or ROM name. A music pattern like `"*.mp3"` no longer matches all files of the music folder.
  - On Windows, files are no longer deleted permanently when moving them to the recycle bin fails. The deletion is skipped instead.
  - Resources that are still used by other tables (ROM, nvram, PUP pack, DMD folder, ALTSound, ALT color, music, MAME cfg, backglass, ini files, etc.) are no longer deleted. This applies especially to VPX 10.8.1/10.9 tables located directly in the tables folder, where the "altsound", "serum", "vni", "music" and "pinmame" folders are shared by all of these tables.
  - Table folders are only deleted when they are a subfolder of the tables folder and no other table is located in them.
- **Critical Performance Fixes**: Fixed one remaining CPU performance issue caused by the maintenance mode screen loader.
- **VPX 10.8.1/10.9**: 
  - Fixed ALT color files in the shared VPinMAME "altcolor" folder not being detected for tables in the per-table folder layout, which caused false "ALT color missing" validation errors.
  - Fixed highscores of nvram based tables not being read when VPinMAME is not installed inside the VPX installation folder, unless a "pinmame\nvram" folder was created next to the table.

--- 

## Release Notes 5.7.2

### Changes

- **Critical Performance Fixes: Applied performance fixes to the server while tables are played: highscore card on table launch, emulator process detection, highscore monitoring, input handling, pause menu and the server's JVM settings.**
  - **Since version 5.1.8**, the server checked every 5 seconds whether an emulator is running, even when the highscore monitoring was disabled. Every check scanned all system processes multiple times, causing CPU load while tables are played. The check is now only done when highscore changes are pending, and the emulator detection itself is much faster.
- **VPX 10.8.1/10.9**: 
  - Fixed highscores, NVRAM and ROMs not being found for tables in the per-table folder layout when VPX/VPinMAME still writes into the shared folders (user folder, VPReg.stg, VPinMAME nvram/roms).
  - Fixed calculation of the active backglass when used with 10.8.1.
  - Fixed the DMD Position dialog not reading or changing the DMD type (e.g. switching to alphanumeric) for VPX 10.8.1 tables. 
  - Fixed the emulator validation reporting "no games found" for VPX 10.8.1 installations. Subfolders are now included in the check.
  - Fixed the folder buttons of the table sidebar (highscore, directb2s, POV, DMD, PUP pack, ALT sound, ALT color) opening the wrong folder or nothing at all for tables in the per-table folder layout. 
  - The "Open script in Visual Pinball X" button of the table sidebar now starts the VPX executable configured for the emulator, or the first existing VPX build (e.g. BGFX or GL), instead of always using "VPinballX64.exe".
- **Table Data Manager**: Fixed drop-down fields (e.g. Custom2, Custom3, Alternative Launcher) keeping the previous table's value when switching to a table where the field is empty.
- **Backups**: All columns of the backups table are now sortable.
- **Backglasses**: 
  - Fixed deleting the backglass from the table sidebar removing the wrong file when a table had both a .directb2s and a .B2SPro backglass. Only the active backglass file is deleted now, all other versions are kept.
  - Fixed the B2STableSettings.xml getting corrupted when settings were saved concurrently. The file is no longer overwritten when it cannot be read, so the settings of other tables are not lost.
- **Pause Menu**: Removed the "Expert Mode" from the button binding dialog. Buttons are now only bound with "Bind Key". Existing bindings are kept.
- **Overlay**: Removed the overlay design "Recent Highscores / Player Ranking / Offline Competitions / Online Competitions" from the overlay preferences, as online competitions are no longer supported. Overlays that used this design are switched to "Recent Highscores / Player Ranking / Offline Competitions".

Thank you to @Buffdriver, @wrique, @YabbaDabbaDoo and @gonzonia!

---


## Release Notes 5.7.1

### Changes

- **Move/Copy Table**: 
  - The frontend metadata of the table (manufacturer, year, rating, notes, tags, custom fields, …) is now copied too.
  - Fixed frontend media not being copied when the table kept its game name, which caused the media to be deleted on a move. Media is now only deleted after it has been copied, and multiple media items of a screen no longer overwrite each other.

---

## Release Notes 5.7.0

### Changes

- **World of Virtual Pinball**: 
  - Added the context menu actions **Add WoVP Telemetry…** and **Remove WoVP Telemetry…** to the table overview. The telemetry is required for WoVP challenges: it adds two timers and a logging script to the selected VPX tables without affecting gameplay. Optionally, a backup of the original table (.vpx.bak) is created. The actions are only shown when the WoVP integration is enabled.
  - Added the option **Auto-patch competed tables with WOVP telemetry** to the "Subscription Settings" of the WoVP preferences (enabled by default). The WoVP synchronization adds the telemetry to the tables of the active challenges and removes it again once a table is no longer competed. A backup of the original table (.vpx.bak) is created before a table is modified, and tables that are currently played are skipped until the next synchronization.
- **Move/Copy Table (10.8.1 Migration)**: Added support for the VPX 10.8.1 file layout, based on the detected version of the target emulator. Tables moved to VPX 10.8.1 get their own folder with all table files except the frontend media (ROM, NVRAM, highscores, ALT sound/color, PUP pack, music). Tables moved to VPX 10.8.0 or older have these files placed into the shared VPinMAME folders. Frontend media stays in the PinUP Popper media folders, as Popper does not support the new structure yet. See [VPX 10.8.1 Migration](https://github.com/syd711/vpin-studio/wiki/VPX-10.8.1-Migration).
- **Media Bulk Importer**: Added the fullscreen loading video check of the Asset Manager. When PinUP Popper is used and an imported landscape video is the only loading video of a table, the importer asks once after the import whether a blank video should be added for these tables. 
- **Localization**: Added a lot of missing translation, especially for tooltips and progress dialogs.
- **Competitions**: Removed Discord competitions and Discord subscriptions.

### Bugfixes

- **Competitions / VPin Mania Challenges**:
    - The challenges view now loads the challenges via the server, which synchronizes them first. The view shows exactly the table that has been assigned to a challenge (and so is part of the challenge playlist), and the issues of challenges without a matching table. Opting in or out of challenges is applied to the tables immediately.
    - Only tables with the exact table version of a challenge are assigned to it, as scores of other versions do not count for the challenge. If only another version is installed, the challenges view shows that table with a warning, but it is not part of the challenge playlist.
- **Backglasses / .res File Generator**: Fixed frame images of different tables overwriting each other when they had the same filename. Uploaded frames were stored under their original filename in the shared "_Frames" folder, so every table using a frame with that name showed the frame uploaded last. Uploaded frames are now stored with the table name as prefix. Re-select the frame and regenerate the .res file of affected tables.
- **Competitions / VPin Mania Challenges**: 
  - Fixed new challenges not showing up in the challenge playlist until the server was restarted. The server only synchronized the challenges on startup, so challenges started afterwards had no table assigned. The challenges are now synchronized every 5 minutes and whenever the challenges view is opened.
  - Fixed the highscore of a challenge table being reset again when the table was re-matched to the challenge, e.g. after it had been disabled. The highscore is now only reset once per challenge.
  - Fixed WoVP challenges not being synchronized completely. When a challenge matched a table whose VPX file did not exist anymore, the synchronization stopped and all following challenges were skipped. Tables with missing VPX files are now ignored for the matching, and a failing challenge no longer stops the synchronization of the others.
- **VPF/VPU Login**: Fixed security issue that the password for the VPU and VPF sites were not stored/transferred encrypted. 