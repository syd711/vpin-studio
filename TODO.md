- review the VR mode against the latest vpx 10.9 changes
- review the cabinet monitor





The new iScored rules hold up in the code: only played scores are submitted, known scores are skipped, and the first game after a reset counts. The review found 9 other issues, most of them where VPX 10.8 and 10.9 copies of a table coexist or a table is upgraded.

I only read the code: I ran no tests and made no calls to iScored. Nothing is fixed yet.

High

1. Scores from the wrong table version can be submitted (IScoredGame.java:158). A table without a VPS version matches a game room entry that is restricted to one version.
    - 10.9 tables linked through their .info file start exactly like that (GameMediaService.java:369 links them with version null).
    - If the correct 10.8 version is also installed, its subscription lets the 10.9 copy's scores through.
2. A second game room with the same table never gets scores (IScoredCompetitionSynchronizer.java:325). The check for an existing subscription ignores the room URL, so the second room gets no subscription. The submission does check the URL and skips that room.
    - The UI has the same gap in IScoredSubscriptionsController.getGameRoomGameModels. The second room looks subscribed, and "Delete" there removes the first room's subscription.
3. The check against existing scores uses old data (IScoredService.submitScore). The room is reloaded, but the scores and tags come from the game object loaded before.
    - If one game produces two scores for a player, the lower one is posted too, even with vps:singlescore. This is more likely now that first-game scores are submitted.
    - For rooms without synchronization, the data can be much older.

Medium

4. Tables added later get no competition ID (synchronizeMatchingGames). A 10.9 copy uploaded after the subscription exists only gets the badge and tags. It is missing from the iScored filter and from playlists using TourneyID like '%iscored%'. Tables copied with Move/Copy are fine.
5. Upgrading a table leaves iScored data behind. If the VPS version changes, the cleanup searches for the old version and no longer finds the table. Its competition ID, tags and badge stay.
6. Cleanup only handles the first installed copy.
    - With 10.8 and 10.9 side by side, the second copy keeps its badge (CompetitionChangeListenerImpl.competitionDeleted) and tags (removeTags).
    - The badge cleanup also skips Future Pinball tables.
    - Deleting a subscription or a game room by hand removes no tags at all.
7. No timeouts on iScored requests (IScored.java, loadJson and both submit methods). The room sync runs before the highscore scan at table exit, so if iScored hangs, everything after it hangs too: scan, Discord and highscore cards.

Low

8. "Locked" is never detected. Nothing sets the value, so the lock checks and the lock icon never apply. I don't know whether the iScored API returns this field.
9. The scheduled and table exit syncs only add subscriptions. Games removed or hidden in the room stay subscribed until a server restart, a settings change or a reload in the UI. Scores can still go to a hidden game in the meantime.

I would fix 1 to 3 first, since they affect which scores get posted, then 4 to 7.

For 1, I suggest never submitting tables without a VPS version to version-restricted entries, and writing the reason to the event log. The catch is that anyone relying on the loose match has to set the version first.

Should I fix all nine, including that stricter rule for 1?                                                                                                                  