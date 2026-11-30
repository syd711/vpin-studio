- make a deep review of the wiki documentation. make sure that no documentation is in the "documentation" folder of the Studio except screenshots. Rewrite articles if required. create new documenatation where it is feasable. Make sure the documenation feature of the mcp server has everything it needs. consider also the .md files you generated in the .claude fodler for the different analysis and their fixes. 

## Designer: open questions (from the functional analysis, 2026-11-29)

- Import of a template file: the imported template now always becomes a template of the tab the import was started
  from (a highscore template imported on the Wheels tab becomes a wheel template). Alternative: keep the type of the
  file and switch to its tab, or reject a type mismatch. Which behavior is wanted?
- Deleting a template: its tables fall back to the Default template, the table designs based on it are kept, their
  values are frozen and they are based on the Default template from now on (so the locked layers of the Default
  template apply to them). Should these designs rather be deleted too, or should the delete be refused while the
  template is in use?
- "Apply font to all templates" also changes the table designs (custom cards) of the tab, not only the templates.
  Intended?
- Card generation on table exit was removed: the highscore scan on exit generates the card when the scores changed.
  Changes of the Mania friends scores alone therefore no longer regenerate the card on table exit. OK?
- Wheel templates: a generated wheel is never used as the wheel icon input of a wheel template anymore (it would stack
  up with every generation); the original wheel is used when it was backed up ("backup asset" setting), otherwise the
  wheel icon layer stays empty after the first generation. Should wheel generation always keep the original wheel?
- `CardTemplatesService.checkVersion()` has no migrations yet; templates with a newer version are used as they are.
  Should templates of newer Studio versions be rejected on import?

## Text editing: remote file editing + embedded editor (analysis 2026-11-29)

Fix all items; details and file:line references in `.claude/editor-analysis.md`.

### Data loss / corruption
- [ ] E1 External `.vbs` edit runs the script: `Studio.edit` uses `cmd /c start`, default .vbs verb is WScript → use the edit verb / Notepad fallback
- [ ] E2 Temp file collision: .ini/.res/.pov/VR .ini of one table share `<base>[id].txt`, monitor keyed by game id → key by path, keep the real extension
- [ ] E3 `TextEditService.save` VBScript: missing `return` when the game is not found → falls through and writes the script into the .vpx path
- [ ] E4 VBS charset: `VPXUtil.exportVBS/importVBS` use the default charset (UTF-8) → ANSI scripts get corrupted; use `TextFileContent`
- [ ] E5 `importVBS` swallows exceptions and ignores the vpxtool result → report failures
- [ ] E6 "Save & Close" closes after a failed save; `saved` set before the save succeeds
- [ ] E7 Global debounce key "modified" → per-file key
- [ ] E8 Pause race: Studio's own temp file write is pushed back (VBS re-import right after opening) → hash/mtime based echo suppression
- [ ] E9 Only ENTRY_MODIFY is watched → also handle CREATE/rename of atomic-save editors
- [ ] E10 No conflict detection → compare loaded mtime/hash on save, ask or reject on mismatch

### Editor functionality
- [ ] E11 VBS extracted twice for the embedded editor (`VBSManager.edit` + `TextEditorController.load`)
- [ ] E12 Load/save on the FX thread → background task with progress
- [ ] E13 Dirty tracking: confirm on Close / X / Esc, "*" in the title
- [ ] E14 Search: field is hidden, no Ctrl+F; select match, wrap, case-insensitive, scroll to caret; add Ctrl+S, replace, go to line
- [ ] E15 Remove the `java.awt.Robot` VK_LEFT hack in `RichText`
- [ ] E16 Highlighting: VBScript keywords case-insensitive, indented/trailing/`Rem` comments, style the whole text (last paragraph, page jumps), per-type highlighters (VBS, INI, XML, plain)
- [ ] E17 `LOCAL_GAME_FILE` reads/writes any absolute path → restrict to known roots
- [ ] E18 Backups/writes: one helper (rotate .bak, temp file + atomic move) for all types; close writers on exceptions
- [ ] E19 Line handling: keep original line endings (CRLF in PUP `.bat`), don't drop trailing newlines, VPMAlias sort must keep comments/blank lines
- [ ] E20 `TextEditorFile` content field used as type (`valueOf(content)`) → explicit type + `readOnly` flag
- [ ] Low: notify only the changed table after a VBS save; clean up `text-temp`; handle missing monitor entry after restart; sanitize temp names; thread-safe `FileMonitoringService`; `Studio.edit` return value; VBS column vs. sidebar "keep VBS files" inconsistency; read-only auto-indent; VBS size/last modified values; remove dead `TableScriptEditorController` + `editor-tablescript.fxml` (+ `richtext.css` import in `scene-tables.fxml`)

### Layout (`text-editor.fxml`)
- [ ] Remove the empty top and right toolbars, put search into a proper toolbar
- [ ] Footer per styleguide: `sm-footer`, `default-button` Close (`cancelButton`), one `submit-button` (`defaultButton`), no inline fonts / Scene Builder widths
- [ ] Status bar: file path, line:column, encoding, line endings, dirty marker
- [ ] Dark-theme syntax colors (check contrast), tab size 4
- [ ] Context menu: Cut/Copy/Paste/Select all/Find; fold indicator
- [ ] Own i18n keys instead of borrowed ones (`backups.…save`, `update_info.close`, `tables.table_data.save_close`, `tables.editors.editor_tablescript.search`)

## Java runtime update (concept 2026-11-30)

Concept: https://claude.ai/artifact/3njrvECdPVi8FYeWys3F5K. All OSes: Windows full/client installs, Linux client + server,
macOS DMG x64 + arm64. Runtime source: Azul CDN URL (`cdn.azul.com/zulu/bin/…`), pinned with sha256/size; the Azul
Metadata API (`api.azul.com/metadata/v1/zulu/packages/`) is only used to bump the manifest. Target: Zulu 25.38.201 (Java 25.0.5.1).

### Defects (fix first)
- [ ] `zulu.jre.bundle.macosx64` in `vpin-studio-ui/pom.xml` points at the aarch64 tarball
- [ ] `update-server-linux.sh` restarts with `java -jar` from PATH → start via `VPin-Studio-Server-linux_x64.sh` (bundled JRE)
- [ ] Release attaches `java-runtime-win.zip`, which no job builds; `java-runtime-mac-<arch>.zip` is built but unused
- [ ] `resources/update-runtime.bat` downloads a no longer existing `java-runtime.zip` from main → remove from client installer
- [ ] Dead `Updater.JRE_*` constants + `JRE_VERSION_CHECK` (and the pom comment asking to keep them in sync)

### Manifest + build
- [ ] `runtime.json` in repo root: `distroVersion`, `minimumDistroVersion`, per platform (`windows-x64`, `linux-x64`, `macos-x64`, `macos-aarch64`) `url`, `sha256`, `size`; attach to every release
- [ ] Maven (`vpin-studio-ui` download/unzip, installers) and `workflow.yml` (via `jq`, verify with `sha256sum`) read the manifest instead of hardcoded names; filter it into `vpin-studio-commons` resources
- [ ] `bump-jre.yml` workflow: query the Azul Metadata API per platform, write `runtime.json`, open a PR
- [ ] Linux client/server: JRE in a stable `jre/` folder, launcher scripts use `./jre/bin/java` and migrate old `zulu*-linux_x64/` folders; drop legacy macOS script zip + `VPin-Studio-macosx_aarch64.sh`

### Detection + update
- [ ] `RuntimeInfo` (java.version, `IMPLEMENTOR_VERSION` from `<java.home>/release`, os/arch, `managed` = bundled + writable, pending swap); never touch unmanaged runtimes
- [ ] `RuntimeUpdater` in commons: load manifest of the target release (release asset, fallback classpath), download, verify sha256/size, extract to `*.new`, validate with `java -version`
- [ ] Swap in the update scripts after exit: `runtime → *.old`, `*.new → runtime`, rollback if the start fails, delete `*.old` on first healthy start; runtime swap before app zip extraction, abort app update if `minimumDistroVersion` is not met
- [ ] Windows cabinet: `win32\java` shared by server, client and `VPin-Studio-App.exe` → swap only in `update-server.bat` once all are stopped (rename as lock test, retry, else next restart); standalone client swaps in `update-client-windows.bat`
- [ ] macOS: `zulu-25.jre/Contents` → `VPin-Studio.app/Contents/runtime/Contents`, then ad-hoc `codesign --force --deep -s -` + `xattr -cr`; read-only/translocated bundle → DMG hint. Verify the Azul layout matches jpackage on x64 + arm64
- [ ] REST: `GET /system/runtime`, `/system/runtime/{version}/download/start`, `/system/runtime/download/status`, `/system/runtime/install`; server update also stages the runtime when needed

### UI
- [ ] Update dialog: server/client runtime rows (`Zulu 25.34.17 → 25.38.201`), exact progress from manifest size
- [ ] Preferences/system info: runtime version, path, managed flag, "Update runtime" button; toolbar badge for recommended runtime updates
- [ ] i18n keys `updater.runtime_*` in all bundles

### Open questions
- Recommended runtime automatically with every app update, or only when forced + manual button otherwise?
- Azul CDN only, or re-host runtimes as release assets (~400 MB per release)?
- Linux servers under systemd with their own `ExecStart` → document
