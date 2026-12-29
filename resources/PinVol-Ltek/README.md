# PinVol (Ltek)

A drop-in extension of [mjr's PinVol 2.3](https://github.com/mjrgh/PinVol), the volume manager for virtual
pinball cabinets. Same `PinVol.exe`, same `PinVolTables.ini`, `PinVolVol.ini` and `PinVolSettings.ini`, same
table keys, so VPin Studio's PinVol page keeps working. On top of mjr's PinVol:

- **It always knows the table.** The **PinVolLink** VPX 10.9 plugin (in this ZIP) tells PinVol which table is
  running. While it runs, that table's level applies whichever window is in front: a B2S, PuP or DMD window
  taking focus no longer switches the level. Without the plugin, PinVol finds the table from VPX's window
  title, as before.
- **Fades** between levels when a table starts or ends (0.4 s by default), instead of jumping. Keys and
  sliders stay instant.
- **Night mode on a schedule**, for example from 22:00 to 08:00. A key press wins until the next change.
- **A measured starting level for new tables** (off until you switch it on). PinVol listens to the first
  minute of a new table and sets the level that matches the tables you already set by ear.
- **No lost edits.** If VPin Studio (or anyone) changes `PinVolTables.ini` while PinVol runs, PinVol keeps
  those changes when it saves its own. A `reload` message reads the files again without a restart.
- Fixes: a table line with a single level is no longer dropped when the file is read; a window title with
  "(Not Responding)" no longer makes a junk entry; the SSF file for Equalizer APO ends with `Channel: all` and
  is written in one step.

**[Download the ZIP](https://github.com/Ltek/PinVol/raw/release-files/PinVol-Ltek-latest.zip)** (PinVol, the
plugin, the install script). History: [CHANGELOG.md](CHANGELOG.md).

## Install

Download **[run-me.bat](https://github.com/Ltek/pinvol/raw/release-files/run-me.bat)** (right-click, *Save link
as*) into any folder and double-click it. It fetches the newest `get-pinvol.ps1` from GitHub and runs it.

Or in PowerShell:

```powershell
irm https://raw.githubusercontent.com/Ltek/pinvol/main/tools/get-pinvol.ps1 -OutFile get-pinvol.ps1
powershell -ExecutionPolicy Bypass -File .\get-pinvol.ps1
```

Run without options, it asks: **1. Report** (lists every folder and file an install would use, in
`pinvol-report-<time>.txt` next to `run-me.bat`, and changes nothing) or **2. Install or update**. `-Report` and
`-Install` skip the question.

The install finds where PinVol is running from (or, if it isn't running, where it is installed) and
installs PinVol (Ltek) there, after asking. It downloads the newest ZIP from GitHub, checks it against GitHub's
hash, closes PinVol the normal way (it saves first), keeps the old `PinVol.exe` in `_previous\<version>`, keeps
your `.ini` files, copies the PinVolLink plugin into VPX's `plugins` folder and starts PinVol again. Options:
`-Target <folder>`, `-VpxFolder <VPX folder>`.

**With VPin Studio:** VPin Studio runs its own copy of PinVol from its `resources` folder and puts that
`PinVol.exe` back every time it starts. So when PinVol runs from there, the script installs into
`C:\vPinball\PinVol-Ltek` instead and copies your levels, keys and sound cards along (the originals stay).
Then:

1. With VPin Studio running, press **Use with VPin Studio** on PinVol's App Config tab (or run `run-me.bat`
   again and choose **3**). It
   moves Studio's PinVol levels and settings over and sets Studio's **Preferences > PinVol > installation
   folder** to `C:\vPinball\PinVol-Ltek`. `use-with-vpin-studio.ps1 -Undo` switches Studio back.

The script also finds VPX 10.9 (a running VPX, else a scan of the drives for `Settings\10.9\VPinballX.ini`),
copies the PinVolLink plugin into its `plugins` folder and switches it on (`[Plugin.PinVolLink] Enable = 1`)
in each `VPinballX.ini` VPX may read, after backing each one up. Close VPX first.

From a ZIP you downloaded yourself: unzip it and run `install-pinvol.ps1` in that folder (default target
`C:\vPinball\PinVol-Ltek`; `-Target` for another).

To go back to mjr's PinVol, clear the folder in VPin Studio's preferences. `PinVolExtras.ini` is the only new
file; mjr's PinVol ignores it.

## Settings

All new settings are on the **Advanced** and **App Config** tabs in PinVol's window (show the settings with the link at the
bottom). They are saved in `PinVolExtras.ini`, not `PinVolSettings.ini`, because mjr's PinVol reports lines it
doesn't know there as errors.

| Setting | Default | |
|---|---|---|
| Fade when the table changes | 400 ms | 0 = off |
| Night mode from / to | off, 22:00 to 08:00 | On at *from*, off at *to*; on when PinVol starts inside the window |
| Set the level of new tables by measuring them | off | See below |
| Debug overlay | off | Shows each detected table for 6 s: red box = from the VPX plugin, orange = from a table message, grey = from the window title |

The tray icon's menu also has **Measure this table again**, **Check sound capture (6 s)**, **Reload the .ini
files** and **Check for update**.

### Updates

PinVol looks for a newer version on GitHub 30 s after it starts. When there is one, the button at the top
right of the App Config tab says **Update to &lt;version&gt;**; otherwise **Check for update** looks now. The
download is checked against GitHub's hash, PinVol closes, `update-pinvol.ps1` installs the new `PinVol.exe`
(the old one is kept in `_previous\<version>`), updates the PinVolLink plugin unless VPX is running, and starts
PinVol again. Your `.ini` files are not touched. The same script works by hand, in PinVol's folder:

```powershell
powershell -ExecutionPolicy Bypass -File .\update-pinvol.ps1
```

It writes `pinvol-update.log`. To stop the check at start, add `UpdateCheck = False` under `[Settings]` in
`PinVolExtras.ini`.

### Measured level for new tables

When a table with no saved level starts, it plays at the Default level while PinVol listens for 45 s
(starting 10 s in, after loading) to what the main sound card plays: the table, PuP and B2S together. The
loudness is measured as in ITU-R BS.1770 / EBU R128. PinVol then fades to the level that brings the table to
the loudness of the tables you set by ear, and marks it *measured*. Once you change a table's level yourself
(keys, slider, VPin Studio), PinVol never changes it again.

To learn what "right" means on your cabinet, PinVol also measures, once and without changing anything, each
table whose level you set. Until 5 of those are measured, new tables keep the Default level. Tables still at
the Default level don't count: their level was never chosen.

Before relying on it, run **Check sound capture** once from the tray menu while something plays steadily
(a front-end video is fine). It finds out whether Windows hands PinVol the sound before or after the volume
control, which the maths needs. Every measurement is written to PinVol's log.

### What PinVol saw

PinVol's log (main window, **View log**, or `PinVol.log` next to `PinVol.exe`) has a line for every table that
starts and ends and where PinVol got it from, for example:

```
Message: table start VP.TRON_NEON-3.0 (VPX process 8124)
Now: VP.TRON_NEON-3.0 (VPX plugin), level 16%; was PinUP Popper
Message: table end VP.TRON_NEON-3.0
Now: PinUP Popper (window title), level 12%; was VP.TRON_NEON-3.0
```

With the **Debug overlay** on, the same shows on screen as it happens. The plugin writes what it sends to
VPX's `vpinball.log` too.

## Messages

PinVol listens on its mailslot `\\.\mailslot\Pinscape.PinVol` (UTF-16LE, one message per write). mjr's
PinVol ignores messages it doesn't know, so a sender works with either version.

| Message | Meaning |
|---|---|
| `table start <pid>\|<path>\|<title>` | This table is running now. `<pid>`: VPX's process ID, empty if the sender doesn't know it. `<path>`: the full `.vpx` path. `<title>`: for the display, may be empty. |
| `table end <pid>` | That table ended (`<pid>` may be empty). |
| `quit` | Close PinVol the normal way (it saves first). The install and update scripts send it. |
| `reload` | Read `PinVolTables.ini`, `PinVolVol.ini` and `PinVolExtras.ini` again and apply the current table's level. Settings in `PinVolSettings.ini` (keys, sound cards) still need a restart. |

The key is `VP.` + the file name without `.vpx`, with trailing `]` and `*` removed: the key PinVol has always
made from VPX's window title, and the one VPin Studio uses. A repeated `table start` for the same table changes
nothing (the plugin repeats it every 5 s, in case PinVol was restarted). A table ends on `table end`, when its
process is gone, or, without a process ID, when no VPX process has run for 5 s.

To try it without VPX: `.\pinvol-send-msg.ps1 start "C:\Tables\Some Table.vpx"`, `.\pinvol-send-msg.ps1 end`,
`.\pinvol-send-msg.ps1 reload`. Each message shows in PinVol's log.

## Other emulators (PinUP Popper launch scripts)

For VPX nothing is needed: PinVolLink reports every table. Future Pinball, Pinball FX, MAME and other
emulators have no plugin, and PinVol finds their tables from the window title (as mjr's PinVol does), once the
game window is in front. To tell PinVol the table as Popper starts it, add a line to the emulator's launch and
close scripts in PinUP Popper (Popper Setup > Emulators > the emulator > Launch Setup), next to VPin Studio's
`curl` lines (keep those: they tell VPin Studio, not PinVol).

Launch script, before the line that starts the emulator:

```bat
powershell -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File "C:\vPinball\PinVol-Ltek\pinvol-send-msg.ps1" start "[GAMEFULLNAME]" -Title "[GAMENAME]" -Quiet
```

Close script:

```bat
powershell -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File "C:\vPinball\PinVol-Ltek\pinvol-send-msg.ps1" end -Quiet
```

- `-Quiet`: no output and no error, also when PinVol isn't running, so it never holds up the launch.
- The level is saved under `FP.<file name>` for a `.fpt` file and `VP.<file name>` for anything else, a
  different key from the one the window title gives (for example `FX3.<table>`): set the level once more for
  each table started this way.
- PowerShell takes about a second to start.
- If VPin Studio one day passes its game launch and exit on to PinVol, these lines aren't needed.

## Building

On Linux or Windows with the .NET 8 SDK (PinVol itself targets .NET Framework 4.8):

```bash
dotnet test PinVol.Tests/PinVol.Tests.csproj        # the logic in PinVol.Core
dotnet build PinVol.Ltek.csproj -c Release           # bin/Release/PinVol.exe (one file, libraries embedded)
tools/build-plugin.sh                                # the plugin, cross-compiled with Zig
tools/package.sh                                     # all of it, into release/PinVol-Ltek-<version>.zip
```

`PinVol.Ltek.csproj` builds mjr's sources plus the new files; his `PinVol/PinVol.csproj` is unchanged and
doesn't know them. New code lives in `PinVol.Core/` (no Windows calls, tested here) and `PinVol/Ltek/`; mjr's
files only get small hooks marked `PinVol (Ltek)`, so his updates merge cleanly.

## Credits and licence

PinVol is by Michael J Roberts (mjr), MIT licence ([LICENSE.txt](LICENSE.txt)); the Ltek changes are under the
same licence. The PinVolLink plugin (`plugin/`) is GPLv3, because VPX's plugin headers are
([plugin/LICENSE](plugin/LICENSE)). Loudness measurement after ITU-R BS.1770-4; the K-weighting coefficients
for other sample rates are worked out the way libebur128 does. NAudio (MIT) captures the sound.

## mjr's README

PinVol - Audio volume manager for virtual pinball cabinets

For setup instructions, please see http://mjrnet.org/pinscape/PinVol.html

PinVol is a little helper program that makes it easier to control the
audio volume on a virtual pinball cabinet.  It does several things
that are useful in a pin cab environment:

- Hotkey volume controls: PinVol lets you control the master
  Windows audio volume level using hotkeys of your choice.  You
  can assign keys that are mapped to your cabinet buttons, so
  that you can adjust the volume level with cabinet butons
  rather than by fiddling with the speaker volume knob.

  If you're using a controller that has a "Shift" button that
  allows you to assign two meanings per button, you can make
  the volume controls nicely inconspicuous, but still readily
  available, by assigning them to shifted buttons.

- Joystick button volume controls: alternatively, if your cabinet 
  buttons are connected via a joystick interface, you can assign
  joystick buttons as the volume controls.

- Per-table volume levels: PinVol keeps track of which Visual
  Pinball table is loaded, and remembers the last volume level
  for each table separately.  Whenever you load a table, PinVol
  automatically restores the volume level from the last time you
  were playing that table.  This helps equalize the volume level
  from one table to the next.  Once you've set the levels for the
  tables you play, you won't have to keep making adjustments every
  time you switch games, since your preferred level for each table
  is automatically restored when the table starts.  A separately
  adjustable Default Volume level is used for tables that don't 
  have their own PinVol settings yet.

- A separate master volume level: PinVol has separate "Global" and
  "Table" volume levels.  The individual table volume levels
  described above are stored as percentages of the global level, 
  so you can easily make EVERYTHING louder or quieter simply by
  adjusting the global level.  The per-table memory is still there
  to equalize the level across tables.

- Surround Sound Feedback (SSF) support: if you have a 7.1 surround
  sound system, PinVol lets you adjust the volume levels for each
  of the surround channels independently, to optimize the volume
  balance for table sound effects.  As with the other volume level
  settings, this is stored on a per-table basis, so that you can
  adjust each table for the best sound.  To use this feature, you
  must first install EqualizerAPO, a separate program (also free
  and open-source) that you can get from SourceForge.net.  This
  feature was added in January 2021 courtesy of mrloofer.

- Night mode support: PinVol keeps a separate Global volume level
  for night mode, so that you can switch to quieter play with a
  single button press.  When you want to go back to normal play,
  just press the button again, and the previous Global volume
  level is restored.  If you're using a Pinscape controller,
  PinVol will automatically sense when you engage Night Mode
  on the Pinscape unit, so you don't even need to assign a PinVol
  button for Night Mode in this case.

- Multiple sound card support: if you have separate sounds cards
  for the backbox speakers and in-cabinet effects speakers, you
  can control the volume level on both at the same time with the
  one set of buttons.  You can choose which sound cards are
  included in the volume controls.

- PinballY integration: PinballY sends PinVol information on the
  title of each game it launches, which lets PinVol display the
  friendly game title instead of just the filename.
