# Text editing analysis: remote file editing + embedded editor (2026-11-29)

## Status (2026-11-30): all findings E1–E20, the low items and the layout notes are fixed

| Item | Fix |
|---|---|
| E1 | `WindowsFileAssociations` resolves the open command with `AssocQueryString` (respects the per-user "Open with" choice). `.vbs` associated with an editor → opened there; executed (WScript/CScript, `"%1"`) or no program → "Edit script" opens the Studio editor (`VBSManager`). `Studio.edit`: scripts without an editor association and non-text files use the "edit" verb, Notepad as fallback; .txt/.ini/… keep `start` |
| E2 | `FileMonitoringService` keys temp files by name (`<base> [<gameId>].<real ext>`, counter on collisions), each entry keeps type/path/version of its server file |
| E3 | VBScript save/open: unknown table → 404, nothing is written |
| E4 | `VPXUtil.exportVBSContent` detects the charset (`TextFileContent`), `importVBS(…, charset, …)` re-encodes (windows-1252 default, UTF-8 if not encodable); `setNvOffset` keeps the charset |
| E5 | `importVBS` throws on exit code ≠ 0 or unchanged .vpx (stderr in the message) |
| E6 | async save, the dialog closes only after success; `saved` only set on success |
| E7 | debounce key per temp file |
| E8 | SHA-256 of the bytes last written/pushed per temp file, matching events are ignored (no pause flag anymore) |
| E9 | ENTRY_CREATE watched too (atomic saves), OVERFLOW rechecks all files |
| E10 | `TextEditorFile.version` (`mtime:size`), server answers 409 on mismatch → `TextEditorConflictException`, the user can overwrite (`force`) |
| E11 | `VBSManager` no longer pre-loads the script for the embedded editor |
| E12 | load (incl. highlighting) and save run in the background, loading placeholder |
| E13 | dirty flag from the undo manager mark: "(*)" in the header, "Modified" pill, confirmation on Close / Esc / header X / OS close |
| E14 | permanent search toolbar: search as you type, match case, prev/next with wrap, match count, replace / replace all, go to line; Ctrl+F/H/G/S, F3/Shift+F3 |
| E15 | Robot hack removed |
| E16 | `util/Syntax` (VBS case-insensitive, comments/Rem anywhere, strings first; INI; XML; BAT; plain), whole-text highlighting in the background (ReactFX task stream) |
| E17 | LOCAL_GAME_FILE only inside emulator install/games/MAME folders, VPinMAME, VPX ini folders, DOFLinx, frontend, Studio resources (canonical paths) → else 403 |
| E18 | `TextFileContent.writeBytes`: `.bak` of the previous version + temp file + atomic move, used for all types (VBS via vpxtool) |
| E19 | content is LF-normalized, `lineSeparator` sent along and restored on save; trailing newlines kept; VPMAlias sort keeps header/comments/blank lines |
| E20 | `TextEditorFile(String)` removed, `readOnlyText()` + `readOnly` flag, no `valueOf(content)` fallback (400) |
| Low | only the changed table is refreshed after a VBS save; `text-temp` cleaned on first use, saves of old temp files warn once; sanitized names; ConcurrentHashMap / synchronized singleton; `Studio.edit` returns success; overview VBS column no longer requires "keep VBS files"; read-only auto-indent fixed; VBS size = script bytes in its charset; `TableScriptEditorController` + `editor-tablescript.fxml` + `richtext.css` import removed |
| Layout | toolbar/status bar/footer per styleguide (section "Text editor"), dark `-c-syntax-*` palette, tab size 4, context menu (Cut/Copy/Paste/Select all/Find/Go to line/Fold/Unfold/Unfold all), clickable fold chevron in the gutter, own `text_editor.*` keys |

Tests: `TextEditServiceTest` (charset + CRLF round trip, conflict, path restriction, VBS 404, alias sort), `SyntaxTest`.
Not verified in the running app yet: syntax color contrast, fold chevron refresh, edit verb for .pov/.res. Note: with a per-user choice the "edit" verb of .vbs is gone (HRESULT 80070483), hence the association check.


## How it works

| Layer | Class | Role |
|---|---|---|
| REST | `server/textedit/TextEditResource` | `POST /api/v1/textedit/open`, `/save`, body = `TextEditorFile` |
| Service | `server/textedit/TextEditService` | switch on `TextEditorFileTypes`: DmdDeviceIni, DOFLinxINI, VPinballXIni, VPMAliasTxt, VBScript (vpxtool extract/import), LOCAL_GAME_FILE (any absolute path) |
| Encoding | `server/textedit/TextFileContent` | UTF-8 → windows-1252 → ISO-8859-1 detection, BOM kept, writes back in the original charset (used only by LOCAL_GAME_FILE / VPinballXIni / DmdDevice / DOFLinx **read**) |
| Client | `restclient/textedit/TextEditorServiceClient`, `TextEditorFile` | DTO: type, content, path, fileId, emulatorId, size, lastModified |
| Embedded editor | `ui/TextEditorController` + `text-editor.fxml`, `ui/util/RichText` (RichTextFX CodeArea) | modal dialog via `Dialogs.openTextEditor` |
| External editing | `ui/util/FileMonitoringService`, `Studio.editGameFile`, `VBSManager.writeVbsFile`, `Studio.edit` | pull to `<client>/resources/text-temp/<name>[<gameId>].vbs/.txt`, open with OS app, WatchService ENTRY_MODIFY → debounce 300 ms → `save` |

Entry points: embedded: DmdDevice.ini (remote only; Serum, FreezyDMD, DMD sidebar), DOFLinx.INI, VPinballX.ini
(Components › VPX), VR ini files (prefs), VPMAlias.txt (MAME sidebar), PUP pack .txt/.bat, VBS "internal editor"
(Script sidebar split menu), README read-only (table/patch upload). External: VBS (Script sidebar, MAME sidebar,
DOF tester, overview VBS column), table .ini/.res/.pov/VR .ini (details sidebar, overview columns), pinemhi.ini (local only).

## Findings

### High: data loss / corruption

- **E1 `.vbs` is executed, not edited.** `VBSManager.openFile` → `Studio.edit` → `cmd /c start "" x.vbs`
  (`Studio.java:687`). The default Windows verb for VBSFile is `WScript.exe "%1"`: unless the user re-associated .vbs,
  "Edit script" runs the table script in Windows Script Host. Use the *edit* verb (`Desktop.edit`, Notepad fallback) or
  write the temp file as `.vbs.txt`/configurable editor.
- **E2 Temp file collision between ini/res/pov/VR-ini of one table.** `Studio.editGameFile` names every file
  `<base>[<id>].txt` (`Studio.java:671`) and `FileMonitoringService.monitor` keys by game id only
  (`FileMonitoringService.java:47,107`). Open .ini, then .pov of the same table, then save the still-open .ini window
  → ini content is written to the .pov path. Key by path (or a token), keep the real extension.
- **E3 VBScript save falls through to LOCAL_GAME_FILE.** `TextEditService.java:217-221`: when `getOriginalGame`
  returns null there is no `return/break`, so it continues into `LOCAL_GAME_FILE` and writes the script text to
  `textEditorFile.getPath()`, which for the embedded editor is the **.vpx path** set by `getText`. Table deleted/reloaded
  while the editor is open → the .vpx is overwritten with plain text. (External flow: path null → NPE → 500.)
- **E4 VBS charset corruption.** `VPXUtil.exportVBS/importVBS` use `Charset.defaultCharset()` (`VPXUtil.java:181,210`),
  which is UTF-8 on Java 25 / `-Dfile.encoding=utf8`. VPX scripts are ANSI: every non-ASCII byte (©, ä, ´, box-drawing
  art in headers) becomes U+FFFD on export and is written back as `EF BF BD` on any save. Use `TextFileContent` (detect
  on export, remember the charset, re-encode on import).
- **E5 VBS import failures reported as success.** `importVBS` catches everything and only logs; vpxtool exit code /
  stderr are ignored (`VPXUtil.java:183-192`). The editor shows a new "last modified" (the old vpx mtime) and closes.
- **E6 Save & Close loses edits on error.** `onSaveAndClose` closes unconditionally after `onSave` showed the error
  alert (`TextEditorController.java:91-94`). Also `saved = true` is set before the save is attempted.
- **E7 Global debounce key.** `debouncer.debounce("modified", …)` (`FileMonitoringService.java:94`): two temp files
  modified within 300 ms ("Save all") → only the last one is pushed to the server.
- **E8 Pause race → re-import right after opening.** `setPaused(true)` → write → `setPaused(false)` happens
  synchronously while WatchService events arrive asynchronously; the watcher usually sees `paused=false` and pushes the
  untouched file back (for VBS: vpxtool importvbs + rescan right after "Edit"). Verify in the UI log: "Written .vbs
  file" immediately followed by "Imported file". Fix: remember last written hash/mtime per file and ignore matching events.
- **E9 Atomic-save editors are not detected.** Only `ENTRY_MODIFY` is registered; editors saving via temp+rename
  (IntelliJ "safe write", vim, Sublime atomic save) produce CREATE/DELETE → changes silently never reach the server.
- **E10 No conflict detection.** `lastModified` travels both ways but is never compared on save. VPX rewrites
  VPinballX.ini / table ini on exit; a temp file opened yesterday can still overwrite today's script. Send the loaded
  mtime/hash and reject (409) or ask on mismatch.

### Medium

- **E11 VBS extracted twice for the embedded editor.** `VBSManager.edit` calls `getText` (`VBSManager.java:44`), then
  `TextEditorController.load` calls `getText` again because `file.getFile()` is set (`TextEditorController.java:142`):
  two vpxtool runs on a possibly 200 MB .vpx.
- **E12 All I/O on the FX thread.** load (vpxtool extract) and save (vpxtool import + `scanGame`) block the UI; the
  disable/enable of the buttons in `onSave` never renders. Use a background task + progress/spinner.
- **E13 No dirty tracking.** Close button, window X and Esc discard changes without asking; no "*" in the title.
- **E14 Search is unreachable.** `textfieldSearch` is `visible="false"` in the FXML and never shown; no Ctrl+F.
  The logic itself does not select the match, does not wrap, is case-sensitive, and `moveTo` does not scroll
  (`requestFollowCaret` missing). No replace, no go-to-line.
- **E15 AWT Robot hack.** `RichText` presses `VK_LEFT` via `java.awt.Robot` 100 ms after open, without `keyRelease`,
  into whatever window has OS focus (`RichText.java:140-158`). Needs macOS accessibility permission, loads AWT. It
  exists to kick the visible-paragraph styler; replace with an explicit initial `setStyleSpans` over the whole text.
- **E16 Highlighting.** VB.NET keyword list (Try/Catch/AddHandler…), case-sensitive with ad-hoc lowercase duplicates
  although VBScript is case-insensitive (`sub`, `else`, `function` lowercase miss); `"For Each…Next"`/`"TypeOf…Is"`
  never match; comments only at column 0 (indented and trailing `'` comments and `Rem` unhighlighted, keywords inside
  them get colored); the styler colors one paragraph per viewport change and skips the last paragraph, so page jumps /
  scrollbar drags leave lines uncolored. The same VB highlighter is applied to .ini, .bat, .txt and .pov (XML).
  Per-type highlighters (VBS, INI: `[section]`, `key=`, `;`/`#` comments; plain) would fix most of it.
- **E17 Arbitrary file read/write.** `LOCAL_GAME_FILE` accepts any absolute path for open and save over the
  unauthenticated REST API. Consistent with the rest of the API, but it is the most general primitive (e.g. writing a
  .bat into Startup). Restrict to known roots (emulator/game folders, PUP packs, VPinMAME, Studio resources).
- **E18 Backups/writes inconsistent.** DmdDevice/DOFLinx `.bak` is created once and never refreshed (it's the very
  first version ever); VPMAlias refreshes on each save; VPinballX.ini, table ini/res/pov, PUP .bat and VBS get none.
  DmdDevice/DOFLinx delete-then-write is non-atomic and the writer is not closed on exception
  (`TextEditService.java:161-169,182-190`). One helper: rotate .bak, write temp, atomic move.
- **E19 Line handling.** `split("\n")`/`join("\n")` in save is a no-op except dropping trailing newlines.
  Check how CodeArea treats `\r` — if it normalizes to `\n`, every save converts CRLF→LF, which breaks labels/`goto` in
  PUP pack `.bat` files. Keep the original line separator (detect in `TextFileContent`). VPMAlias save sorts every
  line, including comments and blank lines.
- **E20 Overloaded `content` field.** `new TextEditorFile(String)` means "read-only text" (README), while
  `Studio.editGameFile` uses `new TextEditorFile(String.valueOf(LOCAL_GAME_FILE))` as a type hack, and the server
  falls back to `TextEditorFileTypes.valueOf(content)` (`TextEditService.java:71,150`). Any null-type save with real
  content → IllegalArgumentException → generic 500. Use `setFile(...)`, drop the fallback, add a `readOnly` flag.

### Low

- After an embedded VBS save: `MameService.clearCache()` + `notifyTablesChanged()` (all tables) instead of
  `notifyTableChange(id)` (`VBSManager.java:49-50`).
- `text-temp` is never cleaned; after a client restart `monitoredTextFiles` is empty → saving a still-open .txt sends
  `path=null` → error alert. VBS temp name uses `getGameName()` unsanitized.
- External .txt loses the real extension (.pov is XML, .ini) → no highlighting in the external editor either.
- `Studio.edit` always returns `false`; `editGameFile` returns that. `monitoredTextFiles` is a plain HashMap written on
  the FX thread and read on the debouncer thread; `getInstance` unsynchronized.
- Overview VBS column requires "keep VBS files", the sidebar "Edit script" does not.
- Read-only mode: the auto-indent ENTER handler still calls `insertText` (bypasses `editable=false`).
- VBScript `getText`: "Size" is the script byte length, "Last modified" the .vpx mtime.
- Dead code: `TableScriptEditorController` + `tables/editors/editor-tablescript.fxml` (never loaded);
  `scene-tables.fxml` still imports `richtext.css` for it.

## Layout (`text-editor.fxml`)

- Top `floating-toolbar` holds only the hidden search field → an empty band above the editor.
- Right vertical `floating-toolbar` holds an empty `BorderPane` → a dead column.
- Footer uses `accordion-container` + a GridPane with Scene-Builder widths (92.79991912841797 / 218.40008087158202) and
  inline `<Font size="14">` on every control. Styleguide: `sm-footer`, `sm-hint`, `default-button` Close
  (`cancelButton`), one `submit-button` (`defaultButton`). Today both Save and Save & Close are `submit-button`.
- Information missing: the file path (which VPinballX.ini / emulator, which PUP .bat, which table ini), line:column,
  encoding, line endings, dirty marker. Only "last modified" + size are shown.
- Colors: syntax tokens are a light-theme palette (`-c-syntax-*` #800080/#0000FF/#006400, caret line #E2E9EC,
  text span background #FFF8F8) combined with default text #C7C3C3: check contrast in the running app, likely needs
  dark-theme syntax tokens. Tab size 2 (VBS scripts mostly use 4).
- Context menu has only Fold/Unfold (no Cut/Copy/Paste/Select all/Find); folds have no gutter indicator; unfold only
  works with the caret on the folded line.
- i18n keys are borrowed from other features (`backups.backup_source_folder.save`, `update_info.close`,
  `tables.table_data.save_close`, `tables.editors.editor_tablescript.search`).

## Suggested order

1. E3, E2, E6, E4, E1 (corruption / data loss; small fixes each).
2. E5, E7, E8, E10 (sync correctness; per-file debounce key + hash-based echo suppression + mtime check on save).
3. E11, E12, E13, E14 (editor usability: background load/save, dirty flag, Ctrl+F/Ctrl+S, visible search).
4. E15, E16 (drop Robot, full-text highlighting with per-type highlighter).
5. Layout pass to the styleguide footer + status bar with path, line:col, encoding, dirty marker; remove dead toolbars.
6. E17–E20 and the low items.
