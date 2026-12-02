## Release Notes 6.0.0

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
- **Playlist Manager (PinUP Popper)**: 
  - Playlists can now be nested by drag and drop: drop a playlist onto another one to make it a child playlist, or onto the upper/lower edge of a playlist to reorder it.
  - Playlists with child playlists can now be deleted. The child playlists are deleted too, so a second confirmation is required.
  - Deleting a playlist now also deletes its media files.
