# Media Recorder: Functional Analysis (2026-11-29)

Scope: what the recorder does, not how it looks. Covers server `server/recorder/*`, the REST client `restclient/recorder/*`,
`Ffmpeg`, `SystemCommandExecutor`, the frontend connector recording hooks, `InputEventService` (in-game button),
`McpMediaTools.startRecording` and the UI controllers (`RecorderController`, `RecordingProgressDialogController`,
`ScreenRecorderPanelController`, `FFMpegOptionsDialogController`).

## 1. How it works

```
UI RecorderController ──POST /recorder/start──► RecorderService.startRecording
MCP start_recording  ──────────────────────────►   └─ EmulatorRecorderJob (default) | FrontendRecorderJob
Pause-menu record button ─► InputEventService ─► RecorderService.startInGameRecording ─► InGameRecorderJob
                                                     │  (all go to the global single-thread JobQueue)
per game:  launch (emulator directly | frontend + game) ─► wait for emulator (≤60s)
           ─► GameRecorder: one thread per screen ─► ScreenRecorder ─► ffmpeg (gdigrab | ddagrab | nvenc) into %TEMP%/*.mp4
           ─► kill emulator/frontend ─► finalizeRecordings(): copy temp → media folder per write mode
```

- **Capture command**: `getDefaultCommand` picks `OPEN_GL_COMMAND` (ddagrab, when FP runs or the custom launcher name
  contains "gl"), `DEFAULT_COMMAND_NVENC` (NVIDIA found and `nvencEnabled`) or `DEFAULT_COMMAND` (gdigrab + libx264).
  Expert mode replaces it with a user string. Placeholders `[x] [y] [width] [height] [duration] [adapter_idx] [output_idx]`.
- **Success test**: only the temp file length (> 0). The ffmpeg exit code is never read.
- **Write modes**: `ifMissing` (skip if any media exists), `overwrite` (delete `<gameName>.*` in the mp4 folder, then copy),
  `append` (always add a new numbered file).
- **Hooks**: optional start/stop commands, run once per batch.

## 2. Findings

Severity: **High** = loses/corrupts media, kills the user's game or leaves the cabinet broken.
**Medium** = wrong behaviour in realistic setups. **Low** = edge cases, cleanup.

### High

| # | Where | Problem | Effect |
|---|-------|---------|--------|
| H1 | `RecorderController.java:208-216` | The "recording active" confirmation is inverted: `if (result.isEmpty() \|\| !OK) stop`. The OK button is labelled "Stop Recordings". | Clicking **Stop Recordings** keeps the old job running; clicking Cancel/closing **stops** it. In both cases the new recording dialog opens anyway. |
| H2 | `InGameRecorderJob.java:64` + `BaseConnector.java:1044` | The in-game job calls `frontend.endGameRecording(game)` in `finally`. In `BaseConnector` (PinballX, PinballY, Standalone, …) that is `killEmulators(false)`. Only `PinUPConnector` overrides it as a no-op. | On every non-Popper frontend, pressing the pause-menu record button **kills the table the user is playing** once the clip is done. |
| H3 | `ScreenRecorder.java:557` + `SystemCommandExecutor` | ffmpeg runs through `cmd.exe /c` (`prependCmd` defaults to true). `cancel()` → `killProcess()` → `destroyForcibly()` ends only `cmd.exe`, not the `ffmpeg.exe` child. | When the user cancels, ffmpeg keeps capturing until `-t` runs out and keeps the temp file locked (so `temporaryTarget.delete()` fails). If they start a new recording right away, two ffmpeg processes capture at the same time. Fix: run without cmd (`new SystemCommandExecutor(list, false)`) or kill the process tree via `ProcessHandle.descendants()`. |
| H4 | `GameRecorder.java:120` | `Executors.newFixedThreadPool(n)` is created per game and never shut down. Fixed-pool threads are non-daemon and never time out. | Thread leak: a 500-table × 4-screen batch leaves 2000 idle threads behind. Fix: `shutdown()` in a `finally` (or one shared/virtual-thread executor). |
| H5 | `GameRecorder.java:126-138` | The `try/catch` wraps the whole `for (future …)` loop. The first exception (`TimeoutException`, `CancellationException`, `ExecutionException`) stops collection for all remaining screens. | The other screens' finished recordings never reach `recordingResults`, so they are never copied into the media folder and their temp files are never deleted (only `deleteOnExit`, i.e. they pile up in %TEMP% until the server restarts). Fix: try/catch per future. |
| H6 | `GameRecorder.java:29` vs `ScreenRecorderPanelController` duration spinner (3–3600) | `future.get(10, MINUTES)` per screen, while the UI allows durations up to 3600 s plus 3600 s delay. | A duration (+ delay) above ~600 s always times out. With H5 this loses every screen's clip, and the timeout doesn't kill ffmpeg. Fix: timeout = `totalTime` + margin (the field is already computed and unused), or cap the spinner. |
| H7 | `FrontendRecorderJob.java:85-103` | The `return` on "frontend/game could not be launched" leaves `execute()` before the code after the loop: `setFrontedEventsEnabled(true)` and `recodingEndHook()` never run. The same happens with any exception outside the per-game `try`, e.g. an NPE when `getGame()` returns null for a table deleted after it was selected (`isRecordingRequired(game)` runs before the try). Same pattern in `EmulatorRecorderJob`. | **Frontend status events stay disabled until the server restarts** (no game start/end detection → highscores, achievements, overlays, Discord…), and the stop hook is skipped. Fix: wrap the whole body in try/finally. |
| H8 | `RecorderService.java:171-174` | When an in-game recording has no screens, the method sets `progress=1` + status "cancelled" on the **previous** `jobDescriptor` field. That can be a batch job that's still running. | Pressing the record button with no in-game screens enabled while a batch recording runs marks the batch as finished (`isFinished()` = progress ≥ 1). The batch loop breaks after the current game. |

### Medium

| # | Where | Problem | Effect |
|---|-------|---------|--------|
| M1 | `EmulatorRecorderJob.java:336-339` | If one game doesn't start within 60 s, the code calls `break`. No error is set, only a status. | One table that won't launch (missing ROM, Steam/Zen startup, etc.) **silently aborts the rest of the batch**. The UI reports "finished". Should be `continue` + add the game to `failedRecordings`. |
| M2 | `FrontendRecorderJob.java:109-114` | The wait loop has no timeout handling: after 60 s it records anyway. | Frontend mode records the frontend/desktop instead of the table, and in overwrite mode replaces good media with it. |
| M3 | `GameRecorder.java:83` | The GL decision is `customLauncher.toLowerCase().contains("gl")` (with the custom launcher only) or FP running. | A VPX emulator whose *default* exe is `VPinballX_GL64.exe` (VPX 10.8.1 standalone) uses gdigrab → black video, which overwrites existing media in overwrite mode. Paths like `…\Global\…` or `English` give false positives. Better: check the running VPX process name, or the exe that `vpxService.play` resolved. |
| M4 | `ScreenRecorder.java:448-453` | Only the ddagrab path has a fallback. If NVENC fails (old GPU, driver, an ffmpeg build without nvenc, nvenc session limit with 4-5 parallel encoders on consumer cards) the file is empty and that screen fails. | Every recording fails on those machines until the user finds the "disable NVIDIA detection" checkbox. Add a libx264 retry when `nvencCommand && length()==0`. Note: consumer GeForce cards allowed 3 (now 5–8) concurrent NVENC sessions. PlayField+BackGlass+DMD+Menu+Topper = 5 parallel encodes. |
| M5 | `ScreenRecorder.java:481-482` + `Ffmpeg.OPEN_GL_COMMAND` | For an inverted playfield, `-vf "transpose=2,transpose=2"` is appended. The GL command already uses `-filter_complex`, and ffmpeg rejects `-vf` and `-filter_complex` on the same stream. | FP (or GL launcher) + inverted playfield always fails, and PlayField is explicitly excluded from the gdigrab fallback. Put the transpose inside the filter_complex chain. `rotated` (`-display_rotation 180`) together with `inverted` also cancels out to 0°. |
| M6 | `ScreenRecorder.java:383` / `SystemCommandExecutor.execute()` | `execute()` always returns `-1` (not `exitValue`), so the recorder can't tell success from failure except by file size. | A truncated/corrupt mp4 (ffmpeg crashed mid-way, disk full, killed by timeout) is non-empty, so it's accepted. In overwrite mode it replaces the good media with an unplayable file. Return `exitValue` and require exit 0 (or probe the file). |
| M7 | `InGameRecorderJob` + `GameRecorder.validateScreen` | In-game recording still applies the write mode. With the default `ifMissing` and existing media, `validateScreen` skips the screen. | The user presses record and gets "Recording starts…" and later "Recording finished", but **nothing was recorded**. Either force overwrite/append for in-game or check before notifying. |
| M8 | `InGameRecorderJob.java:488-494` | `wait = 0; if (delay > 0 && delay < wait)` can never be true, so `wait` stays 0. | The countdown in the notification ignores the initial delay (the intent was to add the smallest delay). The pre-roll countdown is then followed by each screen's own initial delay as well. |
| M9 | `JobQueue` (single-thread executor shared by all jobs) | Recording jobs, including in-game ones, queue behind any other job. There is no concurrency guard in the REST `startRecording` (only the UI and MCP check). | An in-game record press during a long job (scan, backup, …) starts minutes later, possibly after the game ended (then it captures the frontend). `RecorderService.jobDescriptor` is overwritten by each new job, so `isRecording()` only knows about the latest one. |
| M10 | Previews during recording (`RecorderController.onViewActivated` thread → `/recorder/preview/{screen}` → `Robot.createScreenCapture`) | The preview polling keeps running while a recording is active (Studio is only minimized). | Every second, Robot grabs 4–5 screens + JPEG encoding on the cabinet *while* VPX renders and ffmpeg captures, which can drop frames in the recording. Pause previews while `isRecording()` is set. |
| M11 | `RecordingProgressDialogController.onRecord` | `startRecording` has no try/catch. If it throws (server error), the dialog stays in the "recording" state (Record/Cancel hidden, Stop visible with a null job) and Studio is iconified 1 s later. | The UI gets stuck. The user has to close the window. |
| M12 | `RecordingProgressDialogController.finishRecording` | `Thread.sleep(2000)` inside a `Platform.runLater` block. `finished` isn't volatile and is checked by both `onStop` and the refresh thread. | The FX thread freezes for 2 s. A rare double finish can show two alerts. |
| M13 | `GameRecorder.java:102-106` | `userData` (the "videos recorded" counter) is incremented without synchronization from N threads, and also for failed/empty recordings. | The summary "x videos recorded" is wrong in both directions. |
| M14 | `RecorderService.runCommand` | `cmd /c start <name>` breaks on names with spaces (`start` treats the first quoted token as the window title). The value is also treated as a file path only (no arguments), and the log messages say "DOF command". | Start/stop hooks silently do nothing for paths like `C:\My Scripts\dof off.bat`. Use `start "" "<name>"`. |
| M15 | `ScreenRecorder.getVirtualDesktopBounds` / `ScreenPreviewService.capture(FrontendPlayerDisplay)` | Java (per-monitor DPI aware) returns *logical* bounds, while PinUP/frontend coordinates are physical pixels. | On a monitor with Windows scaling ≠ 100 %, the bounds check rejects valid areas ("extends outside the desktop bounds", recording skipped) and previews show the wrong area. Plausible; it depends on the cabinet's scaling, and most cabinets run at 100 %. `MonitorInfo` previews already handle scaling. |

### Low

- **L1** `FrontendRecorderJob.gameRecorder` is never reset per game. If game N fails before a new `GameRecorder` is created, `finally` re-finalizes game N-1's recorder (harmless today because its temp files are already gone), and `cancel()` targets the stale recorder. Set it to `null` at the top of each iteration.
- **L2** `GameRecorder.screenRecorders` is a plain `ArrayList` filled concurrently by the pool threads while `cancel()` iterates it → possible `ConcurrentModificationException` or a missed recorder. Use `CopyOnWriteArrayList`. `ScreenRecorder.executor`/`cancelled` should be `volatile`.
- **L3** `EmulatorRecorderJob`: right after `killFrontend()`, the old "Visual Pinball Player" window can still exist. The next game's "emulator running" wait then passes immediately and the initial delay starts too early (plausible race). Wait for the emulator to be gone before launching the next game.
- **L4** Expert mode with an empty custom command (`""` after trim) runs a command that consists of the output path only → empty file. Treat blank as "use default". The dialog's **Restore** button always restores the gdigrab/libx264 command, even when the auto-selected one would be NVENC/ddagrab. `command.split(" ")` turns double spaces into empty arguments (`""`), and a pasted newline breaks the command.
- **L5** `startInGameRecording` runs two loops that add screens. The first iterates over *all* `VPinScreen.values()` and creates (unsaved) default options for each. Its `null` check is dead because `getRecordingScreenOption` never returns null. The second loop alone is enough.
- **L6** `append` mode: `if (!target.getName().equalsIgnoreCase(tempFile.getName()))` is always true (temp names have a random suffix). The comment is misleading.
- **L7** `overwrite` deletes only files whose base name equals `game.getGameName()`. Popper variants like `Game01.mp4` or `Game (SCREEN2).mp4` survive, so after an "overwrite" the frontend may still pick an old clip.
- **L8** Temp files are *copied* from %TEMP% and then deleted. Use `Files.move` (atomic on the same volume, and avoids doubling disk I/O for large 60 fps clips).
- **L9** `RecordingScreenOptions.openGlCommand`/`nvencCommand` are runtime flags stored on a persisted settings DTO (they get serialized whenever the UI saves). Mark them `@JsonIgnore`.
- **L10** `EmulatorRecorderJob.cancel` calls `killFrontend()` twice (itself and `super.cancel`). `EMULATOR_WAITING_TIMEOUT_SECONDS` is declared in both classes.
- **L11** `RecordingProgressDialogController.setData` builds the alt-exe list from the *first* game only. The chosen custom launcher is then passed to `futurePinballService.play`, `vpxService.play` etc. for every game in the batch.
- **L12** `GameRecorder.startRecording()` returns an always-empty `RecordingResult`. `RecordingResult.hasRecorded()` and `RecorderSettings.startDelay` are unused. `RecordingScreenOptions.recordAudio` is a dead field: no UI exposes it and the server never reads it, so audio is never recorded.
- **L13** UI settings writes are full read-modify-write cycles of the whole JSON (debounced spinners on a background thread vs. immediate checkbox writes) → a change can occasionally be lost.
- **L14** `RecorderController.onAutoSelect` makes one REST call per table on the FX thread, which blocks the UI on large libraries.
- **L15** Test coverage: `RecorderTest` only asserts that displays are read. Everything else is commented out. There are no tests for command building (`getDefaultCommand`/`formatCommand`/`formatOpenGlCommand`), write-mode finalization or job flow, and all of these can be unit tested without ffmpeg.

## 3. Suggested fix order

1. H1, H2, H7, H8: small, isolated changes with a large effect.
2. H3 + H4 + H5 + H6 together in `GameRecorder`/`ScreenRecorder` (per-future handling, executor shutdown,
   timeout from `totalTime`, process-tree kill).
3. M1, M2, M6 (don't abort the batch; don't accept bad clips).
4. M3, M4, M5 (encoder/capture selection + fallbacks).
5. Unit tests for command building and finalization (L15) before touching the capture logic further.

## 4. Fix status (2026-11-29)

All findings fixed except where noted. Tests: `ScreenRecorderCommandTest` (command building, custom commands, GL exe
detection) and `GameRecorderFinalizeTest` (write modes, failed/empty/cancelled recordings), 15 tests, green.

- H1-H8, M1-M14, L1-L14: fixed.
- M15: the capture bounds check now uses DXGI (physical pixels), with a DPI-corrected Java fallback. **Not changed:**
  `ScreenPreviewService.capture(FrontendPlayerDisplay)` still passes physical coordinates to `Robot`, so previews can
  show the wrong area on scaled monitors (preview only, recordings are not affected).
- Behaviour changes worth knowing:
  - In-game recordings run immediately (`JobService.offerImmediately`), not behind the job queue; cancelling one no
    longer kills the frontend/game.
  - `POST /recorder/start` answers 409 while a recording runs; the record button is ignored (with a notification).
  - Previews (`/recorder/preview*`) answer 204 during recordings, the client keeps the last image.
  - A recording is only accepted with ffmpeg exit code 0 (`SystemCommandExecutor.executeCommand()` now returns the
    real exit code; `killProcess()` kills the process tree).
  - `ifMissing` now writes with `createMedia(append=true)` like `append`; `overwrite` deletes all of the game's media
    files of the screen in the mp4 folder (including numbered variants).
  - Removed the unused settings `RecorderSettings.startDelay` and `RecordingScreenOptions.recordAudio`;
    `openGlCommand`/`nvencCommand` are `@JsonIgnore` now (unknown JSON properties are ignored, old settings load fine).
