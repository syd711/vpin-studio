## Release Notes 6.5.1

### Moving Tables to VPX 10.9

- **Popper Data**: Moved tables keep their number of plays, time played, playlists, favorites and the date they have been
  added. SQL playlists that only select the old emulator can include the new one. Except for the date and the SQL
  playlists, this also works for PinballX, PinballY and Standalone.
  (inspired by [Ltek/vpx-migration-wizard](https://github.com/Ltek/vpx-migration-wizard))
- **Update Changed Files**: If you changed a table after copying it, copy it again and choose "Update Changed Files". Only
  the newer files are copied, settings and highscores of the copy are kept.
  (inspired by [Ltek/vpx-migration-wizard](https://github.com/Ltek/vpx-migration-wizard))
- **Disk Space**: The dialog warns you before the files are copied if there is probably not enough free disk space.
  (inspired by [Ltek/vpx-migration-wizard](https://github.com/Ltek/vpx-migration-wizard))
- **DMD on PUP Packs**: The DMD position is written into the `displays.pup` of PUP packs that are shown on the ScoreView, so the
  DMD is not covered anymore. The cutout for the DMD is searched in the video or image of the pack; if it is not clear, the
  position of VPX 10.8 is used. For existing tables, use "Use DMD Position" in the popover of the status icon. It asks you to
  check the position if it is uncertain.
  (inspired by [Ltek/vpx-migration-wizard](https://github.com/Ltek/vpx-migration-wizard), [Ltek/vpx-screen-manager](https://github.com/Ltek/vpx-screen-manager))
- **Input Settings**: The VPX settings in the System Manager detect plunger, nudge and button settings that have been saved
  into a `VPinballX.ini` your frontend does not use, and copy them to the right one.
  (inspired by [Ltek/vpx-migration-wizard](https://github.com/Ltek/vpx-migration-wizard))
- **Keys of VPX 10.8**: VPX 10.9 ignores the keys and the tilt setting of VPX 10.8. The VPX settings in the System Manager show
  which ones are missing and convert them. Settings you have made in VPX 10.9 are kept. Plunger and nudge have to be set up in
  VPX (F12).
- **DOF Plugin**: If DOF is installed but the DOF plugin of VPX 10.9 is off, you are notified in the plugin list and the DOF
  preferences. The plugin can be enabled with a copy of your existing DOF config, without an API key.
- **Sound Devices**: Sound device settings of older versions are reported, VPX 10.9 uses the default device of Windows for them.
- **AI Assistants**: New tools check the VPX settings, fix their findings and enable VPX plugins. The changes need the "Settings"
  permission.
- **Score Displays**: Invalid `.nix` files are reported with the line number.
  (inspired by [Ltek/vpx-migration-wizard](https://github.com/Ltek/vpx-migration-wizard))

### VPMU

- **New Machines**: The ROMs of new machines are known as soon as VPMU is updated, you do not need a new VPin Studio version for them.
  (inspired by [Ltek/vpmu-manager](https://github.com/Ltek/vpmu-manager))
- **Create ROM**: The dialog shows which files and how many keys a machine needs, the size of the download, and a link to the
  page of the manufacturer. The zip files of Barrels of Fun (Dune, Winchester Mystery House) can be selected directly.
  (inspired by [Ltek/vpmu-manager](https://github.com/Ltek/vpmu-manager))
- **Encrypted Software**: The passphrase and the key of a machine have separate fields, and the dialog warns you if one is empty. If
  VPMU reports a missing or wrong key, the dialog opens again with your input. Uploaded files do not have to be uploaded again.
- **Validations**: The status icon shows if a table needs the VPMU plugin and it is missing or disabled, if the screen of the
  machine has no layout for the ScoreView, and if the script still uses the old start of VPMU. All of them can be fixed from there.
  (inspired by [Ltek/vpmu-manager](https://github.com/Ltek/vpmu-manager))
- **Disk Space**: The large ROMs of VPMU do not need additional space if a table is copied or moved on the same drive.
  (inspired by [Ltek/vpmu-manager](https://github.com/Ltek/vpmu-manager))

### Improvements

- **Table Data**: The `.info` file of VPX 10.9 tables is listed in the "Table Files" of the sidebar and can be edited there, like the
  `.ini` file. The entries in the "Maintenance" context menu have been removed.
- **Table Updates**: If you replace a table and the upload contains an `.ini` or `.nix` file, your existing files are kept by
  default. Deselect "Keep existing .ini and .nix files" in the upload dialog to use the ones of the upload.
- **Existing Table Folders**: The name suggestions for the subfolder in the upload dialog list existing folders that contain the
  same table or have a similar name, so a new version can be added next to the others. "Select existing folder…" offers all
  other folders of the emulator.
- **VPS Version**: The upload dialog selects the VPS version of a new table right away if there is only one for the emulator.
- **Portable VPX Folders**: Folders selected in the VPX settings of the System Manager stay relative to the VPX folder, so the
  installation can be moved to another drive. This needs VPX 10.9 build 7565 or newer.
- **DMD Position**: If the DMD area can't be detected on the DMD image of a VPX 10.9 backglass, e.g. after an upload, the DMD is
  centered on the image and the backglass manager asks you to check the position. It also asks you if the detected area has no
  clear edges and may be a part of the artwork.
  (inspired by [Ltek/vpx-screen-manager](https://github.com/Ltek/vpx-screen-manager))
- **Screen Sizes**: Screens can be resized with one click in the "Screens" view of the System Manager: "Full Size", 16:9, 16:10,
  4:3 or 4:1. "Center" centers them on the monitor.
- **Remote Updates**: B2S Server, B2S Pro, DOFLinx, VPinMAME, FlexDMD and DOF can also be installed and updated from a remote
  client. The tab shows if something has to be started on the cabinet afterwards. DOFLinx can also be restarted remotely.
- **Component Updates**: "Simulate" and "Install" list the new, overwritten and kept files in groups that can be filtered, like the
  comparison.
- **Table Issues**: The popover of the status icon stays open if an issue is dismissed. The issue fades out and the popover gets
  smaller.

### Fixes

- **VPMU**: The Super Limited Edition of Batman 66 is played from the ROM of the Limited Edition and is no longer reported as
  missing.
  (inspired by [Ltek/vpmu-manager](https://github.com/Ltek/vpmu-manager))
- **VPMU Highscores**: Creating the first ROM of a table could hide its existing highscores and PinMAME settings.
  (inspired by [Ltek/vpmu-manager](https://github.com/Ltek/vpmu-manager))
- **VPMU Plugin**: The plugin of an own VPMU 1.4.8 installation is recognized and no longer replaced.
  (inspired by [Ltek/vpmu-manager](https://github.com/Ltek/vpmu-manager))

- **Server Start**: The server did not start if the tables of its database `vpin-studio.db` had more than 500 columns in total, e.g.
  because of additional tables.
- **Table Upload**: The dialog ignored the emulator selected in the table overview if no table was selected, so a new table could
  end up in the folder of another emulator, e.g. VPX 10.8 instead of 10.9. It also remembers the emulator of the last upload now.
- **VPMU Uploads**: The `override.cfg` of a table upload, e.g. of Winchester Mystery House, was installed into the `cfg` folder
  instead of next to the ROM, so the hidden window of the game could take the keyboard focus from VPX. The file is also kept if
  the table is copied, moved or cloned.
- **Drop-Ins**: No error is shown anymore after an installation if installed files should be moved to a folder, but no folder is
  selected in the client settings. The file stays in the drop-in folder.
- **Table Filter**: The table list could show all tables after a table upload, although a playlist was still selected.
- **Backglass Manager**: Activating another version of a backglass could fail with a "Cannot rename" error on Windows, because
  the highscore monitor was checking the temporary file at the same time.
- **Video Previews**: VPin Studio could freeze when a video preview was closed while the video was still loading and the server had
  stopped sending it.
- **Frozen UI**: If VPin Studio does not respond for more than 10 seconds, the reason is written into the log file, so that it is part
  of a problem report.
- **VPX Settings**: Changes had no effect if the `VPinballX.ini` contained a setting more than once.
  (inspired by [Ltek/vpx-migration-wizard](https://github.com/Ltek/vpx-migration-wizard))
- **VPX Folders**: Folders with special characters, e.g. umlauts, could be reported as missing if the `VPinballX.ini` has been
  written by different builds of VPX 10.9.
- **Portable VPX**: A new `VPinballX.ini` next to the executable is used right away for VPX 10.9 build 7565 and newer, VPX does
  not have to be started first.
- **Achievements**: With live tracking, the notifications of achievements unlocked during a game were only shown after the table was
  closed.
- **Pause Menu**: Tables of VPX 10.8.1 could stay paused after the pause menu or the overlay was closed, if another window of VPX
  had the focus, e.g. a virtual DMD.

---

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
