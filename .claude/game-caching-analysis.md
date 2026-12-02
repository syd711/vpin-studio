# Server Game Caching – Functional Analysis (2026-11-29)

Scope: `GameCachingService`, `GameEmulatorCache`, `GameDetailsRepositoryService` and their callers/invalidators
(`GameService`, `VPinMameRomAliasService`, `HighscoreMonitoringService`, `WovpService`, resources).

## 1. How it works today

**Structure:** `Map<emulatorId, GameEmulatorCache>` (ConcurrentHashMap). Each `GameEmulatorCache` holds a plain
`ArrayList<Game>`, a `fullyLoaded` flag and `pendingNewGameIds`.

**Building a Game** (`applyGameDetails` + `applyGameValidation`):
1. Frontend row (`frontendService.getOriginalGame` / `getGamesByEmulator`) + emulator.
2. `GameDetails` row by `pupId`. Missing → *new game*: `TableDetails` + `romService.scanGameFile` (VPX/FP), save.
3. Merge: launcher, ROM/table name fallbacks, alias resolution, scanned fields, VPS ids, templates, PUP pack,
   ALT sound/color, cached b2s versions, VPS update info, highscore type (DB read; with `forceScoreScan` an NVRAM
   scan when no highscore record exists).
4. Validation (full or first-issue-only depending on filter settings) + score-config validation.

**Read paths:**

| Method | Cache use |
|---|---|
| `getKnownGames(-1)` / `GameService.getGames()` | all enabled **VPX** emulators, full fetch if not `fullyLoaded` |
| `getKnownGames(id)` / `getKnownFpGames(id)` | one emulator, full fetch if needed |
| `getKnownFpGames(-1)` | all enabled FP emulators |
| `getGame(id)` | linear scan of all caches; on miss builds one game, adds it to the cache (or a partial stub) |
| `getGamesByRom(emu, rom)` | **bypasses the cache**, rebuilds every game of the emulator |

**Invalidation:** `invalidate(id)` (remove + rebuild), `invalidateByRom`, `clearCacheForEmulator`, `clearCache`.
Triggered by the game lifecycle (created/updated/deleted), game data/asset change events, competition events,
emulator changes, alias file writes, b2s/VPX resources, `GameService.reload*`, and WOVP initial sync.

**New games** found in a full fetch: initial score scan, frontend kill (once), and their ids are queued in
`pendingNewGameIds`; `getVpxGames/getFpGames/getZenGames` drain the queue → `notifyGameCreated`.

## 2. Findings (most severe first)

### F1 – Highscore listener is never registered (stale highscore data in cache)
`GameCachingService implements HighscoreChangeListener` (`highscoreChanged`, `highscoreUpdated` → `invalidate`),
but `afterPropertiesSet` never calls `highscoreService.addHighscoreChangeListener(this)` (grep: no caller).
Both methods are dead code.
*Effect:* when a session produces the first highscore record of a table (or the type changes), the cached
`Game.highscoreType` keeps its old value (`null` / NVRam fallback) until something else invalidates the game or the
cache is reloaded.
*Fix:* register the listener. Be aware of re-entrancy: `getGame` → `getHighscore(force)` → `updateHighscore` can fire
`highscoreChanged` for the same id *while the game is still being built*. That would recurse into `getGame` (it is not
cached yet) → a second build. Either register and guard (ignore events for ids currently being built), or update
only `highscoreType` on the cached instance instead of a full invalidate.

### F2 – No concurrency control on the cache (races, duplicate work, duplicate DB rows)
- `GameEmulatorCache.games` is an unsynchronized `ArrayList`. Requests, listeners (highscore monitor thread,
  table status, WOVP thread, schedulers) call `addGame/removeGame/delete/getGames` at the same time. That is a data race:
  lost updates, a game listed twice (`contains` + `add` are not atomic), or a game missing.
- `getOrFetchEmulatorCache` checks and then acts with no lock. Two concurrent `getKnownGames` calls on a cold cache (UI
  startup + `GameService.initService` + WOVP thread + MCP/REST) each run a **full fetch**. Each fetch then:
  - runs the initial highscore scan for every new game, and kills the frontend,
  - creates `GameDetails` for new games: `findByPupId == null` → save. `saveLock` only serializes the save, not the
    check-then-insert. Result: **duplicate `GameDetails` rows**. This is the root cause behind the workaround in
    `GameDetailsRepositoryService.findByPupId` ("missing non-uniqueness"). That workaround then deletes
    `allByPupId.getFirst()`, which can be the row that holds user data (notes, templates, ignored validations,
    VPS ids).
- **Lost invalidations:** a full fetch takes its frontend snapshot at the start and `put()`s the finished cache at the end
  (seconds later for large setups). Any `invalidate(id)` in between goes to the old cache or to a stub, and the
  `put()` then replaces it with data read before the change. That data stays stale until the next invalidation.
- `loadingProgress` is keyed by emulator id, so concurrent fetches of the same emulator overwrite each other's
  counters, and the first one to finish removes the entry.

*Fix:* per-emulator load lock (or `computeIfAbsent` with a `FutureTask`), so concurrent callers wait for the one
running fetch. Use a thread-safe collection inside `GameEmulatorCache`, or better an `id → Game` map (see F9). Use a
version counter: invalidations during a fetch mark ids dirty, and they are rebuilt after the `put()`. Add a unique
constraint on `GameDetails.pupId`, or make the find-or-create one synchronized step.

### F3 – `getGamesByRom` rebuilds whole emulators on every NVRAM/score file change
`HighscoreMonitoringService.resolveGamesByRomOrTableName` calls `getGamesByRom` for **every emulator** on each
watched file change (NVRAM, and the other kinds that resolve by base name). `HighscoreBackupResources` calls it too.
`getGamesByRom` ignores the cache: it fetches all frontend games of the emulator and runs `applyGameDetails` (one
`findByPupId` DB query per game, alias, ALT sound/color, b2s, VPS, highscore DB read) **plus full validation** for every
game, and only then filters by ROM.
*Effect:* after every game session (the NVRAM is written at table exit) the server does a full table rebuild of each
emulator, on the cabinet, while the frontend is running again. This is probably related to the FPS findings in
`.claude/performance.md`. It also creates `GameDetails` for unknown games as a side effect (no initial scan, no
`gameCreated` event).
*Fix:* filter on the cached games (`getKnownGames(emulatorId)` + the same rom/tableName predicate). If fresh
instances are needed, rebuild only the matches.

### F4 – A full fetch can kill the frontend at any time
`fetchEmulatorGames` calls `frontendService.killFrontend()` as soon as a game without `GameDetails` is found. Full
fetches are not limited to startup or manual reload. They also run lazily after `clearCache()` (WOVP initial sync,
`reloadEmulator`), after `emulatorChanged` and after `clearCacheForEmulator`. A table added in Popper while the server
runs, followed by any of these, kills Popper, possibly in the middle of a game.
*Fix:* only kill when the fetch was started by the user (reload), or skip it while a table is running
(`TableStatusChangeListener` state). The WOVP sync already avoids running during play; the kill does not.

### F5 – Invalidation is more expensive than needed
- `invalidate(id)` first calls `getGame(id)` to find the emulator. If the game is not cached, that **builds** the game,
  then removes it and builds it again (2× scan/validation).
- The `getGame` path always uses `forceScoreScan = true`. For VPX games without a highscore record (unsupported or
  empty scores, which is common), **every invalidation runs a highscore read** (NVRAM/PINemHi or a file parse). Every
  competition event, asset change and data change pays this cost.
- New games found by a full fetch: `notifyGameCreated` → our own `gameCreated` → `invalidate` → a second full build
  right after the first.
- `gameAssetChanged` (ROM/ALT_COLOR/PUP_PACK/ALT_SOUND) calls `getVpxGames()` and `getZenGames()`. On a cold cache
  that is a full fetch inside an event listener.
*Fix:* locate the game with a cache-only lookup, and skip the rebuild when it is not cached (the next read loads
it). Use `forceScoreScan=false` for invalidation rebuilds, and keep the forced scan for `scanGame`. Skip
`gameCreated` invalidation for ids that were just built.

### F6 – New-game handling depends on the path that discovers the game
| Path | GameDetails created | Initial score scan | Frontend kill | `gameCreated` event |
|---|---|---|---|---|
| full fetch via `getVpxGames/getFpGames/getZenGames` | yes | yes | yes | yes (on drain) |
| full fetch via `getKnownGames(id)` for other emulator types (MAME, …) | yes | yes | yes | **never** (queue not drained) |
| `getGame(id)` (e.g. upload, `gameCreated` from upload) | yes | no | no | only if caller fires it |
| `getGamesByRom` | yes | no | no | no |

Once `GameDetails` exists, the game is never "new" again, so whichever path sees it first decides what happens.
*Fix:* move the new-game handling into one method used by every path.

### F7 – Alias invalidation misses removed aliases; inconsistent ROM matching
`VPinMameRomAliasService.saveAliasFile` calls `clearCache()` (which reloads the mapping from the **new** file)
*before* `invalidateAliasMappings()`. Games that used a deleted or changed alias are therefore not invalidated and
keep their old `rom`/`romAlias`.
Matching rules also differ:
- `invalidateByRom`: case-sensitive `equals`, trimmed, against `rom` and `romAlias`
- `getGamesByRom`: `equalsIgnoreCase` against `rom` and `tableName`
- `gameAssetChanged`: `equalsIgnoreCase` against `rom` and `tableName`

So a ROM change event in different case, or for a game known by its alias, invalidates differently depending on the
path. `aliasNamToRom` is also a plain `HashMap` that is mutated while game builds read it concurrently.
*Fix:* collect the old and new alias keys before reloading. Use one shared, case-insensitive matcher.

### F8 – Scope of "all games" is VPX only
`getKnownGames(-1)` (= `GameService.getGames()`, `getGameByVpsTable`, `clearMameCaches`, the INI/POV/RES/DIRECTB2S
invalidation) covers VPX emulators only. FP has its own `getKnownFpGames(-1)`. Zen is only reachable internally. MAME
and other emulators only appear with an explicit emulator id. Consequences:
- INI/POV/RES/DIRECTB2S asset events never invalidate FP games (FP tables can have b2s files).
- ROM asset events cover VPX and Zen, but not FP.
If this is intended, the `-1` contract should be named and documented. If not, it is a gap.

### F9 – Lookup cost
`getGameCached(id)` walks every emulator cache, and `GameEmulatorCache.getGames()` **copies the list** on every call.
That is O(N) plus an allocation per `getGame`. `GameService.getGames(List<Integer> ids)` is O(N·M). With ~1000 tables
and frequent `getGame` calls (listeners, resources, MCP), this adds up.
*Fix:* keep an `id → Game` index (ConcurrentHashMap) next to the per-emulator grouping. That also fixes most of F2's
list races.

### F10 – Orphaned `GameDetails` / reused frontend ids
`FrontendService.runDatabaseCleanup()` is private and **never called**, so `GameDetails` of games deleted outside
Studio (in Popper) are never removed. If the frontend reuses a deleted game id (SQLite rowid reuse when the highest id
was deleted), the new table inherits the old `GameDetails` (ROM, scanned assets, VPS ids, notes, templates) and is not
treated as new, so it is never scanned. This depends on the frontend's id allocation, so it needs verification.
*Fix:* call the cleanup at startup (after the frontend is initialized), or detect the mismatch by comparing
`GameDetails` against the game file (name/size/date).

### F11 – Redundant / overly broad cache clears
- `GameService.reload()` calls `clearCache()` twice (the second call alone is enough, after the emulator reload).
- `reloadEmulator(id)` clears that emulator and then clears **everything** anyway, so the "single emulator reload"
  is in fact a lazy full reload.
- `WovpService` clears the whole cache after the initial sync. On every startup with WOVP enabled, all tables are
  built twice. It also races with `GameService.initService` (both run on `ApplicationReadyEvent`, see F2). Only the
  games changed by the sync need invalidation.
- `emulatorChanged` clears the game cache but does not reload the alias map of that emulator.

### F12 – Minor
- The invalidate window: between `removeGame` and the re-add, `getKnownGames` returns a list without that game
  (the cache stays `fullyLoaded`). Clients that refresh at that moment briefly lose a row. Replace in place instead.
- Cached `Game` instances are shared and mutated in place (`refreshPupPackNames`) while they may be JSON-serialized
  by a request. This is harmless for single fields, but nothing guards it.
- `getKnownGames(-1)` filters `g.getEmulator() != null` after the cache was built. Such games are never cached by
  `getGame` (it returns null), but full fetches still put them into the cache list.
- `GameEmulatorCache.emulatorType` is stored but unused, and `equals/hashCode` on the cache is unused.

## 3. Suggested order of work
1. F1 (register the listener, with a re-entrancy guard). Small change, fixes stale data.
2. F3 (`getGamesByRom` via cache). Large performance win on the cabinet after each game.
3. F2 + F9 together: id index, per-emulator load lock, dirty-marking during a fetch, unique `pupId`.
4. F4 (no frontend kill during play) and F5 (cheaper invalidation).
5. F6/F7 consolidation, then F10/F11 cleanups.

`GameCachingServiceTest` exists. It is a good place to add tests for the concurrent fetch (F2), the getGamesByRom
cache use (F3) and the alias removal (F7).

## 4. Fix status (2026-11-29)

| # | Status | Change |
|---|---|---|
| F1 | fixed | listener registered; `gamesInBuild` guard skips events fired by the build's own forced score scan |
| F2 | fixed | per-emulator load lock; `GameEmulatorCache` is a `ConcurrentHashMap` by id; `FetchTracker` records invalidations during a fetch, replayed after `put()` (outside the lock); `clearCache` during a fetch discards the result; GameDetails find-or-create is atomic under `saveLock`; duplicate resolution keeps the row with the most user data (oldest on a tie). No DB unique constraint (existing duplicates would break the schema update) |
| F3 | fixed | `getGamesByRom` filters the cached emulator games |
| F4 | fixed | no frontend kill while `SystemService.isPinballEmulatorRunning()` |
| F5 | fixed | listeners use `evict` (refresh only if cached, in place, no forced score scan); public `invalidate` builds once; own `gameCreated` events skipped; asset events never trigger a fetch |
| F6 | fixed | one path for new games: initial score scan (`scanNewGameScore`) for every discovery path, the "created" event for full fetches of every emulator type, both outside the lock |
| F7 | fixed | alias save invalidates names of the old and the new mapping; one case-insensitive `matchesRom` (rom, alias, table name, Zen game name); alias map is concurrent |
| F8 | fixed | asset events cover all cached games (all emulators); `-1` contract documented on `getKnownGames/getKnownFpGames` |
| F9 | fixed | id lookup is one map get per emulator, no list copies |
| F10 | **not changed** | `runDatabaseCleanup` was disabled on purpose ("breaks with the game detection"), and `getGameIds()` only covers *valid* emulators and swallows SQL errors → enabling it would delete GameDetails (notes, templates, VPS ids) of temporarily invalid emulators. Needs a safe id source first |
| F11 | fixed | single clear in `reload()`; `reloadEmulator` only clears that emulator; WOVP startup invalidates the weekly competition tables before/after the sync instead of clearing everything; `emulatorChanged` reloads the emulator's alias map |
| F12 | mostly fixed | in-place replace (no missing-row window); games without emulator filtered at fetch; unused cache fields removed. Shared instance mutation by `refreshPupPackNames` left as is |
