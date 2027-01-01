## Release Notes 6.5.0

### VR Profiles

- **VR Profiles**: Several sets of VR files can be created in "Preferences → VR", e.g. for another player height or for
  tables that need a lower quality. The active profile can be switched there and next to the "VR Mode" button in the
  toolbar. A table can have its own VR `.ini` file for every profile.
- **Use Current Settings**: "Use Current" saves the current `VPinballX.ini` or `DMDDevice.ini` of an emulator as its VR
  version, without a file upload. For VPX 10.9, only the VR and graphics settings are saved.
- **VPX 10.9 VR Settings**: VR and graphics settings you change while the VR mode is on are saved in the VR profile. They
  no longer change the desktop settings when the VR mode is turned off.
- **VR .ini Files**: VPX 10.9 reads the VR `.ini` file of a table itself now, the `.ini` files of the table are not
  renamed anymore while it is played in VR.

### Future Pinball

- **PinEvent Tables**: The backbox and the arcade mode of Future Pinball are disabled and DOFLinx is closed if VPin Studio
  starts a PinEvent table, so the backbox no longer covers the PUP pack. The settings are restored after the game. With
  PinUP Popper the custom launch parameter `PinEvent` is used, otherwise tables with a PUP pack are detected. This can be
  changed for every table in the table data of the sidebar.
- **DMD**: VPin Studio can start `dmdext.exe` together with Future Pinball tables, to show the DMD in a window or on a real
  DMD. It is enabled in "Preferences → Future Pinball", for all or for single tables.

### VPMU

VPin Studio supports [VPMU](https://github.com/VPMUnleashed/vpmu), which creates ROMs of newer machines, e.g. Stern SPIKE,
from the software of the manufacturer. ROMs are not included, you have to provide the software yourself.

- **Component**: VPMU is installed and updated in the new "VPMU" tab of the System Manager, on Windows and
  Linux (x64 and ARM64, glibc 2.38 or newer, e.g. Ubuntu 24.04).
- **Create ROM**: "Create ROM…" is available in the PinMAME section, the context menu and the ROM validations of tables
  VPMU has a ROM for, e.g. Ghostbusters. Select the image or update package of the machine, the ROM is saved in the ROM
  folder of the table.
- **Remote Clients**: The files can be uploaded to the cabinet when the ROM is created from another computer. The progress is
  shown, and the files are deleted there afterwards.
- **VPX Plugin**: The VPMU plugin of VPX 10.9 plays the ROMs PinMAME does not support. It is installed and enabled for
  all VPX 10.9 emulators together with VPMU, and updated with it. It can be removed for single emulators in "System Manager →
  Visual Pinball → Plugins".
- **SPIKE-2 Highscores**: Ranked highscores of 14 supported ROM versions are read from NVRAM. "Reset scores only" clears the
  ranked scores while keeping ROM settings, audits and specialist champions. Thanks to
  [buffdriver](https://github.com/buffdriver) for the contribution!

### Other Changes

- **Active Jobs**: The job button in the toolbar is highlighted while a job is running and shows its name, the percentage and a
  progress line.
- **Component Updates**: "Check for Updates" in the System Manager no longer opens a progress dialog. The state of each
  component is shown in the view, so the rest of the Studio can be used during the check.
- **Components on Linux**: The System Manager of Linux servers only shows Visual Pinball and VPMU. The other components, e.g.
  VPinMAME and the Backglass Server, only exist for Windows and are replaced by the plugins of VPX 10.9.
- **DOF Updates**: The releases are read from the original [DirectOutput](https://github.com/DirectOutput/DirectOutput)
  repository now, which has newer versions (3.3) than the `mjrgh` fork used before.
- **Media without a Media Folder**: For VPX 10.8.1+ emulators in PinUP Popper that have no media folder, the media of
  tables in their own folder is read from and written to the `medias` folder next to the table. This is for cabinets that
  use another frontend, e.g. the built-in one of VPX 10.9.
- **PinMAME Section**: The "Table ROM Settings" of the sidebar show the ROM file of tables that use PinMAME and if it
  is missing. The ROM file, the ROM alias and the NVOffset can be deleted there, and the header has a button to open the
  ROM folder.
- **PUP Packs on the ScoreView**: The recommended priorities for VPX 10.9 show the FullDMD screen of a PUP pack before the DMD
  image of the backglass and the plain DMD, which used to hide it. Use "Configure priorities…" in the "Display Windows" tab to
  apply them to an existing setup. For a single table, select "PUP pack" in "Backglass Manager → Score Display (Nixie)".
- **Renamed and Removed VPX Plugins**: The plugins of "System Manager → Visual Pinball" show "Renamed to Nixie" for the old "ScoreView"
  entry in the `VPinballX.ini` instead of "Not installed", and "Removed from VPX" for "PinUpEvents".
  The internal "vpx" entry is no longer listed.
- **Display Layout Files**: "Table Files" in the table data of the sidebar shows the `.nix` file of VPX 10.9 tables, e.g. after a
  table that includes one has been uploaded. The file can be uploaded, edited and deleted there, and the editor for the score
  display opens for tables without a backglass too.
- **Rename Folder on Replace**: "Rename folder to match the new version" in the upload dialog also renames the folder of a
  replaced VPX table, so it no longer contains an old version number. It is available if the table is the only one in its folder.
- **ROM and NVRAM of Uploaded Tables**: "Copy ROM and NVRAM into the table folder" can be deselected in the upload
  dialog, so new and replaced VPX 10.8.1+ tables in their own folder keep using the ROM and NVRAM of the shared VPinMAME
  folder. The default is set in the server settings and also used for imported tables.
- **Table Upload Dialog**: The dialog has a new layout. It shows what was found in the upload next to the options of the
  selected action (add, replace or clone), and tells why an option is not available. The target path is shown next to the
  upload button.
- **rom2altsound**: The tool that creates ALT sounds from ROMs is no longer part of VPin Studio, it is installed and updated in
  the new "rom2altsound" tab of the System Manager. The button in the ALT Sound section of the tables is only shown if it is
  installed. Existing installations are kept.
- **Several VPX Installations**: The number of updates and the status of Visual Pinball in the System Manager include all VPX
  emulators, e.g. a 10.9 installation next to 10.8, and are refreshed when new versions are found.
  VPX 10.9 no longer shows an older 10.8 release as latest version until the versions are fetched again.
- **Table Filters**: The new filter "Enabled" above the table list shows all tables that are not disabled.
- **VPX 10.9 on Linux**: The server detects the version of VPX on Linux, so the settings check, plugins, display windows and
  validations for VPX 10.9 are available there too.
- **VPX Plugin Updates**: Plugins with an update are highlighted in "System Manager → Visual Pinball → Plugins", with the
  installed and the latest version. A filter shows only these plugins, and the tab has a warning icon.
  They also count for the number of updates in the navigation, and Visual Pinball is shown with "Update available".
  The overview and the "Visual Pinball" tab also show if the latest version of a plugin could not be loaded, and why.

### Fixes

- **Server Hangs after a Restart**: The server could block for hours if the Studio was opened while the tables were still
  loading. Settings were not saved, and imported tables were missing in the table overview.
- **ALT Sound Editor**: The editor did not open, without any message, if the `.vpx` file of the table is missing.
- **ALT Sound Upload**: A `.zip` file inside an ALT sound package, e.g. a `g-sound.zip` with a copy of the `g-sound.csv`,
  was detected and installed as ROM. It is treated as part of the package now.
- **Future Pinball Emulators**: The template for new Future Pinball emulators had a wrong tables folder, and the `BAM`
  folder as installation folder if tables are opened with BAM.
- **Future Pinball Launch**: Future Pinball tables were started without the parameters for the arcade mode if BAM is used.
- **Highscore Cards**: Centered, right and bottom aligned scores are now placed exactly inside their box. The position was
  shifted depending on the preview size, the font size and the length of the scores, so cards with the same template
  looked different. Generate your cards again to apply the fix.
- **Copy and Move Tables**: The highscore type and scores were missing after a table was copied to another emulator, e.g. to
  VPX 10.9, until the scores were scanned again. Highscore text files named after the table, e.g. of "Apache (Playmatic
  1975)", and `_glf.ini` files were not copied at all.
- **Highscores Section**: The scores are loaded in the background when a table is selected or changed. The progress dialog took
  the focus from the external editor every time a table script was saved.
- **PinMAME Section**: The ROM settings are no longer shown for tables that save their scores in the `VPReg.stg` and have no
  ROM file.
- **Media Folder**: Media of emulators without a media folder was saved in the root folder of the drive.
- **VPin Mania Score Dates**: New scores could be submitted with the date of the first scan of the table, e.g. from last
  year.
- **Standalone Mode**: With the latest VPX 10.9 builds, the end of a table started from the VPX frontend was only detected
  when VPX was closed or the next table was loaded, and the overlay was not shown on startup.
- **Display Windows on Linux**: Windows of VPX 10.9 moved to the primary display after a change in the Studio if the name of
  their display starts with a space. This needs the latest VPX 10.9 build.
- **All VPX Tables**: Tables of VPX emulators without a valid launch folder were missing if "All VPX Tables" was selected.
- **PinUP Popper Emulators**: The calls that report the start and end of a table were not added to the launch scripts of
  emulators whose display name differs from their name.
- **Portable VPX Installations**: If the `VPinballX.ini` is next to the VPX executable, the DOF config files were synchronized
  to the VPX folder instead of the settings folder in `%AppData%`, where the DOF plugin reads them. A relative folder for
  the Nixie layouts was not found.

---


## Release Notes 6.4.0

### Table Checks

- **ROM Check**: The table validation reports ROMs with missing files, e.g. because the parent ROM does not exist, and names the
  missing ROM or files. This also works for the ROMs in the table folders and on Linux. "Find ROM Files" in the popover of
  the status icon searches the ROM folders of all tables for the missing files and copies them. A complete ROM with another
  name is found too, e.g. `sc_18.zip` for `sc_18n11`.
- **ALT Sound Check**: The table validation reports ALT sound packages with invalid lines in the `g-sound.csv` or `altsound.csv`
  and names the first one. VPX and VPinMAME can crash because of them, skip samples or play no sound of the package.
  "Remove Invalid Lines" in the popover of the status icon fixes the file and keeps the original as backup.
- **Tables Folder Check**: "Check Tables Folder" in the "Tables" tab of "System Manager → Visual Pinball" lists damaged tables,
  tables that exist in several folders, folders without a table and leftover backglasses, media and other files. Nothing is
  changed or deleted.
- **Table Issues**: The issues in the "Tables" tab of "System Manager → Visual Pinball" are shown expanded. Issues you collapse stay
  collapsed when the tab is refreshed.

### VPX 10.9 Colorizations

- **PAC Colorizations for VPX 10.9**: VPX 10.9 does not read `.pac` files. They are converted to `.pal` and `.vni` files now when
  they are uploaded for a VPX 10.9 table, copied from a VPX 10.8 table or restored. "Convert to VNI" in the popover of the
  status icon converts the ones that are already installed. The original file is kept.
- **Serum Colorizations for VPX 10.9**: VPX 10.9 does not read `.cRZ` files. Serum v2 colorizations are converted to `.cROMc` files
  now when they are uploaded for a VPX 10.9 table, copied from a VPX 10.8 table or restored. "Convert to .cROMc" in the popover of
  the status icon converts the ones that are already installed. The original file is kept. libserum 2.8.2 is downloaded from
  GitHub for the first conversion.
- **Serum v1 Colorizations**: The table validation reports `.cROMc` files with a Serum v1 colorization for VPX 10.9 tables. VPX 10.9
  only plays Serum v2, these tables run without colors.

### VPX 10.9 Table Folders

- **.info Files**: The `.info` file of VPX 10.9 tables also gets the rating, favorite flag, tags, notes and play statistics of
  PinUP Popper, PinballX and PinballY when the table is saved, moved or copied. The frontend of VPX 10.9 shows the rating,
  favorites, tags and description. Values that were set there are kept, except the rating if the table has another one in
  the frontend.
- **Edit .info and .ini Files**: The `.info` and `.ini` files of VPX 10.9 tables can be edited with "Edit .info File…" and "Edit .ini
  File…" in the "Maintenance" context menu of the tables. A missing `.info` file is created when it is saved.
- **Media of vpx_migrator**: The `(Flyer)` and `(Help)` files of `medias` folders created with vpx_migrator are recognized as game
  info and game help media.
- **PinVol (Ltek) (experimental)**: The extended [PinVol](https://github.com/Ltek/PinVol) of Ltek can be installed in "Preferences →
  PinVol & Volume". Its `PinVolLink` plugin for VPX 10.9 tells PinVol which table is running, so the volume no longer changes
  when a backglass, PUP or DMD window comes to the front. PinVol is not restarted anymore when table volumes are saved, and
  the fade time, a night mode schedule and the measured volume of new tables can be set. VPin Studio also reports Future Pinball
  and VPX 10.8 tables to PinVol. The plugin can be installed, disabled and removed in the "Plugins" tab of "Visual Pinball" too.
- **VPX 10.9 Plugins**: The "Table folders only" status in the "Plugins" tab of "Visual Pinball" has a tooltip that explains it.
- **Table Overview**: The new button next to the emulator selection opens the selected VPX emulator in "System Manager → Visual
  Pinball".
- **Delete Tables**: If not everything of a table could be deleted, the message lists the remaining parts with the paths of their
  files.
- **Display Windows**: "Size and position…" in the "Display Windows" tab of "Visual Pinball" is a button now. It selects the
  window in the "Screens" view and only shows the screens of VPX there.

### Fixes

- **Backglass Manager**: The `.res` editor and "Change Resolution of all .res Files…" were hidden in the backglass
  manager for all VPX 10.9 backglasses. They are available again if the backglass plugin is disabled, because the B2S
  server still reads `.res` files.
- **Colorizations**: VPX 10.9 tables with a `.pal` colorization the VNI plugin can load were still marked because of an
  additional `.pac` file or another `.pal` file in the shared `altcolor` folder.
- **Colorizations and ALT Sound**: The folder buttons of the ALT color and ALT sound sections opened the shared `altcolor` and
  `altsound` folders of VPinMAME for VPX 10.9 tables. They open the folder next to the table now.
- **Delete Tables**: "Not everything could be deleted" was shown for tables without a colorization or DMD folder if these options
  were selected. ALT sound, ALT color and highscore files that could not be deleted were not reported.
- **Emulator Options**: The emulator option "Also copy the media into the medias folder of the tables" could be lost if
  several Studio clients were used, or if another view was opened before saving. It is saved immediately now.
- **Filters**: The filter button above the tables was not highlighted while a filter was set, e.g. a saved one after a restart.
- **Move/Copy**: Copying a table into an existing folder with other tables replaced the `.info` file and other files
  named after the folder. The copied table gets its own files now, and its media in the `medias` folder is named after
  the table file.
- **Play Button**: The play button could be enabled with the launch options of the previously selected table after the
  selection had changed.
- **PUP Packs**: An uploaded PUP pack was only installed into the `PUPVideos` folder of the PinUP Player if `PUPFolder`
  is set in the `VPinballX.ini`, although VPX still used the old pack in the `pupvideos` folder next to the table. Both
  are replaced now and the upload dialog shows both folders.
- **PUP Packs**: PUP packs in the `pupvideos/pinmame` folder next to a VPX 10.9 table were not found.
- **Table Data**: Switching to another table in the "Table Data" dialog could keep the ROM name of the previous table in
  the "Score Data" tab or clear it, and the wrong value was saved.
- **Table Scan**: Tables whose script has been changed outside VPin Studio, e.g. with the VPX editor, are scanned again
  on the next reload. Before, validations like the VPX 10.9 warning for the NVOffset were still shown after the line had
  been commented out.
- **Table Settings**: The `.ini` file of a table could be lost when a setting like the backglass plugin was changed
  while another program, e.g. a virus scanner, had opened the file ("The process cannot access the file…"). The same
  applied to `.res`, `.directb2s` and `VPReg.stg` files.

---


## Release Notes 6.3.0

### Report a Problem

Problems can be reported with a form in "Preferences → Help & Support", in the menu of the preferences button or with the
"Report Problem…" button of error dialogs.

  <img src="https://github.com/syd711/vpin-studio/blob/main/documentation/preferences/problem-report.png?raw=true" width="500" />

- **Attachments**: The log files and information on the system and the selected table are attached automatically. The
  report can also be saved as zip file.
- **Privacy**: Passwords, tokens and user names in paths are masked and databases are never sent. No account is required,
  the contact is remembered for the next report.

### VPX 10.9 Backglass Plugins

The B2S Pro and B2SLegacy plugins are supported as replacements of the B2S plugin of VPX 10.9.

- **B2S Pro Plugin**: The [B2S Pro plugin](https://github.com/KWildman69/B2S-Pro-Plugin) of VPX 10.9 is fully supported. If it
  replaces the B2S plugin, its backglass settings, DMD placement, validations and the "Not needed" state of the B2S server
  work the same way. Enabling one of both plugins in the "Plugins" tab of "Visual Pinball" disables the other one, and the tab
  warns if both are enabled. A switch to B2S Pro copies the B2S settings of the tables.
  The plugin can be installed, updated and uninstalled there too (64-bit VPX 10.9 on Windows).
- **B2SLegacy Plugin**: The [B2SLegacy plugin](https://github.com/vpinball/vpx-b2slegacy-plugin), which is not part of VPX 10.9
  anymore, can be installed, updated and used in the same way. It shows `.directb2s` backglasses like the B2S server, has
  no LED type setting and is kept when VPX is updated.
- **Backglass Plugin per Table**: If several backglass plugins of VPX 10.9 are installed (B2S, B2S Pro, B2SLegacy), the one to use
  can be selected for each table in the "Backglass" section of the tables and in the backglass manager. The other ones are
  disabled for this table, its backglass settings are copied. The table validation reports tables with several enabled backglass
  plugins.
- **VPX 10.9 Plugins**: The "Plugins" tab of "Visual Pinball" is sorted by name and has filter pills to show a single plugin.

### Score Displays and DMD

- **LCD Tables**: Tables of VPX 10.9 with a video screen instead of a DMD (e.g. Stern SPIKE 2, Spooky Pinball) are detected by
  their `.nix` file or can be marked as "LCD table" in the backglass manager. "Place DMD" and the backglass validation skip them
  if the Nixie plugin draws the ScoreView. If the DMD image of the backglass hides the `.nix` layout of a table, the validation
  offers "Let Nixie draw the ScoreView" for this table only, the same question is shown after the upload of a `.nix` file.
- **Display Layout**: The "Score Display (Nixie)" dialog of the backglass manager can create and edit the `.nix` file of a table
  with its DMD, segment displays or video screen: style, position, size and background image, with a preview. The display of the
  table is detected by its ROM, also if Nixie has no layout for it. The dialog warns if the `.nix` file does not match the
  display, because Nixie shows nothing then. If a `.nix` file has the layouts of several displays, the one of the table is used.
- **Upload of .nix Files**: Files the Nixie plugin can't read are not installed anymore, the message names the invalid line. After
  the upload you are warned if the layout does not match the display of the table or if its images are missing.
- **DMD Position**: "Place DMD" and "Detect" use the shape of the display of the game instead of always 4:1, e.g. 2:1 for The
  Jetsons and 4:3 for Pinball 2000. The dialog for VPX 10.9 has the additional ratios 16:9 and 2:1.

### VPX 10.9 Screens

- **VPX 10.9 Display Windows**: The screen and the display mode (windowed or borderless fullscreen) of the ScoreView, backglass
  and topper windows can be changed with "Window options…" in the "Display windows" tab of "Visual Pinball" in the "Updates"
  view.
- **Screens**: The VPX 10.9 windows can be moved to every monitor, not only to the ones already used in the `VPinballX.ini`.
  On Linux, the server needs access to the display and the `libSDL3.so` of VPX for this.

### Table Management

- **Table Upload**: The guessed VPS entry of a new table and its version can be changed before the upload. If no version is
  selected, it is matched automatically.
- **Table Folder Naming**: Table uploads and "Move/Copy" share one default for the name of the table folder, which can be
  changed in the dialogs and in the server settings of the preferences. The new option "VPS Name" uses the name of the VPS entry,
  e.g. `Twister (Sega 1996)`. Tables without VPS entry use the name of the table file. The naming selected last for "Move/Copy"
  has to be selected again once.
- **Move/Copy Preview**: The "Move/Copy" dialog shows the target path of the table file for the selected folder naming if a
  single table is selected.
- **Asset Selection**: The dialog to select the assets of an archive or media pack can be resized and maximized.
- **Table Overview**: Right-click the table header to show or hide columns.
- **VPS Version in `.info` Files**: The selected VPS version of a table is also saved in its `.info` file (`VPSVersionId`), so it
  is kept if the database is lost or the table folder is moved to another PC. Files without this field and files shared by
  several tables of a folder are matched automatically as before.

### Table Backups

Backups are for private use only.

- **No Account Required**: No VP Universe or VP Forums account is required anymore to create, view and restore backups,
  and new backups are not protected with the login name of the account.
- **Existing Backups**: They are still read with the login names that are already stored. For other ones, e.g. from
  another PC, the login name can be entered in "Preferences → Backups".

### Components and Setup

- **Freezy Updates**: Freezy can be installed and updated from a remote Studio client, not only on the cabinet.
- **Ignored Component Versions**: Versions ignored in the "Updates" view stay in the release list, marked as "ignored", and can
  be offered as update again with "Show ignored versions again".
- **Cabinet Avatar**: The "Cabinet" preferences show the resolution, type and size of the avatar image, and it can be
  downloaded. Large images are scaled down when they are uploaded, the download is the scaled version.
- **Controller Setup**: The "True Fullscreen Enabled" warning names the emulators whose launch script has to be changed and
  ignores disabled emulators.

### Fixes

- **Backglass Manager**: Hints in the settings of the backglass manager were cut off.
- **Backglasses of VPX 10.9 Tables**: Tables were handled as if the old B2S server shows their backglasses if the B2S
  plugin of VPX 10.9 was disabled in favor of the B2S Pro plugin.
- **Component Updates**: An update was shown for components that are newer than the latest release, e.g. for development
  builds of Freezy.
- **Component Updates**: The disabled install button of the "Updates" view did not explain that most components can only
  be installed with the Studio client on the cabinet.
- **Controller Setup**: The "True Fullscreen Enabled" warning in "Controller Setup" was always shown for frontends other
  than PinUP Popper.
- **DMD Settings of VPX 10.9 Tables**: The "DMD" section of the tables and "More Settings" of the "DMD Windows" in the
  backglass manager offered `DmdDevice.ini`, FlexDMD and VPinMAME setup for VPX 10.9 tables that use the plugins of VPX,
  which ignore these settings. The help for ROM aliases described the `VPMAlias.txt` instead of the `alias.txt` for these
  tables.
- **DOF Preferences**: The DOF preferences reported missing DLLs if only the `Config` folder of the DOF installation was
  missing. This folder is created by the synchronization now. If the `x64` or `x86` folder is selected, its parent folder
  is used.
- **DOFLinx**: The buttons of the "DOFLinx" tab in the "Updates" view could stay disabled after opening it.
- **Highscore Cards**: Highscore cards shown on a screen when a table starts were misplaced on scaled monitors and not
  visible if rotated.
- **Pause Menu**: The pause menu in apron mode did not fill the display and was not centered with "Auto-Scaling" enabled.
- **Pause Menu**: The silver bar of the pause menu did not fill the width of the screen if the menu was scaled down, e.g.
  on Full HD monitors.
- **Pause Menu Tutorials**: The tutorials of the pause menu were always shown on the first monitor, not on the selected
  screen, if "Use Fullscreen Mode" was enabled. Without VLC, the option was ignored.
- **Pause Menu Tutorials**: Without VLC, the tutorials of the pause menu were not fitted to the selected screen and
  misplaced on scaled monitors.
- **Pause Menu Tutorials**: With VLC, the tutorials of the pause menu were shown in their original size instead of the
  size of the selected screen. The rotations 180 and 270 did not work, and rotated tutorials were moved out of the screen.
- **Pause Menu Tutorials**: Tutorial videos shown as menu item of the pause menu often stayed black, because JavaFX
  rejects valid videos at random. A tutorial that has been downloaded as media of the table is played from there.
- **Server Log**: The server logged an error when the executables of a disabled emulator were requested.
- **Table Launch**: Tables were started with `VPinballX64.exe` instead of the executable of the PinUP Popper emulator if
  its launch script starts another one directly, e.g. `VPinballX_BGFX64.exe`, without the `VPXEXE` variable. The settings
  folder of the script (`-PrefPath`) is also found if its path is built from several variables.
- **Table Overview**: Tables that do not exist anymore stayed in the table overview until it was reloaded.
- **Table Upload**: The "Filter Selection" button of the table and patch upload dialogs disappeared if all additional
  assets of the archive were deselected, so the selection could not be changed again.
- **Video Previews**: Video previews of the Studio, the maintenance screen and, without VLC, tutorials on a screen
  randomly failed to load on Windows, because JavaFX rejects valid videos at random. If only the Studio client is
  installed, the server has to be updated too.

---

## Release Notes 6.2.0

### Standalone Mode

Standalone mode has its own emulator management now and supports several VPX installations side by side.

- **Emulator Management**: Emulators are added, edited and deleted in the "Emulators" view and are stored in the database
  of the server. The first one is created from the installation folder selected in the installer (Linux:
  `system-linux.properties`), it can be changed but not deleted.
- **Service Installation**: The dialog lists the detected VPX installations with their versions, the newest first. The
  executable can be selected if the folder has several versions, e.g. 10.8 and 10.9, and the tables folder can be changed.
  Running the installation again now replaces the frontend and the VPX folder that were selected before.
- **VPX Updates**: The VPX component uses the installation of the first emulator, not the one registered in Windows.
- **Emulator Types**: On Windows, all emulator types of the PinUP Popper setup can be created: Visual Pinball 9, Future
  Pinball, Pinball FX, Pinball FX3, Pinball M, Zaccaria, Pinball Arcade and MAME. The tables of Pinball Arcade can't be
  listed or launched.
- **Installation Folder**: The dialog for new emulators has a folder selection. A detected installation is preselected, and
  the dialog shows how many tables the folder has and if the executable of the emulator is missing.
- **Future Pinball PUP Packs**: They are installed into and read from the `PUPVideos` folder of the PinUP Player, not from
  the `PUPFolder` of VPX. Packs with the same name in both folders are kept apart.
- **Table Overview**: Has the emulator selection and the emulator column now.
- **Media Actions**: The asset manager, the asset manager view and the media pack upload are only shown for VPX 10.9
  emulators. The media recorder and the designer (highscore cards, wheels) only list the tables of these emulators.
- **Backglass Server Settings**: Changed settings are written into the `VPinballX.ini` of all installations, and tables use
  the ones of their own installation.
- **PUP Packs**: PUP packs can be uploaded, viewed and deleted. They are installed into the `pupvideos` folder in the
  `PUPFolder` of the `VPinballX.ini` or, if it is not set, next to the table.
- **VPS Links**: Tables are linked with the VPS table of their `.info` file, the table version is found by the auto-match.
  Tables without a VPS id are auto-matched once, so that they can be used for competitions. This includes tables that have
  been scanned before, so the first table list after the update may take longer. Existing and reset links are kept.
- **Pause Menu, Overlay and Notifications**: Available in standalone mode now, also with VPX 10.8 and the other emulators.
  Notifications are enabled by default. The overlay key works without a running table, and the overlay can be shown on
  the start of the server. The pause menu is available for tables launched from the Studio.
- **Table Media**: The assets section of the table sidebar shows the media VPX 10.9 uses: media named after the table file
  wins over media named after the folder, and videos win over images. Media with any other name is found too if the table
  has its own folder. "Overwrite" really replaces the current media, all image, video and audio formats of VPX can be
  dropped, and logos are supported. The section is disabled for tables of older VPX versions.
- **Highscore Cards and Wheels**: Generated files are shown by VPX 10.9 even if the table already has a video or an animated
  wheel. The existing file is kept as a numbered backup, e.g. `(Wheel) Table01.apng`. Tables in the same folder get their
  own files, and the card pop-up works for tables launched from the Studio.
- **Tables Started Outside of the Studio**: Tables started with the frontend or the editor of VPX are detected, so their
  highscores are read and submitted once the table is closed. This needs the log file of VPX, which is enabled by
  default.
- **Shared Media**: Deleting media in the table sidebar shows which other tables use the same file.
- **Media Sources and Screen Validators**: These preferences are available if there is a VPX 10.9 emulator. The media
  validators check the playfield, backglass and wheel of VPX 10.9 tables, so the "missing assets" filter works for them.
- **Tags**: Tags of tables are saved in the `.info` file next to the table, where the frontend of VPX 10.9 reads them too.
  Before, they were lost in standalone mode.
- **Statistics**: Plays, playtime and the last played date are available in standalone mode, for the tables of all emulators.
  VPX 10.9 counts them itself for tables with an `.info` file. The Studio counts everything else that is launched from it.
  Resetting or editing the statistics does not change the `.info` file.
- **Ratings and Favorites**: Can be set for VPX and Future Pinball tables. They are saved in the `.info` file next to the
  table, so the frontend of VPX 10.9 shows them too. VPX rates tables from 0 to 10, one star is worth 2 points.
- **Playlists**: The playlist manager is available in standalone mode. Own playlists can have tables of all emulators and
  are stored in the database of the server. The "Favorites" and "Most Played" playlists are generated.
- **Meta Data**: The "Meta Data" tab of the table data manager and the auto-fill are available in standalone mode. Values
  without a field in the `.info` file, e.g. theme, type or notes, are stored in the database of the server. The display
  name can be changed for all tables except the ones of Pinball FX, FX3 and Pinball M.
- **Table Status**: Tables can be disabled and enabled in standalone mode, and the table filter has the status.
- **Screens**: The "Screens" view is available in standalone mode. It shows the playfield, backglass, ScoreView and topper
  windows of all VPX 10.9 installations, and the `screenres.txt` for older versions. Windows that are embedded in the
  playfield are shown too.
- **Screens Configuration Files**: The files the screens are configured in (`VPinballX.ini`, `screenres.txt` and the
  settings file of the frontend) can be edited in the "Screens" view.
- **Screen Sizes and Positions**: The displays of the `screenres.txt`, the windows of VPX 10.9 and the screens of PinUP
  Popper, PinballX and PinballY can be moved and resized in the "Screens" view, with the mouse on the map or by entering
  the values. "Keep aspect ratio" (enabled by default) changes the width and height together. Windows of VPX and PinballY and the playfield of
  PinballX can also be switched to fullscreen. A backup of the file (`.studio.bak`) is created before the first change. VPX
  or the frontend must not be running when their screens are changed. The view asks to save unsaved changes when it is
  left or reloaded.
- **Backglass Validators**: The preferences have the "Backglasses" validators page now. The check for the EXE start mode
  of the B2S server is not executed in standalone mode.
- **Competitions**: Tables of a competition are marked in the table overview and can be found with the iScored filter, like
  with PinUP Popper.

### VPX 10.9 Backglasses

- **Screens**: The "Screens" view shows the playfield, backglass, ScoreView and topper windows of VPX 10.9 with all
  frontends.
- **Backglass DMD Validation**: New backglass validation for VPX 10.9: the B2S plugin shows the DMD image of a backglass on
  the ScoreView, but the DMD only if one has been placed on it. Backglasses of EM and alphanumeric games (with score
  displays) are skipped. It also reports placed DMDs that are hidden, because the Nixie plugin has priority on the
  ScoreView.
- **Place DMD**: Finds the DMD area on the image, like "Detect position" of the B2S plugin, and saves it in the backglass,
  for this backglass or all backglasses of the emulator. If Nixie would hide the result, the dialog also offers to give
  B2S the highest priority on the ScoreView. The button is also available below the DMD image.
  The original backglass file is kept as `.directb2s.backup`.
- **DMD Position**: VPX 10.9 emulators with the B2S and PinMAME plugins have their own "DMD Position" dialog now. It moves,
  resizes, adds and removes the DMDs on the DMD image (ScoreView) and the backglass image and saves them in the
  `.directb2s` file. All other emulators keep the existing dialog.
- **ScoreView Asset as DMD Image**: The full DMD preview of the backglass manager has a button to use the default ScoreView
  (FullDMD) asset of the table as DMD image of the backglass, if there is one. A still image is taken from videos. If the
  backglass already has a DMD image, the action is in the menu of the media button and in the context menu.
- **Random Backglass**: The backglass manager has an option to activate another random version of the backglass after each
  game, for tables with several versions. It works for all VPX versions and is off by default. The option is kept when a table
  is moved or copied to another emulator.
- **Hide ScoreView**: The settings of the backglass manager have an option to hide the ScoreView for the table of a VPX 10.9
  backglass, e.g. if the DMD is placed on the backglass. It is saved in the ini file of the table, the backglass DMD
  validation and the validations for a missing full DMD image and its aspect ratio skip these tables. If the ScoreView is
  disabled for all tables, the full DMD image validations only skip backglasses with a DMD placed on the backglass image.
- **Visible DMD Validation**: New backglass validation for VPX 10.9 that reports tables with a hidden ScoreView and no DMD
  on the backglass image, like the warning of the "DMD Position" dialog.
- **Backglass Manager Toolbar**: The buttons to edit the matching table, show it in the table overview, launch it and stop
  the emulator moved from the "Matching Table" tab into the toolbar. They are disabled if a backglass has no matching table.
  A new button deletes the selected backglass.
- **.res Editor**: The `.res` editor, "Change Resolution of all .res Files…" and the `.res` edit button of the table
  sidebar are hidden for VPX 10.9 tables and backglasses, because VPX 10.9 does not read `.res` files. The backglass
  manager has a button to delete the `.res` file of these tables instead.
- **Tables Sidebar**: The "Backglass" section shows if the DMD image of a VPX 10.9 table is visible on the ScoreView, and why
  not. The dual mode and the LED type can be reset to "Standard".
- **DMD Windows**: New card in the settings of the backglass manager for VPX 10.9 backglasses. It enables or disables the
  ScoreView for all tables or the selected one, and the VPinMAME window and the virtual DMD of freezy if the table still
  uses them. Its "More Settings" menu opens the DMD position dialog, the VPinMAME setup and the matching ini files.
- **Score Display (Nixie)**: New card in the settings of the backglass manager for VPX 10.9 backglasses. It sets the style,
  color and glass of the DMD and the segment displays the Nixie plugin draws, and if the ScoreView shows them or the DMD
  image of the backglass, for the selected table or all tables of the emulator.
- **Recommended Priorities**: The VPX settings check recommends B2S before Nixie on the ScoreView now, so that DMD images
  are shown together with the DMD.
- **Configure Priorities**: The renderer priorities of the ScoreView, backglass and topper windows can be edited in the
  VPX settings check, next to the action for the recommended ones. The dialog shows the resulting order.

### VPX 10.9 Preferences

- **Backglass Server**: New card with the default settings of the B2S plugin (grill, dual mode, LED type) per VPX 10.9
  emulator. In Standalone mode, the settings of the B2S server are hidden if all emulators use the plugin.
- **VPin MAME**: New card with the startup test option of the PinMAME plugin. The page explains which tables use the
  VPinMAME options.
- **DMD Device Settings**: New card to stream the DMD of VPX 10.9 tables to VPin Studio with the DMDUtil plugin, which is
  needed for the DMD frame of the pause menu.
- **PinVol**: The PinVol table volumes are applied to VPX 10.9 tables again (build 7468 or newer). The new window title is
  added to the `PinVolSettings.ini` when VPin Studio starts PinVol.
- **VR Support**: Shows if config files are shared with other emulators and whose VR version is used then.

### VPX 10.9 Pause Menu

- **Pausing Tables**: VPX 10.9 (build 7447 or newer) does not pause anymore when the pause menu is shown. VPin Studio brings
  VPX to the front, presses its pause key and checks in the log of VPX if the table is paused, so that a table does
  not run on behind the menu or stay paused afterwards.
- **Pause Key**: The pause key is read from the input settings of VPX instead of always using "P". The preferences show a
  warning if it is not assigned to the keyboard, or if the option to press it is disabled but required.
- **Overlay**: A table is also paused while the overlay is shown during a game, and VPX is activated again when it is
  closed.
- **Overlay on Startup**: In Standalone mode, the overlay is also shown when VPX is started with its own frontend.
- **Exclusive Fullscreen**: The controller and overlay preferences show a warning if the playfield of a VPX 10.9 emulator uses the
  exclusive fullscreen mode, because it hides the pause menu, the overlay and notifications.

### Side-by-Side VPX Installations

- **Install as New Emulator**: If the selected VPX release has another minor version than the installed one, e.g. 10.9 for
  an installed 10.8, the "Visual Pinball" tab of the "Updates" view has a second install button. It installs the release
  into its own folder, e.g. `VisualPinball109`, and creates the emulator for it. The folder can be changed before the installation.
- **Remote Folder Selection**: The folder selection of remote clients has a button to create a new folder.
- **Overwrite Warning**: Replacing an installation with another minor version shows a warning first.
- **Emulator Navigation**: The "Emulators" view has a button to open the "Visual Pinball" tab of the "Updates" view for the
  selected VPX emulator, the tab has a button to open the settings of the emulator.
- **Visual Pinball Updates**: Pre-releases of VPX are marked in the release list and are only offered as update to
  installations that are newer than the latest stable release. The build of the installation (e.g. Legacy OpenGL) is
  selected and compared, and every VPX emulator shows its own update status.
- **Visual Pinball Updates**: VPX 10.9 can't be installed over VPX 10.8 or older anymore, because the emulator would still
  start the old executable. "Install as new emulator" installs it into its own folder.
- **Invalid Emulators**: VPX emulators whose installation folder does not exist are not listed in the "Updates" view anymore.
- **Loading Components**: The "Updates" view shows the progress and the result of every component while the releases are
  loaded the first time. A failed check does not skip the remaining components anymore.
- **Installed Versions**: The installed versions of VPinMAME, Freezy and FlexDMD are read from their DLLs and don't have to
  be set manually anymore. A hint is shown if the 32-bit and 64-bit files have different versions.
- **VPinMAME Updates**: Pre-releases are only offered as update to installations that are newer than the latest stable
  release.
- **Components of VPX 10.9**: The PinMAME, DMD, FlexDMD, Serum, B2S and DOF tabs show if VPX 10.9 uses its own plugin
  instead. If all VPX installations are 10.9, VPinMAME, FlexDMD and the B2S server are marked as "Not needed" and not
  counted as update anymore.
- **Components That Are Not Installed**: They are marked as "Not installed" instead of "Unknown". The version of a removed
  component is reset, so no update is shown for it anymore.
- **Live Tracking of Achievements**: The achievements preferences show if the last launched table could not be tracked live,
  because it belongs to another VPX installation or uses VPinMAME.
- **VPX Plugins**: The "Plugins" tab of the VPX component also lists installed plugins that are not in the `VPinballX.ini` yet.

### VPX 10.9 Plugins

- **Plugins View**: For VPX 10.9 emulators, the "Plugins" tab of "Visual Pinball" in the "Updates" view
  lists all plugins of the `VPinballX.ini` with their folder and settings and shows if they are enabled, disabled or not
  installed.
  Installed plugins can be enabled and disabled there, as long as VPX is not running.
- **Display Windows**: The output mode of the ScoreView, backglass and topper windows (off, floating window or embedded in
  the playfield) can be selected in the "Display windows" tab of the VPX component. The size and position of a window are
  kept, also unsaved changes in the "Screens" view. Windows that have never been placed don't cover the playfield anymore
  when they are enabled.
- **Default Selection**: The VPX component selects the VPX 10.9 installation first if there is one.
- **First Start of VPX 10.9**: The plugins, their folders, the display windows and their size and position in the "Screens"
  view can only be changed after VPX 10.9 has been started once, because it creates its own `VPinballX.ini` then.
  Changes made before were written into the file of the older version.
- **Start After the Installation**: After the installation of VPX 10.9, the Studio offers to start it if it has no
  `VPinballX.ini` yet. VPX creates the file and shows its setup wizard then.
- **Windows in the "Screens" View**: The VPX 10.9 windows are also listed if the emulators have been read again from the
  frontend.
- **ROM / PinMAME**: The "VPin MAME" section of the tables sidebar has this name for VPX 10.9 tables. If a table uses the
  PinMAME plugin, the VPinMAME options and the NVOffset button are hidden, because the plugin ignores them, and the alias
  button opens the `alias.txt` the plugin reads instead of `VPMAlias.txt`.
- **Tabs**: The log, settings, plugins, folders, display windows and tables have their own tabs, a warning icon marks the
  ones with findings. They are reloaded when they are selected. VPX 10.8 only shows the tabs that apply to it.
  The log is selected as soon as it has content.
- **Fallback Folders**: The folders of the VPX plugins (PinMAME, ALT Sound, Serum, VNI, PUP, DOF) can be selected in the
  VPX settings check, also from a remote client. If the VPinMAME folder of a VPX 10.8 installation has files a plugin can
  use, it is offered as fallback.
- **Open Folder Buttons**: They have a darker yellow now, so that the white text is easier to read.
- **PUP Pack Folders**: The "PUP Pack" section of the tables sidebar lists the folders a PUP pack is installed in (next to
  the table, PinUP Player / Popper) and marks the one that is shown and the one that is used when the table runs.
  The "Enabled" checkbox is hidden if VPX plays the PUP pack with its own plugin, only PinUP Player can disable packs.

### Move / Copy Tables

- **Copy by Default**: The move/copy dialog preselects "Copy" instead of "Move".
- **Display Name of Copies**: Copied tables keep the display name of the original, the suffix "(copy)" is no longer added.
- **Required Plugins**: The move/copy dialog and the backup restore dialog no longer list what has to be done by hand on the
  target. Disabled VPX plugins the tables need can be enabled there with one option.
- **Automatic DMD Placement**: The DMD is placed on the copied backglass if the target is a VPX 10.9 emulator with the B2S
  and PinMAME plugins.
- **.res Files**: They are no longer copied to VPX 10.9 emulators with an enabled B2S plugin, because it does not read them.
- **Long Paths**: Asks before files are copied to paths VPX can not open, for the selected subfolder naming pattern.
- **VPX 10.9 Compatibility Check**: New table validation for everything the plugins of VPX 10.9 do not support: PAC
  colorizations, `.B2SPro` backglasses without the B2S Pro plugin, PinSound, NVOffset, VPinSPA, `.res` files and PUP pack screens positioned in a
  loop. The PinSound mode can be reset there.
  Tables have to be scanned again to detect VPinSPA.
- **Remaining VPX 10.8 Assets**: New table validation for VPX 10.9 tables that reports files only the VPX 10.8 installation
  has: ROM, NVRAM, `.cfg` and samples of VPinMAME, ALT sound, ALT color, PUP packs, music and frontend media. "Copy Assets…"
  in the validation popover shows them with their size and copies the selected ones. Existing files are not replaced.

### Emulator Validation

- **Fix Actions**: Issues of the `VPinballX.ini` (PUP and PinMAME folder) can be fixed with one click in the "Emulators" view
  and the settings check of the "Visual Pinball" tab, or by editing the file there, also remotely. An invalid ROMs folder and a missing game extension can be fixed too, if the
  correct value is known.
- **Edit VPinballX.ini**: The "Emulators" view has a button to edit the `VPinballX.ini` of the selected VPX emulator.
- **Updates View**: The "Visual Pinball" tab and its overview card are reloaded if a VPX emulator or its `VPinballX.ini` has
  been changed in the "Emulators" view.
- **PUP Packs**: The warning about PUP packs VPX does not find explains that VPX uses its own plugin instead of PinUP Player.

### VPS and Table Data

- **VPS Reset**: Resetting the VPS link also removes the table data and tags that were filled from it. Values you have
  changed and your own tags are kept. The VPS id is removed from the `.info` file for all frontends, so the next upload
  does not restore the old link.
- **Auto-Fill**: With "Overwrite existing values", the VPS feature tags are replaced instead of added to the existing ones.
- **Table Files**: The "Table Data" section of the sidebar marks `.res` and `.pov` files VPX 10.9 does not use, and `.ini`
  files that belong to the folder or to the VPX profile. The upload of `.res` files is hidden if the B2S plugin is used.
- **Table Overview**: ALT sound, ALT color, PUP packs, `.B2SPro` backglasses without the B2S Pro plugin, `.res` and `.pov` files that VPX 10.9 does not
  use are marked in their columns, with the reason as tooltip. The INI column marks the `.ini` file of a folder.
- **Shared .ini Files**: A confirmation is shown before the `.ini` file of a folder is edited, as other tables use it too.
- **Table Upload**: The auto-match checkbox keeps its last state. Without auto-match, the VPS id of an `.info` file is not
  linked either.
- **Table Clones**: Cloned tables in their own folder use the file layout of VPX 10.8.1 and newer. They get copies of the
  ROMs, highscores, settings, ALT sound, ALT color, music and scripts of the original table.
- **Plugins for Uploads**: The upload dialogs of tables, backglasses, PUP packs, ALT sound, ALT color and DMD packs offer to
  enable the plugins a file needs if they are disabled in VPX 10.9.
- **DMD of Uploads**: The DMD is placed on uploaded backglasses if VPX 10.9 shows it with its own plugin, also if the
  backglass is uploaded without a table.
- **Replace Table**: An `.ini` file that is replaced by an upload is saved in the `Tables (Backups)` folder first.

### Media and Sound

- **.vpxz Files**: ALT sound and music are packaged too, see "Package Content" in the preferences.
- **VPinPlay Media Source**: Uses the library list of the server instead of a request for every search, so searches are
  faster and no longer limited.
- **rom2altsound 0.9.0**: The ALT sound generation supports the latest rom2altsound version. Generated packs are marked for
  the sound commands of newer VPX/PinMAME versions, and sounds without a name get a suggested one. The server installs
  the update on the next start; a newer version installed with the update button of the dialog is kept.

- **ALT Sound Check for VPX 10.9**: New table validation for ALT sound packages the AltSound plugin of VPX 10.9 does not
  play: packages that are only in the `altsound` folder of VPinMAME, a disabled plugin and a plugin folder that is not
  named `altsound`. The packages are still shown.
- **ALT Sound Installation**: For VPX 10.9 tables, ALT sound packages are installed into the `altsound` folder next to the
  table, unless a folder is set for the AltSound plugin. This also applies to generated, copied and restored packages.
- **ALT Color Check for VPX 10.9**: New table validation for colorizations the Serum and VNI plugins of VPX 10.9 do not
  load: files that are only in the `altcolor` folder of VPinMAME, a disabled plugin and a folder that is not named after
  the ROM alias. The files are still shown.
- **ALT Color Installation**: For VPX 10.9 tables, colorizations are installed into the `serum` or `vni` folder next to the
  table, unless a folder is set for the plugin. This also applies to copied and restored files.
- **ALT Sound Options**: Both ALT sound editors have the options "New Sound Commands" and "Use Loop Points" of VPX 10.9.
- **ALT Sound Packages**: FLAC files are installed too, and packages in the legacy format show their files.

### Highscores

- **Reset Scores Only**: The highscore reset of a table can keep the settings of the ROM, e.g. language, volume and free
  play. The option is shown for ROMs with a resetted NVRAM file whose scores can be replaced separately, which are most
  of the supported WPC and Stern SAM tables. Mode champions are not reset.

### Discord

- **Table Updates**: The posts show the emulator of the table, and the link and image of the installed table version.
  Cloned tables are posted as new tables, restored backups are not posted anymore.
- **Bot Commands**: `/find` and `/hs` show the emulator if a table is installed several times, e.g. for VPX 10.8 and 10.9.
  `/hs` uses the installation that has a highscore and shows the credited player instead of `???`.

### Drop-In Menu

- **Sorting**: The files of the drop-in menu can be sorted by name, date and size, ascending or descending. The newest files
  are shown first by default, the selected order is kept.
- **Unfinished Files**: Files are shown once they are completely copied or downloaded, including downloads of Firefox and
  Opera.
- **Target Folder**: The folder for installed files is stored per client, like the drop-in folder.

### Fixes

- **Achievements**: Games of tables with an NVOffset, or with an `.nv` file next to the table in VPX 10.8.1, were evaluated
  with the wrong file.
- **Achievements**: Tables whose emulator did not start or that did not save their `.nv` file were counted as played.
- **Active Player**: The `???` scores of newly added, copied or restored tables were credited to the active player. Only
  scores of a game that has just been played are now.
- **Active Player**: Scores and achievements were credited to the wrong player if the player was switched or reset right
  after a game, e.g. with the reset key.
- **Active Player**: The `???` scores of a deleted player could be credited to a player that was created later.
- **Active Player in Standalone Mode**: The end of a game was only detected when VPX was closed or the next table was
  loaded. It is detected when the player window of VPX is closed now.
- **ALT Color Backups**: Backups of the shared folder were not restored for tables with their own folders, without an error.
- **ALT Color of VPX 10.9 Tables**: Files in the `serum` and `vni` folders next to the table were only found if there was
  also a `pinmame` folder. The folders set for the plugins were ignored for tables with a `pinmame` folder.
- **ALT Color Validation**: The `.cROMc` check was also shown for tables that use VPinMAME, and `.vni` files without a `.pal`
  file were not reported. Upper and lower case of the file endings is ignored now.
- **ALT Color with ROM Alias**: Serum files were installed into the folder of the ROM if it existed, where VPX 10.9 does not
  find them.
- **ALT Sound Ducking Profiles**: Deleting the last profile of a sample type left a package that was not played anymore.
  New profiles had the wrong volume sliders, and "Cancel" kept the changes. Profiles with blanks were read as empty.
- **ALT Sound Editors**: Saving removed the values of newer CSV columns like `STOPS` or `LOOP_START`, commented rows and the
  comments of the `altsound.ini`, and set decimal volumes to 0. Decimal volumes are rounded now, everything else is kept.
- **ALT Sound Files Missing**: Rows that only stop other sounds and commented rows were reported as missing files.
- **ALT Sound Generation**: The generation with rom2altsound always failed when the factory settings were skipped.
- **ALT Sound of VPX 10.9 Tables**: Packages in the `altsound` folder next to the table were only found if there was also a
  `pinmame` folder.
- **Asset Manager View**: Screens were shown as missing for tables and screens without media support in Standalone mode.
- **.B2SPro Files of VPX 10.9**: They were shown as active backglass although only the B2S Pro plugin loads them.
- **Backglass Manager**: The matching table, the settings or the images of another backglass could be shown if the selection
  was changed quickly.
- **Backglass Manager**: A failed upload or deletion of a DMD image was not reported, the view stayed blocked if the
  backglasses could not be loaded, and the selection was lost on reload.
- **Backglass Manager Filter**: Deselecting all emulators showed the backglasses of all emulators.
- **Backglass Preview of VPX 10.9**: Hidden backglasses, frames and the grill were shown as set for the B2S server, which the
  B2S plugin ignores.
- **Backglass Server Settings in Standalone Mode**: Settings changed while VPX is running were lost. They are rejected now.
- **Backglass Settings**: "LED bulb light on" could be lost by selecting another table, and the grill option was enabled for
  backglasses without a grill.
- **Backglass Settings in Standalone Mode**: Tables with the same ROM shared their backglass settings, so the settings
  of another table could be shown.
- **Backglass Settings of VPX 10.9**: Changing them also overwrote the settings of the B2S server for the same ROM, which
  tables of older VPX versions use. They are only saved in the table INI file now.
- **Backglass Settings of VPX 10.9**: The settings of the B2S server are shown and saved if the B2S plugin is disabled.
  Tables without a ROM can be configured too.
- **Backglass Validation**: The check for backglasses that are disabled in VPX was wrong, because the option was read from the wrong
  section and file. Tables that use the B2S plugin of VPX 10.9 are skipped.
- **Backup Upload**: `.vpa` files dropped on the table overview or the drop-in folder could not be installed.
- **Backups**: The crash files of VPX (`crash.txt`, `crash.dmp`) in a table folder were packed into the backup.
- **Backups**: The parent ROM of split ROMs, `_glf.ini` highscores and the NVRAM of ROMs without readable highscores were
  missing. A backup now fails if a file of the table folder can't be read, instead of replacing the previous one.
- **Cabinet Monitor**: The previews and screenshots showed the wrong area of monitors with a Windows scaling above 100%,
  also the screenshots of the pause menu and WOVP.
- **Cabinet Monitor**: Changing the mode or the refresh interval reset the zoom, the rotation and the disabled screens.
- **Cabinet Monitor**: A refresh interval above 2 seconds was ignored.
- **Cabinet Monitor**: The previews were always shown in one column, "All Monitors" did not follow the size of the window.
- **Cabinet Monitor**: "Reload screen positioning" did not show new screens and monitors, or changed sizes.
- **Cabinet Monitor**: In the streaming view, playfields in portrait mode were tiny, and a hidden playfield left a gap.
- **Cabinet Monitor**: It was also opened on other clients, e.g. on the cabinet, if it was open when the Studio was closed.
- Card templates, own designs and the disabled card generation were lost when a table was moved, copied or cloned.
- **Client Settings**: Settings files could be damaged if the Studio was terminated while saving, and the table overview was
  not loaded anymore then.
- **Component Updates**: The log showed "null" if the check for updates or a comparison was canceled or failed.
- **Custom Server Port**: The calls in the scripts of the frontends ignored the port set with `-Dserver.port`. They are
  updated on the start of the server now, old calls are removed from the PinUP Popper scripts.
- **Deleted Emulators**: The table overview, backglass manager, designer, media recorder and DOF tester still showed the
  tables of a deleted emulator.
- **Discord Bot**: The `/hs` command could credit a new `???` score to the default player instead of the active player.
- **Discord Highscores**: A score was posted again for the second table if VPX 10.8 and 10.9 share the NVRAM folder.
- **Discord Highscores**: Old scores were posted as new ones after uploads, restored backups and changed ROM names.
- **Discord Highscores**: The scores of the first game of a new table, or after a highscore reset, were not posted.
- **Discord Status**: The status of a table was removed if it was launched while the exit of the last one was processed.
- **DMD Device Settings**: The page showed the values of the previous emulator if the selected one has no `DmdDevice.ini`.
- **DMD Image of VPX 10.9 Backglasses**: A placed DMD kept its position if the DMD image was replaced by one of another size
  or deleted. It is scaled with the new image and removed with the image now.
- **DMD Pack Upload**: Packs inside another folder of the archive were installed into the wrong folder.
- **Drop-In Files**: An installed file was deleted if it was moved to the folder it is already in and overwriting was
  confirmed.
- **Drop-In Files**: Files were also moved or deleted if their installation failed.
- **Drop-In Files**: With a folder per table, PUP packs, ALT sound and other archives were not moved, or later into the
  folder of another table. Table names with characters like `:` did not work.
- **Drop-In Files**: The selected action was not executed for media packs and archives with several asset types.
- **Drop-In Files**: Errors of the selected action were not shown, and moving large files blocked the Studio.
- **Drop-In Menu**: It was not updated anymore after many files were added at once, and was missing if a subfolder could not be
  read.
- **Drop-In Menu**: The marker for new files was also shown after deletions, and "Install" for files that can't be installed.
- **Drop-In Preferences**: Options of an action that was not selected could be changed, which saved another action than the
  one shown.
- **Failed Uploads**: Errors of asset uploads were only written into the log, and archives without a matching file were
  reported as installed.
- **Folder Monitoring**: Drop-in, media and highscore folders were not monitored anymore after an error.
- **Hide ScoreView**: Showing the ScoreView again restores the former output of the table.
- Highscore cards and wheels were not updated in the `medias` folder of VPX 10.9 tables after they were generated, and VPX
  showed the video of the same screen instead.
- **Highscore Monitoring**: Highscore files next to the tables of VPX 10.8.1 and newer were not monitored.
- **Highscore Reset**: Old scores came back if a table has an NVRAM file next to it and in the VPinMAME folder. The
  highscores of Future Pinball tables were not reset at all.
- **Highscore Reset Dialog**: The information about the resetted NVRAM file was never shown, and the reset value was offered
  for ROM based tables although they ignore it.
- **Highscore Reset of Competitions**: It could run while a table was played or before its last score was read. It waits
  for the end of the game now.
- **Highscores of VPX 10.9**: The shared `VPReg.stg` was read although the table has its own user folder, and a user folder
  created while the server is running was not monitored.
- **iScored**: Future Pinball tables did not get the competition id and the highscore reset.
- **iScored**: Old scores were submitted after uploads, restored backups and changed ROM names, and scores were submitted
  again for the second table if VPX 10.8 and 10.9 share the NVRAM folder.
- **iScored**: The scores of the first game of a new table, or after a highscore reset, were not submitted.
- **iScored**: Tables without a VPS version, e.g. linked by their VPX 10.9 `.info` file, could submit scores to games that are
  restricted to a table version. Set the VPS version of the table if a score is not submitted, the event log shows the reason.
- **iScored**: Only one of several game rooms with the same table was subscribed and got the scores. The highscore reset is
  skipped for a table that is already part of another game room.
- **iScored**: A lower score, or a second one with `vps:singlescore`, could be submitted if a game had several new scores.
- **iScored**: Tables that were installed after the subscription, e.g. a VPX 10.9 copy, were missing in playlists and the filter.
- **iScored**: Badge, tags and competition id stayed on additional copies of a table and after its VPS version was changed.
- **iScored**: The scheduled synchronization did not remove subscriptions of removed or hidden games.
- **iScored**: The processing of the table exit could hang if iScored did not respond.
- **iScored**: The list could not be sorted by table or creation date if it has games without a subscription.
- **iScored Playlist Templates**: The playlists were always empty.
- **Key Bindings**: The key "Q" was ignored during a game, also if it does not exit the table.
- **Linux Server Update**: The configuration in `resources/system-linux.properties` was replaced with the template.
- **Live Tracking**: The plugins of a VPX 10.9 installation were uninstalled if its emulator was not configured, because
  the version of another VPX was checked.
- **Live Tracking**: With several VPX installations, the plugins stayed in the old installation after a newer one was
  added. They are removed there now, and the original PinMAME plugin is restored.
- **Live Tracking**: An old score-server plugin of the Achievement Watcher is switched off if it was built for another
  VPX version.
- **Live Tracking**: VPX 10.9 reported a game while the ROM was starting, which was counted if it lasted long enough.
- **Live Tracking**: An empty value of the PinMAME plugin in the `VPinballX.ini` of VPX 10.9 was read as disabled.
- **Live Tracking**: The VPX plugins of an older VPX 10.9 build could be installed although newer matching ones were
  available.
- **Live Tracking**: The score-server and PinMAME plugins were enabled again after they had been disabled in VPX. They stay
  disabled now, the achievements preferences show it and "Install / Repair" enables them again.
- **Live Tracking**: VPX 10.9 could crash when a table was closed with the score-server plugin enabled.
- **Logging**: Errors of background tasks in the Studio are written to the log.
- **Media Packs**: `.vbs`, `.nix`, `.scv` and `.cfg` files were not listed, and the target folders were wrong for files that
  are installed next to the table. Scripts of PUP packs were installed as table script.
- **Media Previews**: The loading animation did not stop if an image or video could not be loaded, and the retry for audio
  files blocked the Studio.
- **Media Recorder**: The table row still showed the old media after a recording. It is refreshed now as soon as the
  recording of the table has finished, also if several tables are recorded.
- **Media Recorder**: If the emulator was closed or crashed during a recording, the desktop was saved as media. The recording
  is reported as failed now and the existing media is kept.
- **Media Recorder**: The options of a screen were lost if the screen was not available when the recorder was opened. Changes
  of the "Screens" view and monitors turned on later are shown without a restart.
- **Media Recorder**: The "-Primary" option is hidden for VPX 10.9 tables, because VPX does not support it anymore.
- **Media Recorder for VPX 10.9**: The loading screen was recorded, because VPX shows its window before the table is loaded.
  The recorder waits until the `vpinball.log` reports the end of the loading now.
- **Media Recorder for VPX 10.9**: Recordings were black if the renderer of VPX is set to OpenGL, and the content of rotated
  backglass, ScoreView and topper windows was rotated twice.
- **Media Recorder in Standalone Mode**: The windows of the first VPX installation were used for all tables, and the `.ini`
  file of the table was ignored. The recorder uses the windows VPX really shows now. Screens without a window are skipped
  and listed after the recording, instead of recording the desktop.
- **Media Recorder in Standalone Mode**: "Overwrite" could delete the media of other tables in the same folder.
- **Media Recorder in Standalone Mode**: "If Missing" and the auto-selection skipped the ScoreView if there was only
  `(DMD)` or `(FullDMD)` media, which VPX 10.9 does not show.
- **Move, Copy and Clone Table**: The competition badge became a permanent part of the copied wheel icon.
- **Move Table**: Competitions and the score history were lost. A copied table does not take part in the competitions of
  the original anymore, except for iScored.
- **Music**: Music in the `music` folder next to a VPX 10.9 table was not found and reported as missing.
- **Music Upload**: The dialog showed the wrong target folder, and nothing was installed if VPX had no `Music` folder.
- **Mute State**: Opening the preferences menu caused a server error without an audio device or on Linux.
- **Notification Icons**: Only PNG wheels are used as icons. If the wheel of a table is animated or in another format, the
  first PNG wheel of the table is shown, or no icon if there is none.
- **NVOffset**: The offset is also set in the `.vbs` file VPX runs instead of the table script.
- **NVOffset**: The highscores were read from the wrong NVRAM file if the table uses the PinMAME plugin of VPX 10.9, which
  ignores the NVOffset.
- **NVRAM Files with NVOffset**: The highscores could not be read if the ROM of the table has an alias.
- **Offline Competitions**: Default scores of the ROM and scores from before the start could win if the table had not been
  scanned before.
- **Offline Competitions**: The table selection shows the emulator of tables that are installed more than once.
- **Patches**: "Patch and Replace" kept the old script override of the table, which VPX runs instead of the patched script,
  ignored the backup and patch version settings and did not scan the table again. An empty result replaced the table file.
  The highscores of the table are kept now.
- **Pause Menu**: Tutorials were not shown on the selected screen in Standalone mode. If the table does not use the screen,
  they are menu items now.
- **Pause Menu**: With "Show pause menu instead of overlay", the overlay did not open while VPX showed its own frontend in
  Standalone mode.
- **Pause Menu**: It stayed open if a table returned to the frontend of VPX in Standalone mode.
- **Pause Menu**: A table stayed paused if the pause menu could not be shown.
- **PinballX**: The launch and exit events of tables were rejected by the server, so the pause menu, the highscore detection
  and the event log did not work.
- **Player Ranking**: Scores were counted twice for tables that share a highscore file, e.g. if VPX 10.8 and 10.9 use the
  same NVRAM folder.
- **Player Scores**: The list showed the date of the first table scan instead of the date of the score.
- **Players View**: Searching for initials with capital letters found nothing, new players were not selected, and there was
  no message if a player could not be deleted.
- **Playlists**: The "Playlists" section of the table sidebar stayed locked after it had been opened while the frontend was
  running.
- **Playlists**: The reload button of the playlist manager could reload endlessly if no playlist was selected (PinballX).
- **Playlists**: Playlists with names like "Ärger" caused an error, because there is no icon for the first letter.
- **.pov and .res Upload**: The dialogs show if VPX does not use the file.
- **POV Files**: The `.pov` file was deleted and all running VPX instances were terminated if the export failed. VPX 10.8 and newer
  don't export `.pov` files anymore.
- **PUP Packs**: PUP packs uploaded on their own were not copied into the `pupvideos` folder of VPX 10.9 tables.
- **PUP Packs in Standalone Mode**: PUP pack uploads were reported as successful, but nothing was installed.
- **PUP Packs of VPX 10.9**: The table overview did not show packs in the `pupvideos` folder next to the table.
- **Recent Highscores**: `???` scores credited to a player were missing if the list is filtered by the players.
- **Replace Table**: The highscores (NVRAM) and `.cfg` file of the table were overwritten with the ones of the archive. The
  lines of an uploaded `alias.txt` were not added to the existing file.
- **Replace Table**: The `.vbs` file of another table in the tables folder could be deleted.
- **Replace Table with Script Overrides**: Scripts in the `user` and `scripts` folders next to the table and the script
  named after the folder were still used after the table was replaced.
- **Reset Key in Standalone Mode**: VPX was started again after it was terminated.
- **Restore Backup**: Only some of the media was restored if a screen has several files.
- **Restore Backup as New Table**: The table shared the folder, and so the highscores, of the installed one on VPX 10.9.
- **Restore Backup for VPX 10.9**: Highscores of EM tables were lost, split ROMs were restored without their parent ROM, the
  DMD was not placed on the backglass, and the play counters of the `.info` file were lost.
- **Restore Backup of VPX 10.9 Tables for VPX 10.8**: Additional ROMs, samples, scripts and user files were left out.
- **Restore Backup over an Existing Table**: The `.ini` file of the VPX profile and other files in the table folder were not
  replaced. A table restored into its own folder was not found again and installed a second time.
- **Restore Players**: Restoring a backup could create a second default player or select the wrong active player.
- **ROM Aliases**: Deleting an alias also deleted other aliases that contain its name. The alias is also removed from the
  `alias.txt` of the PinMAME plugin.
- **ROM Upload**: Failed if "All VPX Tables" was selected.
- **ROM Validation**: Tables with an own ROM file were reported if the shared VPinMAME folder has an invalid ROM with the
  same name.
- **ROM Validation**: ROMs in the folder set for the PinMAME plugin of VPX 10.9 were not checked.
- **Score Status**: The table data dialog showed "ROM not found" for ROMs that are only next to the table and for ROM
  aliases.
- **ScoreView Priorities of VPX 10.9**: Priorities in the `.ini` file of a table were ignored by the backglass validation,
  "Place DMD" and the "DMD Position" dialog. If a table has its own ones, they are changed there.
- **Screenshot Key**: The screenshots included the screens that are disabled in the cabinet monitor.
- **Screenshots**: The playfield was turned sideways if Windows uses the portrait mode, and a single failed screen removed the
  summary image. Failed downloads show an error now, and "All Monitors" takes screenshots of the monitors.
- **Script Options**: Options were not applied by VPX 10.8.1 and newer, because it uses other names and values in the ini file.
  The ini VPX uses for the table is read now, only changed options are written and nothing is saved while VPX is running.
- **Table Clones**: "Clone Table" was disabled for tables in subfolders.
- **Table Data Section**: The upload buttons stayed disabled after the selection was cleared, and some fields kept the
  values of the previous table.
- **Table .ini Upload**: The uploaded file had no effect if the table has an `.ini` file for the VPX profile.
- **Table Launch of Pinball FX / Pinball M**: Tables were launched from the Studio with their name instead of their
  table id.
- **Table Launch on Linux/macOS**: Tables launched from the Studio were treated as exited after 90 seconds, so
  highscores were not scanned when the game was actually closed.
- **Table Overview Sorting**: Sorting by backup date, status and launch audio used wrong or incomplete values.
- **Table Scan**: The ROM, music and other script details are read from the `.vbs` file if VPX runs it instead of the script of the
  table. The table is scanned again if the file is uploaded or edited.
- **Table Scripts**: Opening, saving or changing the script of a table deleted or replaced a `.vbs` file next to it, which VPX
  runs instead of the table script. It is kept now, and the script editor opens the script VPX runs.
- **Table Upload**: Folders deselected in the asset filter were installed anyway.
- **Table Upload of VPX 10.9 Archives**: PinMAME samples were left out, archives of tables without a ROM were not recognized,
  and the `.info` file was not used if the table got another name.
- **Table Upload with .ini File**: Window positions of VPX 10.8 are removed for VPX 10.9, which would show these windows on
  the main screen. The upload dialog could show the name of an `.ini` file that is not the one of the table.
- **Table Validators**: The check "No PUP pack and no directb2s file found" could not be disabled for all tables. It has a
  checkbox in the table validator preferences again.
- **Terminated Tables**: Tables closed by stopping the emulators in VPin Studio were not evaluated: achievements and
  highscores of the game were lost. The same happened if another table was launched from the Studio.
- **Text Editor**: The embedded text editor only remembered its position. The size is restored now too, and the window can
  be maximized.
- The designer did not show wheels in the WebP format, and no wheel at all if the frontend uses a video.
- The "Other media" layer could show another image than the frontend, or the generated card itself.
- **Update Check**: It failed if GitHub did not return a version, and versions like 6.2.0.1 were not detected as newer.
- **Updates**: The update dialog waited forever if a download failed. It shows an error now.
- **Visual Pinball Detection**: Installations that only have VPX 10.9 were not detected.
- **Visual Pinball Emulators**: The "Visual Pinball" tab of the "Updates" view did not list emulators that were created
  in the "Emulators" view until the next start, and still listed deleted ones.
- **Visual Pinball Installation**: Files were only partly replaced if VPX was running, the installation is not started then.
- **Visual Pinball Plugins**: Plugins that were replaced by newer ones (B2SLegacy, ScoreView) stayed after an update. They
  are moved to the folder `plugins.old`.
- **Visual Pinball Updates**: The WebAssembly package was preselected for VPX 10.9 instead of the Windows one.
- **VPin Mania**: Changed or deleted players were still used for the highscore synchronization until the server restart.
- **VPin Mania Cabinet**: A changed cabinet name or "Cabinet Search" setting could be reverted by the server.
- **VPin Mania Challenges**: Old scores of a table could count for a running challenge, and new scores below the own
  highscore did not count.
- **VPin Mania Highscores**: Scores were lost if VPin Mania was not available for a moment. They are submitted later now,
  also after a restart of the server.
- **VPin Mania in Standalone Mode**: Tables launched from the Studio were not counted as played.
- **VPin Mania Online Status**: "Show Online Status" had no effect, the cabinet was always shown as online.
- **VPin Mania Performance**: The players view, the settings and the start of the Studio don't freeze anymore if VPin Mania
  is slow, and imports of many tables send the table list only once.
- **VPin Mania Privacy Settings**: "Submit All Highscores" could be enabled again by changing another option. The table list
  and the ratings are removed from VPin Mania as soon as their options are disabled.
- **VPin Mania Registration**: A failed deletion of the cabinet can be repeated, and open-ended challenges are removed with
  the registration. Canceling the deletion does not close the settings anymore.
- **VPin Mania Scores in the Pause Menu**: They were not updated until the restart of the server.
- **VPinballX.ini Button**: It was disabled if only VPX 10.9 has a settings file.
- **VPX 10.9 Settings**: The ScoreView priorities and the backglass settings are not saved anymore while VPX is running,
  because VPX overwrites them when it exits.
- **VPX 10.9 Table Detection**: Running tables were not detected with the latest VPX 10.9 builds because the title of
  the player window has changed, so recordings failed with "the table could not be launched". The launch script of new
  VPX 10.9 emulators for PinUP Popper uses the new title too.
- **VPX 10.9 Validation**: "Colorize DMD not enabled", "External DMD not enabled", "DMD device files missing", the ALT
  sound mode and "Force Stereo" were reported although the plugins of VPX 10.9 don't use them. They are only checked for
  tables that use VPinMAME now.
- **.vpxz Files**: The `.ini` and `.vbs` files VPX uses for the table were not always packaged, and tables with a ROM alias did not
  find their ROM.
- **VR .ini Files**: The VR `.ini` had no effect if the table has an `.ini` file for the VPX profile, and it was created
  empty if the table only uses the `.ini` file of its folder.
- **VR Mode**: It could be switched while VPX is running, which then overwrote the restored `VPinballX.ini`.
- **VR Mode**: Tables played in VR with VPX 10.9 were not detected as running. The VR mode could be switched while playing,
  which overwrote the `VPinballX.ini`, and tables launched from the Studio got their desktop `.ini` back after 90 seconds.
- **VR Mode**: VR is enabled in the `VPinballX.ini` of VPX 10.9, tables were started on the desktop without an uploaded VR
  file. The VR file is optional now and only its values are set, so plugins, windows and inputs are the same in both modes.
- **VR Mode**: The wrong `VPinballX.ini` was changed if the VR launch script starts another VPX version.
- **VR Mode**: The default VR launch script of VPX 10.9 waited for the desktop window, which does not exist in VR.
- **VR Mode**: A warning is shown if a VPX 10.9 build without VR support is started, only the BGFX build has it.
- **VR Mode**: The media recorder does not start VPX tables in VR mode anymore.
- **Window Positions**: Positions on monitors above the primary monitor were not saved. The main window is shown on the
  primary monitor if its last monitor is not connected anymore.
- **Window Restore**: A window opened in full size jumped to the primary monitor when it was restored.
- **WOVP**: The telemetry had no effect if the table has a `.vbs` file, and it was not removed from tables that had been
  moved. The script check of the challenges uses the `.vbs` file too.
- **WOVP and VPin Mania Challenges**: Only one of several installed copies of a table was supported.
