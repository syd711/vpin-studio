# Discord Integration – Functional Analysis (2026-11-29)

**Status: D1–D14 fixed on 2026-11-29** (see "Fix notes" at the end).

Scope: connector `vpin-connector-discord` (`DiscordClient`, `DiscordListenerAdapter`, `BotCommand`, `DiscordWebhook`),
server `server/discord/` (`DiscordService`, `DiscordBotResponseService`, `DiscordBotCommandResponseFactory`,
`DiscordOfflineChannelMessageFactory`, `DiscordChannelMessageFactory`, `DiscordClientService`, `DiscordIpcConnection`,
`DiscordResource`), the event sources that post to Discord (`HighscoreChangeListenerImpl`,
`OfflineCompetitionChangeListenerImpl`, `UniversalUploadService.notifyUpdates`, `DefaultTableAndFrontendStatusChangeListenerImpl`,
`NotificationService`), player resolution (`PlayerService`) and the UI logic (`DiscordBotPreferencesController`,
`DiscordBotAllowListDialogController`, `DiscordWebhookPreferencesController`, `CompetitionOfflineDialogController`).
Not in scope: layout, the generic webhooks (`.claude/webhooks-analysis.md`), the VPin Mania Discord bot/challenges
(PHP backend + `ManiaChallengeCompetitionSynchronizer`).

## 1. How it works today

Three independent features share the "Discord" label:

| Feature | Mechanism | Settings |
|---|---|---|
| **Bot** | JDA 5 gateway connection with the user's bot token (`DiscordClient`) | `discordBotToken`, `discordGuildId`, `discordChannelId`, `discordUpdatesChannelId`, `discordBotAllowList`, `discordBotCommandsEnabled` |
| **Rich presence** | Discord RPC over the local named pipe `\\.\pipe\discord-ipc-N` (`DiscordIpcConnection`), app id `1561577868813668442` | `discordClientSettings` (`launchOnStartup`, `statusUpdateEnabled`) |
| **Webhook test page** | `DiscordWebhook.call(url, msg)` from the UI | none (URL is not persisted) |

**Bot lifecycle:** `DiscordService.afterPropertiesSet` starts a "Discord Initializer" thread → `recreateDiscordClient()`
→ `new DiscordClient(token)` (`JDABuilder.create` with intents DIRECT_MESSAGES, GUILD_MESSAGES, GUILD_MEMBERS,
MESSAGE_CONTENT, `MemberCachePolicy.ALL`, `awaitReady()`), then `applyDefaultDiscordSettings()` (default guild id +
allow list). A token change (`preferenceChanged`) recreates the client synchronously on the request thread;
`isEnabled()` == "client != null".

**What the bot posts** (all through `DiscordClient.sendMessage*`, synchronous `.complete()`):

| Trigger | Target | Content |
|---|---|---|
| `HighscoreChangeListenerImpl.highscoreChanged` – active OFFLINE competition with channel | competition channel | "X created a new highscore… Competition: …" + full current highscore list |
| same event, not initial / not replay, raw present | default channel (`discordChannelId`) | "X created a new highscore…" + full list |
| `competitionStarted` (OFFLINE, channel set, bot online) | competition channel | started card PNG + text (+ current list if no reset) |
| `competitionFinished` | competition channel | finished card (rendered in `Platform.runLater`) or text fallback |
| `competitionDeleted` (active) | competition channel | "…has been cancelled." |
| `UniversalUploadService.notifyUpdates` after upload | updates channel | embed "New Table Installed"/"Table Updated" + VPS link/image |
| table launch / exit, frontend exit/restart | bot presence | `Activity.playing("<table>")` / cleared |

Discord members are also a **player domain**: `PlayerService.getPlayerForInitials` falls back to
`DiscordService.getPlayerByInitials`, which parses initials from nicknames of the form `Name | [ABC]`
(`resolveInitials`, requires both `|` and `[`). Matching Discord players are mentioned as `<@id>` in messages.

**Bot commands:** `DiscordListenerAdapter.onMessageReceived` → content starting with `/` and `isValidChannel()` →
`BotCommand` → `DiscordBotResponseService.onBotCommand`: `/commands`, `/help`, `/competitions`, `/recent`,
`/hs <name|id>`, `/find <term>`, `/ranks`, `/player <initials>`. `isValidChannel` only accepts **private channels
(DMs)**; with an empty allow list every DM is accepted, otherwise only allow-listed user ids.

**Rich presence:** `tableLaunched` (if `statusUpdateEnabled`) → executor thread → HEAD check of the Mania wheel
`https://vpin-mania.net/wheels/<vpsId>.png` → connect pipe (handshake) → `SET_ACTIVITY` with details, start
timestamp and wheel as large image. `tableExited` / frontend exit / restart → clear + close pipe.
`launchOnStartup` runs `Update.exe --processStart Discord.exe --process-start-args --start-minimized`.

## 2. Findings (most severe first)

### D1 – "Bot commands enabled" toggle has no effect
`discordBotCommandsEnabled` is written by `DiscordBotPreferencesController` (checkbox) but never read on the server.
Unchecking it only disables the "Select users" button; DM commands keep being answered.
*Fix:* read the flag in `DiscordService.applyDefaultDiscordSettings()` / `preferenceChanged` and pass it to
`DiscordListenerAdapter` (ignore commands when off).

### D2 – Allow list fails open
- An empty allow list means "everyone may use commands" (`isValidChannel`), so the list fails *open*.
- `DiscordService.getAllowList()` only keeps ids that `jda.getUserById` can resolve (user cached, i.e. shares a guild
  with the bot); unresolvable ids are silently dropped. If none resolve (users left the server, cache not
  filled), the effective list is empty → **all DMs are accepted**.
- `DiscordBotAllowListDialogController` rewrites the preference from that resolved list on every checkbox toggle, so
  unresolved ids are deleted permanently; unticking the last user switches from "only X" to "everyone".
- Any Discord user who shares *any* guild with the bot can DM it and read cabinet data, and `/hs` triggers a highscore
  scan (see D6).
*Fix:* keep raw ids (`List<Long>` parsed straight from the preference) for the filter, use resolution only for
display; combined with D1, "commands off" becomes the explicit way to say "nobody", and the empty-list text
(`pref.discord_bot.no_users_filtered`, "All server members…") should say "anyone who can DM the bot".

### D3 – `/hs` and `/find` never match uppercase input
`game.getGameDisplayName().toLowerCase().contains(cmd.getParameter())`: the parameter is not lowercased.
`/hs Medieval Madness` → "No matching table found"; only all-lowercase terms work.
Also `/hs 12` returns the first table whose *name* contains "12" before checking ids (first-match loop).
*Fix:* lowercase + trim the parameter once; check the id match before the name match.

### D4 – Long bot replies are silently dropped (2000 character limit)
Replies are sent unchecked via `channel.sendMessage(result).queue()`. JDA throws `IllegalArgumentException` for
content > 2000 characters, the exception ends up in JDA's listener error log, and the user gets no answer.
Realistic overflows: `/ranks` lists *every* initials ever seen in highscores (default ROM initials included, ~55
chars/line → > ~35 entries), `/competitions` (~400 chars per competition + scores), `/player` for a player with many
entries. *Fix:* truncate/limit lines (e.g. top 25) or split into multiple messages; same guard in
`DiscordClient.sendMessage(String)` for highscore posts.

### D5 – Discord failure at competition start skips the highscore reset
In `OfflineCompetitionChangeListenerImpl.competitionStarted` the Discord post (`discordService.sendMessage(... image ...)`,
the only `sendMessage` overload without try/catch) and the started-card rendering run *before*
`highscoreBackupService.backup()` / `resetHighscore()` and the wheel badge, inside the same try. Any Discord error
(missing Attach Files / Send permission, deleted channel, network) → exception → **no backup, no reset, no badge**;
the competition runs on the old highscore. *Fix:* do the reset/badge first, or wrap the Discord part in its own
try/catch (and make `DiscordService.sendMessage(..., byte[] ...)` catch like the other overloads).

### D6 – Highscore posts: duplicates, wrong standings, missing gating
`HighscoreChangeListenerImpl.highscoreChanged`:
- The comment says "send the default message if no competition update was sent", but the default message is
  **always** sent too. A competition game posts twice; if the competition channel is the default channel the same
  news appears twice in one channel.
- The competition branch has **no** `isInitialScore()` / `isEventReplay()` check (only the default branch has), so
  replays/initial scans can post competition messages.
- The competition message appends the *full current highscore list* as "the current highscore". For a competition
  without reset this shows pre-competition scores, while `competitionFinished` deliberately uses the competition
  window scores ("the final results are the competition scores, not the raw highscore list") – players see standings
  during the competition that differ from the final result. Use `competitionService.getCompetitionScore(id)` instead.
- The method is `synchronized` and each send is a blocking `.complete()` REST call; Discord latency or a 429
  rate-limit wait stalls all highscore processing.
- `/hs` calls `highscoreService.scanScore(game, BOT_CMD)`, so a DM can fire these posts (and runs a scan) on demand.

### D7 – `validateSettings()` deletes the configuration on transient lookup failures
If `getGuildById(serverId)` returns null, `validateSettings` saves `discordGuildId = null` and `discordChannelId =
null` (non-silent); a missing channel clears `discordChannelId`. It runs every time the bot preference page opens
(`initialize` → `validateDefaultSettings`). Null can be transient: guild unavailable during a Discord outage, or the
negative cache in D8. Result: default/updates postings stop silently until the user reconfigures.
*Fix:* report the problem in `DiscordBotStatus` instead of deleting preferences.

### D8 – `DiscordClient` caches: stale objects, null cached, not thread-safe
- `getGuild()` stores `null` for unknown ids (`guilds.put(id, null)`) and `containsKey` then returns null forever →
  after a re-invite (or any temporary miss) every call fails until `clearCache()` (only called from the prefs UI).
- It caches `Guild` *objects*. JDA advises keeping ids: after a non-resumable reconnect JDA rebuilds its cache and
  the held objects go stale (stale member lists → `getPlayerByInitials` misses new members / renamed initials).
  Just use `jda.getGuildById(id)` (O(1) lookup) every time.
- `guilds`, `messageCacheById`, `pinnedMessagesCache` are plain `HashMap`s written from JDA event threads
  (`invalidateMessageCache` on every bot message) and server threads.
- `messageCacheById` grows with every sent message and is never evicted (only read by the dead pin code, see D14).
- `DiscordService.discordClient` is not `volatile` and `recreateDiscordClient` is not synchronized; the initializer
  thread and a concurrent `validateSettings()` (prefs page open during startup) can both create a client → two gateway
  sessions with the same token (double command replies). Line 198 also nulls an existing same-token client without
  shutting it down (leak if ever reached).

### D9 – Bot sends block the JavaFX thread and event threads
- `competitionFinished` renders the card *and* uploads it inside `Platform.runLater` → blocking network I/O on the
  server's FX thread (pause menu, overlays, notifications freeze during the upload); a send exception there has no
  handler.
- Bot commands are executed synchronously in `onMessageReceived` on the JDA event thread, including `scanScore`
  (file/NVRAM read, PINemHi) → all other Discord events wait.
- `DiscordWebhookPreferencesController.onTest` runs `DiscordWebhook.call` (HTTP) inside `Platform.runLater`; so do
  `onValidate` and the token dialog in `DiscordBotPreferencesController` (REST calls that may create a JDA client
  and `awaitReady()`).

### D10 – Channel list is filtered by @everyone visibility, not by bot permissions
`DiscordClient.getChannels()` hides every text channel whose @everyone override denies VIEW_CHANNEL, except the
hard-coded names `bot-test-channel`, `online-competitions`, `offline-competitions`. A private channel the bot *can*
post into cannot be selected; public channels where the bot lacks Send/Attach permissions are offered and fail at
runtime (see D5). The permission endpoints (`/discord/permissions/competitions/managechannel/...`) exist but no UI
uses them. *Fix:* filter with `guild.getSelfMember().hasPermission(channel, VIEW_CHANNEL, MESSAGE_SEND,
MESSAGE_EMBED_LINKS, MESSAGE_ATTACH_FILES)`, drop the name allow list.

### D11 – Changing the bot token wipes server and channel selection
`onTokenEdit` calls `resetToken()` before saving the new token; `resetToken` sets the combos to null, whose listeners
write `""` to `discordGuildId`, `discordChannelId`, `discordUpdatesChannelId`. Rotating the token of the *same* bot
(e.g. after a leak) therefore drops the whole configuration. Only the explicit "Delete token" should do that.
Also: the token is displayed in clear text in the page (`botTokenLabel`) and served unmasked by
`GET /api/v1/preferences/discordBotToken`.

### D12 – NotificationService reports "published to Discord" without checking
The "notification.discord.published" overlay is shown whenever `discordNotification` is on and guild + channel ids
are set – regardless of whether the bot is connected, whether `HighscoreChangeListenerImpl` actually sent (initial
score / replay / empty raw are skipped there) or whether the send failed. Its origin filter (TABLE_EXIT /
TABLE_LAUNCH / FRONTEND_LAUNCH) also differs from the listener's. *Fix:* show it from the Discord send result (e.g.
`sendMessage` returned id > 0), or at least require `discordService.isEnabled()`.

### D13 – Smaller functional bugs
- `/hs`: `metadata == null` → the lambda evaluates `metadata.getStatus()` → NPE in the JDA thread, no reply.
- `/player` without parameter → `cmd.getParameter().toUpperCase()` NPE (the null check only covers the lookup).
- `/competitions` hard-codes `Type: offline` and shows the table highscore (`getScoreSummary`), not the competition
  standings (`getCompetitionScore`); the started/finished messages do, so the values differ.
- `getPlayerByInitials(serverId, null)` NPE (`initials.toUpperCase()`), `equalsIgnoreCase(x.toUpperCase())` redundant.
- `getPlayerByInitials` / `getPlayers()` iterate all guild members on every call; `getPlayerForInitials` is called per
  score in score summaries → O(scores × members) on big servers, and `getPlayersForDomain(DISCORD)` returns *every*
  member (also those without initials) as a player.
- `getGuildById` / `getGuilds` dereference `guild.getMemberById(botId)` without null check (use `getSelfMember()`);
  the `GuildInfo` flag means ADMINISTRATOR in one and VIEW_CHANNEL in the other.
- `getServers()` and `getMyServers()` are identical; `/myservers` ("administrated") returns all guilds.
- `DiscordClient.sendMessage(String)` / `sendEmbeddedMessage` / image variant throw `UnsupportedOperationException`
  for an unknown guild while the embed variant logs and returns -1; the guild check is meaningless anyway because the
  channel is resolved via `jda.getChannelById` (any guild).
- `applyDefaultDiscordSettings` ignores an emptied guild id (keeps the old default guild until restart).
- `validateSettings` with channel id but empty guild id → `Long.parseLong("")` → generic validation error.
- `getBeatenMessage`: "beaten their own highscore" compares initials only, so two different `???` players match.
- Rich presence: `DiscordIpcConnection.readResponse()` blocks without timeout (a hung Discord client stalls the
  executor forever); a pipe that broke mid-game makes the next `setActivity` fail once with no retry. RPC only works
  if the server runs in the same Windows user session as Discord (not as a service) – worth a hint in the UI.
- The bot presence (`setActivity`) has no opt-out, unlike rich presence (`statusUpdateEnabled`) and Mania
  (`shareDiscordActivity`).
- Copy/paste error text in the allow list dialog: `msg.failed_to_update_playlists`.
- All `DiscordResource` endpoints are GET, including the side-effecting `/clearcache` and `/client/launch`.

### D14 – Dead code from the removed DISCORD / SUBSCRIPTION competition types
`CompetitionService.deleteRemovedCompetitionTypes()` deletes those competitions, but the connector still carries
their machinery, none of it called from the server or UI:
`createChannel`, `getCategory`/`getSubscriptionCategory`/`createCategory`, `getCategories` (only for `DiscordServer`
DTOs), `pinMessage`/`unpinMessage`/`getPinnedMessages` + `pinnedMessagesCache` + `PinnedMessages` + the stale Javadoc
on `pinMessage`, `invalidateMessageCache` (and the invalidation on every bot message in `onMessageReceived`),
`setTopic`/`getTopic`, `deleteChannel`, `setSlowMode` (no-op), `sendEmbeddedMessage`, `getMessage`/`messageCacheById`,
`DiscordCache`, `Permissions` + `hasPermissions` + `hasManageChannelPermissions` + both permission endpoints,
`/discord/player/{serverId}/{id}`, `CompetitionIdUpdater` bot-owner checks (verify), the commented slash-command
registration in `onGuildReady`.
Also dead/orphaned: the **Discord webhook preference page** – the URL binding is commented out, nothing is persisted
and the server never uses a Discord webhook (`Preferences.discordWebHookUrl` is an orphan column); `DiscordWebhook`
(413 lines) exists only for this test button.

## 3. Suggested order

1. D1 + D2 (command gating and allow list – security relevant, small change in `DiscordService` / listener).
2. D5 (reset skipped on Discord error), D3, D4, D13 NPEs – each a few lines.
3. D6 (single post per event, competition standings, gating), D12.
4. D7 + D8 (no preference deletion, drop the guild cache, thread-safe client recreation).
5. D9, D10, D11.
6. D14 cleanup: remove the dead connector code and either remove the webhook page or turn it into a real
   "post highscores via webhook" option.

Tests to add: `DiscordBotResponseServiceTest` (uppercase `/hs`, id vs name, `/player` without parameter, reply
length), `DiscordListenerAdapter` filter (commands disabled, allow list, guild vs DM),
`HighscoreChangeListenerImplTest` (competition + default not both, replay gating),
`OfflineCompetitionChangeListenerImplTest` (reset still happens when the Discord send throws).

## 4. Fix notes (2026-11-29)

- D1/D2: `DiscordListenerAdapter.isAccepted()` checks `discordBotCommandsEnabled`, DMs only, raw allow-list ids
  (`DiscordService.getAllowListIds()`); unresolvable ids are shown with their id and kept by the dialog.
  Empty list still means "everyone who can DM the bot" (UI text updated); disabling commands blocks everyone.
- D3: `/hs`, `/find` lowercase the term, exact id match first. D4: `DiscordMessageSplitter` splits replies and
  posts at 2000 chars (code blocks closed/reopened), embed descriptions truncated to 4096; `/ranks` top 25.
- D5: `postCompetitionStarted` in its own try, all `DiscordService.sendMessage` overloads catch.
- D6/D12: `HighscoreChangeListenerImpl` skips initial/replay events, posts competition *standings*
  (`getCompetitionScore`), the default message only if no competition message was sent, on an own thread;
  `NotificationService.discordHighscorePublished()` only after a successful send.
- D7: `validateSettings` only reports (also checks the updates channel). D8: no entity caches in `DiscordClient`,
  `volatile` client, synchronized recreate, same-token client kept.
- D9: bot commands on an own executor, finished card uploaded off the FX thread, prefs page REST calls via `JFXFuture`.
- D10: channel list = text channels where the bot has View/Send/Embed/Attach.
- D11: token change keeps server/channels, `GET /preferences/discordBotToken` is masked, dialog starts empty.
- D13: NPEs fixed, `/competitions` real type + standings, `getMembersByInitials`, Discord domain players only with
  initials, `/myservers` + `/player` + permission endpoints removed, `/clearcache` and `/client/launch` are POST,
  new setting `discordBotActivityEnabled` (bot "playing" status), IPC 5s timeout + one reconnect.
- D14: dead pin/channel/category/topic/webhook code removed (connector, rest-client `DiscordCategory`, webhook
  preference page + keys). Kept on purpose: `Preferences.discordWebHookUrl` column (DB compatibility, used by
  `PreferencesServiceTest`) and the `CompetitionIdUpdater` bot-owner check (part of the tourney id format).
