# PinVolLink

A Visual Pinball X 10.9 plugin that tells [PinVol (Ltek)](https://github.com/Ltek/PinVol) which table is
running, so PinVol applies that table's volume level whichever window is in front, and knows at once when the
table ends.

- On game start it sends `table start <pid>|<path>|<title>` to PinVol's mailslot (`\\.\mailslot\Pinscape.PinVol`,
  UTF-16LE), and repeats it every 5 s while the table runs: a message sent while PinVol isn't running is lost,
  and VPin Studio restarts PinVol when it saves PinVol's settings.
- On game end, and when VPX unloads the plugin, it sends `table end <pid>`. If VPX crashes, PinVol notices
  the process is gone.
- No settings. Nothing happens if PinVol isn't running; mjr's PinVol ignores the messages.

## Install

1. Copy the `pinvollink` folder into VPX's `plugins` folder, so you have
   `...\plugins\pinvollink\plugin.cfg` and `plugin-pinvollink64.dll`.
2. Switch it on in `VPinballX.ini`:

   ```ini
   [Plugin.PinVolLink]
   Enable = 1
   ```

VPX's log (`vpinball.log`) shows each message the plugin sends.

## Building

`tools/build-plugin.sh` in the PinVol repo cross-compiles it for Windows x64 with Zig and runs the message
tests (`src/MessagesTest.cpp`) on the build machine. The messages are built in `src/Messages.h`, which has no
Windows calls.

## Licence

GPLv3 ([LICENSE](LICENSE)), because VPX's plugin headers in `include/plugins` are.
