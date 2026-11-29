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
