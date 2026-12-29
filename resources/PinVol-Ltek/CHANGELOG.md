# Changelog

## v2026.12.26.22

- `send-msg.ps1` is now `pinvol-send-msg.ps1`, with `-Quiet` for front-end launch scripts (no output, never
  fails). The README's new "Other emulators" section has the PinUP Popper launch and close lines for
  emulators without the plugin.

## v2026.12.26.21

- PinVolLink reports the table as soon as VPX starts, from VPX's command line (`-play "<table>.vpx"`, as Popper
  and VPin Studio start it), instead of only when the game starts after loading. PinVol sets the table's level
  4 to 7 s sooner, while the table loads (its loading video and sounds play at the table's level). The game
  start that follows is the same table, so nothing changes then. Tables opened from VPX's own menu are still
  reported at game start.
- PinVol updates the plugin itself at its next start (it's older than PinVol).

## v2026.12.26.20

- Text size takes any value from 100 to 200 % (arrows in steps of 5, or type it), and **Apply** restarts
  PinVol with it.

## v2026.12.26.19

- New: **Text size** on the App Config tab (100, 125, 150, 175 or 200 %). It scales the whole main window,
  text and controls; PinVol offers to restart to apply it. Saved in PinVolExtras.ini (`TextSize`).

## v2026.12.26.18

- New: **Reset measurements...** (Advanced tab and tray menu). Clears every table's measured loudness, the
  sound capture check's answer (it runs again during the next table) and the sound card's volume curve, so
  measuring starts over. Levels you set yourself are never changed. The levels PinVol set by measuring are
  kept, or, if you answer Yes, measured and set again.

## v2026.12.26.17

- The sound capture check runs by itself during a table, so it works with tables in full screen: 20 s after a
  table starts, once while it isn't known yet whether Windows hands PinVol the sound before or after the
  volume (with measuring on). The tray item is now **Check sound capture (during the next table)**. The sound
  dips 6 dB for 3 s; the result goes to PinVol's log, with the device it used. A measurement it interrupts
  starts over.
- The measuring log line names the sound device it listens to.
- After an update (or the VPin Studio switch) begun while PinVol was in the tray, PinVol starts in the tray
  again (`PinVol.exe /tray`).

## v2026.12.26.16

- Every line in PinVol's log starts with the time (HH:mm:ss.fff), so the delay between a table starting and
  PinVol switching its level can be measured.

## v2026.12.26.15

- Fix: the debug overlay's box for a table start could be hidden behind VPX, which puts its window on top as
  the table starts; only the boxes for Popper and the desktop (grey, window title) were seen. The box now
  takes the top again every 250 ms while it shows.
- Each box shown is also written to the log ("Debug overlay: PinVol: <table> (red, VPX plugin)").

## v2026.12.26.14

- Only one PinVol at a time: a second start (VPin Studio, a script, a double-click) exits at once and writes
  "PinVol start ... skipped: another PinVol is already running (<which>)" to the log. Before, it stopped
  after its first log line, because only one PinVol can open the mailslot.
- `use-with-vpin-studio.ps1` waits 15 s (was 5) for VPin Studio to start PinVol before starting it itself.

## v2026.12.26.13

- PinVolLink is checked 5 s after every start (logged: installed or not, switched on or not, older or not).
  If it's missing, switched off in a VPinballX.ini, or older than this PinVol, PinVol repairs it in the
  background with `install-plugin.ps1` (not while VPX runs; the next start tries again). Off with **Repair
  PinVolLink when PinVol starts** on the App Config tab, for example if you switched the plugin off on purpose.
- The App Config tab is laid out to fit its area (the plugin row was below the bottom).

## v2026.12.26.12

- New: the App Config tab checks the PinVolLink plugin every 10 s: not installed, installed but not switched
  on (and in which VPinballX.ini), or installed and on, with its version and when PinVol last heard from it.
  The button next to it (**Install / Switch on / Update / Reinstall PinVolLink**) runs `install-plugin.ps1`,
  which finds VPX 10.9, copies the plugin into its `plugins` folder and switches it on in each VPinballX.ini
  (backed up first). Not while VPX runs.
- The install and updates keep a copy of the plugin (`pinvollink\`) next to PinVol.exe, for that button.

## v2026.12.26.11

- The new settings are on two tabs: **Advanced** (fade, night schedule, measuring) and **App Config**
  (version, Check for update, VPin Studio, debug overlay).

## v2026.12.26.10

- New: a VPin Studio button (App Config tab). It asks VPin Studio's server which PinVol it uses. **Use
  with VPin Studio** moves Studio's PinVol levels and settings here and points Studio at this PinVol (the same
  as run-me.bat, choice 3); when Studio already uses this one, **Studio: back to its own** switches it back.
  PinVol closes first and starts again at the end; a window shows each step. "VPin Studio: not running" when
  Studio's server doesn't answer.

## v2026.12.25.9

- Fix: the install's question "Install into <folder>?" showed no folder (PowerShell read `$Target?` as one
  variable name).
- VPin Studio's own PinVol is closed by asking VPin Studio (as Studio does it, saving first) instead of being
  force-stopped: it doesn't know the `quit` message and its window is hidden in the tray.

## v2026.12.25.8

- The report (`run-me.bat`, choice 1) is saved next to `run-me.bat` instead of on the Desktop.

## v2026.12.25.7

- New: `use-with-vpin-studio.ps1` (run-me.bat, choice 3) makes VPin Studio use PinVol (Ltek). With Studio
  running, it asks Studio to stop its PinVol, backs up PinVol (Ltek)'s .ini files, copies Studio's
  `PinVolTables.ini`, `PinVolVol.ini` and `PinVolSettings.ini` over (every table level; global, night and
  default levels; keys and sound cards), sets Studio's PinVol installation folder through Studio's own
  settings interface, starts PinVol (Ltek) and checks Studio reads the same number of levels. `-Undo` puts
  Studio back on its own PinVol.

## v2026.12.25.6

- Fix: the VPX search took a VPX 10.8 folder (10.8 has a `plugins` folder too, for B2S and DOF) and could have
  put the plugin there. Only folders whose `VPinballX*.exe` is 10.9 or newer count now (an EXE whose version
  can't be read counts only with a `Settings\10.9` folder).
- New: `run-me.bat`. Double-click it: it fetches the newest `get-pinvol.ps1` from GitHub (or uses the one next
  to it when offline) and runs it, which asks Report or Install. It's in the ZIP and on its own on the
  release-files branch.

## v2026.12.25.5

- The install finds VPX 10.9 by itself: a running VPX, the folder saved last time, else a scan of the fixed
  drives (3 folders deep) for `<folder>\Settings\10.9\VPinballX.ini` or `VPinballX*.exe` next to a `plugins`
  folder. With more than one, it asks.
- It copies PinVolLink into that VPX's `plugins` folder (an older copy goes to `<VPX>\_previous`) and
  switches it on (`[Plugin.PinVolLink] Enable = 1`) in each `VPinballX.ini` that VPX may read: the Unified
  layout's `Settings\10.9` and `%APPDATA%\VPinballX\10.9`. Each file is backed up first
  (`VPinballX.ini.bak-<time>`). Not while VPX runs, since VPX writes its settings when it exits.
- Updates do the same for the plugin where it is installed.
- `get-pinvol.ps1` run without options asks: **1. Report** or **2. Install or update**. The report
  (`-Report`) changes nothing and writes `pinvol-report-<time>.txt` on the Desktop: which PinVol runs,
  where it would install and why, which `.ini` files are kept or copied from where, which VPX folder gets the
  plugin, which `VPinballX.ini` files would be changed, and VPin Studio's folder.
- The scripts share `pinvol-common.ps1`, with tests (`tools/test-scripts.ps1`).

## v2026.12.25.4

- New: `get-pinvol.ps1`, a one-file first install from GitHub. It finds where PinVol is running from (or
  installed) and installs PinVol (Ltek) there; if that is VPin Studio's resources folder, it installs into
  `C:\vPinball\PinVol-Ltek` instead and copies the levels and settings along. It downloads the newest ZIP,
  checks it against GitHub's hash and runs the ZIP's `install-pinvol.ps1`.
- New: a `quit` message on the mailslot closes PinVol the normal way, saving first. The install and update
  scripts use it instead of closing the window (which did nothing while PinVol sat in the tray, so it was
  force-stopped and could lose the last 5 s of level changes).
- `install-pinvol.ps1` closes every running PinVol first (two would fight over the volume), keeps an old
  `PinVol.exe` in `_previous\<version>`, takes the levels from the running PinVol's folder, doesn't copy the
  plugin while VPX runs, says whether the plugin still needs switching on, and logs to `pinvol-update.log`.

## v2026.12.25.3

- New: updates from GitHub. PinVol looks for a newer version 30 s after it starts (once) and the Automatic
  tab's button then says "Update to <version>"; "Check for update" looks now (also in the tray menu). The
  download is checked against GitHub's hash; PinVol closes, `update-pinvol.ps1` installs it (the old
  PinVol.exe is kept in `_previous\<version>`), updates the PinVolLink plugin if VPX isn't running, and starts
  PinVol again. Levels and settings are not touched. The script also works by hand. Log: `pinvol-update.log`.
- The install script saves VPX's folder in `vpx-folder.txt`, for the plugin update.

## v2026.12.25.2

- New: debug overlay (Automatic tab, off by default). Each change of the current table or program shows a
  box for 6 s on the screen of PinVol's volume display, turned the same way: the table, where PinVol got it
  from and its level. Red with a white border = the VPX plugin, orange = a table message without a process
  ID, grey = the window title, dark yellow = an ignored message. A table that just ended is named in the
  next box.
- The log's "Now:" line also says what was current before ("; was VP.<table>").

## v2026.12.25.1

First PinVol (Ltek) build, based on mjr's PinVol 2.3 (commit 1c0aa8f).

- New: "table start / table end / reload" messages on PinVol's mailslot. While a table is announced, its level
  applies whichever window is in front. The main window shows where the table came from.
- New: the PinVolLink VPX 10.9 plugin sends those messages (repeats "table start" every 5 s).
- New: fade between levels when the table changes (Automatic tab, 400 ms by default).
- New: night mode on a schedule (Automatic tab, off by default).
- New: a measured starting level for new tables (Automatic tab, off by default), with "Measure this table
  again" and "Check sound capture" in the tray menu.
- New: PinVolTables.ini changed by another program (VPin Studio) while PinVol runs is merged before PinVol
  saves, so neither side's edits are lost. The file is written in one step.
- New settings and per-table data go into PinVolExtras.ini.
- Fix: a PinVolTables.ini line with one level is no longer dropped (its secondary level is the primary one).
- Fix: " (Not Responding)" in a window title no longer makes a separate table entry.
- Fix: PinVolSSF.txt ends with "Channel: all", is written in one step and only when it changes; a write
  error is logged instead of stopping PinVol.
- PinVol's log keeps up to 1 MB across starts (was 10 KB).
