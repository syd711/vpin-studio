# DOF / DOFLinx – Functional Analysis (2026-12-04)

Status (2026-12-04): fixed. The findings below describe the state before the fixes.

| # | Fix |
|---|-----|
| X1 | Credentials removed from `DOFTest`. **Still open: change the password and regenerate the key**, they remain in the git history |
| D1 | `DOFService.isSyncDue` compares dates, a missing config is due. Still only checked at server start |
| D2, D3, D5 | `DOFSynchronizationJob`: own message for an invalid key, key masked, extracted to a temp folder first, one sync at a time |
| D4 | `DOFService.isValid` accepts the ZIP and MSI layout, updates go to `x64`/`x86` (`ComponentFacade.getExtractionFolder`) |
| L1 | Confirmation fixed, DOFLinx calls no longer run on the FX thread |
| L2, L4, L5, L10 | `killDOFLinx` waits for the exit and kills after a timeout, detection by file name, no second instance |
| L3 | `getDOFLinxINI` falls back to `config/DOFLinx.INI` |
| L6 | DOFLinx is stopped for B2S server updates and started again afterwards |
| L7 | Returns the DOFLinx flag |
| L9 | Zen backglasses without mapping are stored under the table name |
| L8 | Open: should DOFLinx survive or be restarted with the frontend? |
| T1–T6 | Fixed: duration limited, "off" always sent, session closed when idle / on table launch / before DOF updates, all config files and trigger types are read, tables without DOF config can not be tested |

Scope: `server/dof`, `server/doflinx`, `server/doftester`, their component facades, REST clients and UI controllers.
Checked against the C# DOF sources, the DOF v3.2 and DOFLinx V10.10 release archives and two real DOF installations.
Nothing was launched on the cabinet hardware. "Likely" marks conclusions drawn from code only.

## High

**X1 – DOF config tool credentials are in the public repository**
`DOFTest.java:22-24` (commented-out test) contains an API key and what looks like a login. It is pushed to `origin`,
so removing the lines is not enough: change the password and regenerate the key.

**D1 – The sync interval is ignored** (`DOFService.java:101-103`)
The check uses `LocalTime`, and adding `interval * 24` hours to a time of day changes nothing. Only the time of day is
compared: a config written at 10:00 syncs on every start after 10:00, one written at 20:00 never syncs at a 15:00
start, even after 30 days (reproduced).
- The check also runs only at server start, and never syncs when `tablemappings.xml` is missing (first sync).
- Fix: compare `Instant`s, treat a missing file as due.

**D2 – The API key leaks into logs and error dialogs** (`DOFSynchronizationJob.java:85-88`)
An invalid key is answered with HTTP 401. HtmlUnit throws `FailingHttpStatusCodeException`, whose message contains the
full URL including `apikey=`. It is logged with stack trace (logs are part of the support download) and shown as job error.
- Fix: own status handling ("invalid API key" for 401), never use the exception message.

**D3 – A failed extraction is reported as success** (`DOFSynchronizationJob.java:71`)
The result of `RarUtil.unrar` is ignored. It deletes the existing files before it extracts, so a broken archive can leave
the cabinet without DOF config while the UI says "finished successfully". An empty installation path also "succeeds"
(download only), because `getSettings()` reports an empty path as valid.
- Fix: extract to a temp folder, verify, then replace; fail on an empty path.

**D4 – Installation check and DOF tester expect different folder layouts**
`DOFService.isValid()` (line 121) needs `DirectOutputComObject.dll` in the root (ZIP layout), `DOFTesterService.testToy`
(line 165) needs it in `x64/` (MSI layout). No installation type works with both: MSI installations are shown as "not
installed" in the System Manager, the tester always fails for ZIP installations.
- The component update would also unpack into the root of an MSI installation, next to the registered `x64` DLLs (likely no effect).
- Fix: one shared resolver for the DLL folder (root, `x64`, `x86`), also used by `DOFComponent`.

**L1 – "Edit DOFLinx.INI" confirmation is inverted** (`TabDOFLinxController.java`, `onIni`)
"Shutdown and edit" does nothing, "Cancel" stops DOFLinx and opens the editor.

**L2 – DOFLinx restart and update race with the shutdown** (`DOFLinxService.java:82-88`, `199-203`)
`killDOFLinx()` sends `DOFLinxMsg QUIT` asynchronously and returns immediately.
- `restart()` starts the new instance at the same time: the QUIT can hit the new one.
- `DOFLinxComponent.preProcess` continues with unpacking while `DOFLinx.exe` is still running (likely locked).
- Fix: like `PinVolService`: ask to quit, wait for the exit, kill after a timeout, then start.

**T1 – The DOF tester can leave a toy switched on** (`DOFTesterService.java:59-66`, hidden by default)
There is no `finally` around the "off" call and no limit for the duration. A negative `durationMs` (REST, MCP setting)
switches the toy on, then `Start-Sleep` throws (reproduced) and "off" is never sent. The UI allows up to 999999 ms
(16 minutes) for coils. `close()` kills the process after 2 s, possibly before `Finish()` has switched everything off.
- Fix: clamp the duration on the server (e.g. 10–2000 ms), "off" in `finally`.

**T2 – The DOF tester session never ends** (`DOFTesterService.java:222-258`)
The process keeps the DOF controllers open until another ROM is tested or the server stops. Teensy LED strips use an
exclusive COM port, so a table started afterwards likely has no addressable LEDs. It also locks the DLLs for updates
and keeps the old config after a sync.
- Fix: idle timeout, close on table launch, before a DOF update and after a sync.

## Medium

- **L3** `DOFLinx.INI` is only read from the root folder. Current releases ship it in `config/` and DOFLinx reads both.
  With only `config/DOFLinx.INI`, the `PATH_*_B2S` folders are ignored and the INI editor opens the wrong file.
- **L4** `isRunning()` matches "DOFLinx" anywhere in the process path, so `DOFLinxConfig.exe` (or any exe in that folder)
  counts as running. Use the file name.
- **L5** Autostart does not check whether DOFLinx is already running, e.g. after a server restart. "Auto-started" is
  logged even if the installation is invalid.
- **L6** `ComponentService.java:350` kills "DFOLinx" (typo), so DOFLinx is not stopped before a B2S server update.
- **L7** `GET doflinx/autostart` returns the PinVol flag (`DOFLinxService.java:55`). Currently no caller.
- **L8** With frontends other than Popper, `killFrontend` kills every process with "DOF" in its path
  (`BaseConnector.java:943`); DOFLinx is not started again by `restartFrontend`.
- **L9** Uploading a backglass for a Zen game without B2S mapping: silently dropped, or NPE with "upload and append"
  (`UniversalUploadService.java:419`, `DOFLinxService.getBackglassFile` returns null).
- **L10** `killDOFLinx()` throws an NPE without installation folder (`new File(null)`).
- **D5** Manual and queued syncs can run in parallel and write the same `resources/directoutputconfig.zip`.
- **T3** The tester reads only the first `directoutputconfig*.ini`; DOF loads one per controller.
- **T4** The parser drops combined triggers (`W49|W50`), conditions and named elements. In a real config 2113 of 18257
  toy cells lose at least one trigger, 467 are missing completely.
- **T5** The config cache is only cleared by the UI. "Reload" fetches the status before clearing the cache
  (`DOFTesterController.doReload`), so the first reload after a toolbar/startup sync shows old data.
- **T6** For tables without DOF config the tester offers the raw script events. DOF has no effects for them, so the test
  reports success but nothing happens. The UI also ignores the result of a test.

## Low

- `DOFService.getComponentSummary()` reports type `doflinx`; `DOFComponent.getModificationDate()` is the date of the config, not of DOF.
- `DOFLinxService.iniConfiguration` is never read; the INI is parsed again on every `getBackglassesFolder` call.
- `DOFTesterServiceClient.reloadConfig()` calls a missing endpoint; `downloadViaDownloaderVbs` is unused and would log the API key.
- The tester writes `dof-test.ps1` into the user's DOF config folder.
- `TabDOFLinxController`/`DOFLinxPreferencesController`: REST calls on the FX thread; stop button state is overwritten right after it is set.
- `resources/DOFTest` is shipped but not referenced by any code.

## Tests

There are no tests for `DOFService`, `DOFSynchronizationJob`, `DOFLinxService` or the INI parser. `DOFTest` has no assertions.
Start with: sync due check, failed extraction, invalid API key, DLL folder resolver, trigger parsing.

## Suggested order

1. X1 (credentials), L1, L6: minutes each
2. D1–D3: sync job
3. L2, L4, L5: DOFLinx process handling
4. D4, L3: installation layouts
5. T1, T2 before the tester is enabled by default, then T3–T6
