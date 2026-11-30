- make a deep review of the wiki documentation. make sure that no documentation is in the "documentation" folder of the Studio except screenshots. Rewrite articles if required. create new documenatation where it is feasable. Make sure the documenation feature of the mcp server has everything it needs. consider also the .md files you generated in the .claude fodler for the different analysis and their fixes. 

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


## Exporter analysis (`server/exporter`, 2026-11-30)

Endpoints `GET /api/v1/export/{tables,highscores,backglasses,media}` (download) and `/…/plain` (inline). Nothing in
the UI, REST client, MCP server or the documentation calls them. **Fixed 2026-11-30** (31 tests in
`server/exporter/*Test`):

- [x] Security: `filepath` (arbitrary file write via GET) removed → 400 `export.error.filepath`. `filetype` is limited to `csv|html`,
  and `Content-Disposition` is built with `ContentDisposition`
- [x] Request state moved into the `ExportOptions` record (no mutable fields on the singletons, so the delimiter no
  longer leaks). `delimiter`/`quote`/`escape` are validated → 400 `export.error.invalid_option`. An empty `quote`/`escape`
  disables the character
- [x] `ExportTable` (header + rows, padded to the header size) + `BeanColumns` (sorted reflection columns, an empty cell
  when a getter fails) → rows always match the headers. Backglass loop bug fixed (all DirectB2SData columns are exported)
- [x] RFC 4180 CSV by default (no escape char, quotes doubled, CRLF, no trailing delimiter). The manual
  `replaceAll(delimiter…)` escaping was removed
- [x] Responses are `ResponseEntity<byte[]>`: no double write, `text/csv;charset=UTF-8` with a BOM for downloads (none
  for `/plain`), file names `tables|highscores|backglasses|table-media.csv/.html`. Errors return 500
  `export.error.failed` or 400 instead of 200 with error text (keys in all 6 server bundles; old `export.error.highscores/media` removed)
- [x] `CsvHtmlConverter` replaced by `ExportWriter.toHtml`: self-contained page (inline script: filter, sort, column toggle,
  CSV download), no CDNs, built from the table instead of re-parsing the CSV
- [x] `ExportEntityConverter`: generic Collection/array/Map/enum/Instant/Date handling, no WARN log spam. File
  properties get the header `…Exists`
- [x] Stale ignore-list entries removed. Frontend columns that have the same name as a Studio column get the prefix `frontend.`
  (`frontend.gameDisplayName`), so headers are unique
- [x] Backglass: `scores` list dropped (`nbScores` stays), log message fixed, no INFO per table
- [x] Highscores: all emulators (not only VPX), always 10 positions, raw numeric scores (no locale formatting)
- [x] Media: `details=true` exports file names instead of counts
- [x] All exporters use `gameService.getKnownGames(emulatorId)` filtered by `emulatorId`/`gameId`
- [x] Table export only reads frontend data / PUP packs when those columns are exported

### Still open
- [ ] Performance: the export still runs synchronously in the request thread (one `getTableDetails` per game, every
  `.directb2s` parsed). Make it a job with progress if large installations time out
- [ ] Is the exporter still used at all (external scripts, wiki)? If not: remove it, or add a UI entry (Tables toolbar
  "Export…") + REST client methods + docs (parameters are documented in the `ExporterResource` Javadoc)
- [ ] Keep the reflection-based "all columns" export (every new Game getter becomes a column), or switch to a fixed,
  versioned column set?
- [ ] Breaking changes for possible external users: `filepath` removed, CSV now RFC 4180 (no `\` escaping), column
  names `…Exists` / `frontend.…`, downloads are `.csv` instead of `.xls` → mention in the release notes

## scripteval package analysis (2026-11-30)

`server/scripteval` (EvalEx 3.3.0) is the small VBScript expression evaluator behind `VPXFileScanner`
(ROM / GameName / TableName / PUP pack / DMD project folder / included scripts). Only caller: `VPXFileScanner`;
tests: `EvaluationContextTest`, `FunctionsAndOperatorsTest`, `ScriptTest`. All findings below were reproduced with
a scratch harness against the real classes; the scan was also run over the 401 tables in `C:\vPinball\VisualPinball\Tables`
(11.6 s total, max 1.1 s for a 66k-line script → performance is fine, no action needed).

### Bugs (confirmed)
- [ ] **Pending expressions collide**: `onEvalExpressions` is a `HashMap<ASTNode, Consumer>` and EvalEx `ASTNode`/`Token`
  have value equality. Two pending expressions with the same text (e.g. `Controller.GameName = cGameName` and
  `FlexDMD.GameName = cGameName` before `cGameName` is known, or `x1 = y` / `x2 = y`) share one key → only the last
  consumer survives. Repro: two `onEvaluateString("y", …)`, then `setVarValue("y", "v")` → first consumer never called.
  Fix: `List`/`IdentityHashMap`-backed `LinkedHashMap` of entries (also makes evaluation order deterministic).
- [ ] **First value vs. last value**: pending consumers fire on the *first* assignment of a variable, while the variable
  itself keeps the *last* one. Real case "Twilight Zone_VPX_2.1" / "Twilight Zone (1993)" / SG1bsoN mod:
  `.GameName = cGameName` comes before a `Select Case` with `cGameName = "tz_94ch"` / `"tz_94h"` → `gameName=tz_94ch`,
  `rom=tz_94h`. Same root cause: stale pending var expressions override newer values
  (`x = y`, then `x = "abc"`, then `y` defined → `x` becomes y's value). Fix: drop the pending consumer of a variable
  when it gets a new expression/value (`setVarExpression`/`setVarValue`), decide on one consistent policy.
- [ ] **Consumer gets an `ASTNode` string**: `evaluateOnEvalExpressions()` only checks `ev != null`, not
  `!ev.isExpressionNode()` (unlike `onEvaluateExpression`). A pending top-level assignment (`onEvaluateString("a = b")`)
  immediately delivers `"ASTNode(parameters=[], token=Token(… value=a …))"` to the consumer and is removed.
- [ ] **VBScript `""` escape unsupported**: `"ex""otic"` → parse error → value lost (`ScriptTest.checkExotic` is commented
  out because of this). Fix in `cleanExpression`: inside string literals turn `""` into `\"`.
- [ ] **`&H`/`&h` replaced inside string literals**: `"Tom&harry"` → `Tom0xarry`. The hex rewrite (and the `\` doubling)
  must only touch code outside quotes; also `&H1F&` (VBScript Long suffix) and `&O` octal fail to parse.
- [ ] **`=` is always assignment**: comparisons inside expressions mutate state, e.g. `"x" & (RomSet = 3)` sets `RomSet`
  to 3. Only treat `=` as assignment at top level / in `Const` lists (`TO_ARRAY` args), equality elsewhere.
- [ ] **`&` precedence**: `&` uses additive precedence, VBScript evaluates `+`/`-` first: `"a" & 1 + 2` gives `a12`
  instead of `a3`. Use a precedence below `OPERATOR_PRECEDENCE_ADDITIVE` (above comparison).
- [ ] **Structure access is case sensitive**: the simulated `Table1` map only answers `Table1.Filename`;
  `Table1.FileName` → null and `FileName` is recorded as undefined var. Use a case-insensitive map (TreeMap CI).
- [ ] **EvalEx constants shadow script variables**: `e`, `pi`, `null`, `true`, `false` and `DT_*` win over script vars
  (`e = 5` stores 5, but `e` evaluates to 2.718…). Remove the unneeded default constants from the configuration.

### VBScript semantics gaps (scanner accuracy)
- [ ] Value formatting in concatenation: `True` → `"true"` (VBS `"True"`), `Null` → `"null"` (VBS `""`), `2.50*2` →
  `"5.00"` (VBS `"5"`), `1/3` → 68 digits. Normalize in `InfixConcatOperator` (stripTrailingZeros, VBS bool/null text).
- [ ] No VBScript string functions (`Left`, `Mid`, `Right`, `UCase`, `LCase`, `Replace`, `Trim`, `Chr`, `CStr`, `Int`…):
  every expression using them is silently dropped. Add the few that show up in ROM/folder expressions.
- [ ] `Select Case` is not evaluated, the last `Case` assignment wins ("Twilight Zone (Bally 1993) VPW Edition" →
  `tz_92` although `Romset = 1` selects `tz_94h`). Could reuse `VPXFileScanner.evaluateCondition` like the single-line `If`.
- [ ] Self-referencing pending expressions are applied after the fact: `n = n + 1` before `n` is known, then `n = 1`
  → `n = 2`. Line order is lost for every lazily resolved value; document or keep a per-variable "assigned at line".
- [ ] Rom is only taken from the `cGameName`/`GameName` variables: `Controller.GameName = "potc_600as"` (Pirates of the
  Caribbean) gives `gameName` but `rom=null`. Check whether callers fall back to `getGameName()`; if not, do it in the scanner.
- [ ] `Private Const` / `Public Const` lines are not matched (`lineEvaluateVars` only checks `startsWith("const ")`),
  `set x = …` lower case is not stripped by `VAR_PATTERN` (`Set *` is case sensitive).

### Robustness / code quality
- [ ] `evaluateOnEvalExpressions` swallows every exception, including ones thrown by the consumers (scanner callbacks) →
  failing consumers are retried on every later trigger and never logged. Catch `EvaluationException` only, log the rest.
- [ ] Every `onEvaluate*`/`setVarExpression` call re-runs all pending expressions (`if (!onEvalExpressions.isEmpty())`),
  and pending ones never expire (every unresolvable assignment in the whole script stays in the map). Fine for today's
  scripts (see timing above), but only re-run when a var was actually defined.
- [ ] `hasDirty` recursion → turn into a `do … while (dirty)` loop; `hasDirty`/`isOnEval` are package-private mutable
  fields → `private`.
- [ ] Map mutation while iterating (suspected, not reproduced): a lazy assignment inside `evaluateOnEvalExpressions` can call
  `setVarExpression(var, ASTNode)` → `onEvalExpressions.put` with a new key → `ConcurrentModificationException`, which the
  catch-all turns into a silent retry/infinite loop risk. Iterate over a snapshot.
- [ ] `setData` override: `undefinedVars.remove(v) || onEvalVars.remove(v)` short-circuits, so a var in both sets stays in
  `onEvalVars`; `setVarExpression(String)` adds the var to `onEvalVars` even when it was evaluated immediately;
  `setVarExpression(String, ASTNode)` comment says "only if evaluated" but removes unconditionally.
- [ ] `getAllVariablesForNode` reports structure members (`Filename` of `Table1.Filename`) as undefined vars.
- [ ] `InfixAssignOperator` assumes the left operand is a variable token; `(a+b) = 3` / `obj.prop = 3` stores under `+`/`.`.
- [ ] `evaluateExpression` logs every failure at INFO (only tests use it today; would flood the log if the scanner did).
- [ ] Javadoc typos/mismatches: "OCnsumer", "teh", `addUndefinedVar` documented as public but private; `evaluate*`
  public API is test-only.
- [ ] Tests: add regression tests for every bug above, re-enable `ScriptTest.checkExotic`, add a `Select Case` and a
  "two pending consumers on the same expression" scenario.
