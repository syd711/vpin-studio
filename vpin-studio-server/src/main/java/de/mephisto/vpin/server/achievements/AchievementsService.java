package de.mephisto.vpin.server.achievements;

import de.mephisto.vpin.restclient.doftester.ServerEventType;
import de.mephisto.vpin.server.listeners.ServerEvent;

import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.VpxVersionChangeListener;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.commons.fx.achievements.BadgeMedal;
import de.mephisto.vpin.commons.fx.notifications.Notification;
import de.mephisto.vpin.commons.fx.notifications.NotificationFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.achievements.AchievementsSettings;
import de.mephisto.vpin.restclient.achievements.BadgeInfo;
import de.mephisto.vpin.restclient.achievements.LevelInfo;
import de.mephisto.vpin.restclient.alx.AlxSummary;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.server.achievements.model.AchievementPlayerState;
import de.mephisto.vpin.server.achievements.model.AchievementPlayerStateRepository;
import de.mephisto.vpin.server.achievements.model.AchievementSession;
import de.mephisto.vpin.server.achievements.model.AchievementSessionRepository;
import de.mephisto.vpin.server.achievements.model.AchievementUnlock;
import de.mephisto.vpin.server.achievements.model.AchievementUnlockRepository;
import de.mephisto.vpin.server.achievements.nvram.NvramSnapshot;
import de.mephisto.vpin.server.achievements.progression.BadgeEvaluator;
import de.mephisto.vpin.server.achievements.progression.BadgeStats;
import de.mephisto.vpin.server.achievements.progression.LevelCalculator;
import de.mephisto.vpin.server.achievements.progression.RarityTier;
import de.mephisto.vpin.server.achievements.progression.Spike1Tables;
import de.mephisto.vpin.server.achievements.rules.AchievementRule;
import de.mephisto.vpin.server.achievements.rules.PlayerProgress;
import de.mephisto.vpin.server.achievements.rules.RuleEvaluator;
import de.mephisto.vpin.server.achievements.scoreserver.LiveNvram;
import de.mephisto.vpin.server.achievements.scoreserver.ScoreServerClient;
import de.mephisto.vpin.server.achievements.scoreserver.ScoreServerGame;
import de.mephisto.vpin.server.achievements.scoreserver.VpxPluginInstaller;
import de.mephisto.vpin.server.achievements.spike.SpikeCompletedGames;
import de.mephisto.vpin.restclient.achievements.VpxPluginStatus;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.alx.AlxService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.restclient.notifications.NotificationSettings;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.ActivePlayerChangeListener;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.server.players.PlayerLifecycleListener;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import net.nvrams.mapping.spike.SpikeGameReader;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.type.TypeReference;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Achievement tracking (port of the VPX Achievement Watcher): snapshots the audits of the .nv file when a table is
 * launched and evaluates the achievement rules for every tracked player when the table is exited.
 */
@Service
public class AchievementsService implements TableStatusChangeListener, PreferenceChangedListener, PlayerLifecycleListener,
    ActivePlayerChangeListener, VpxVersionChangeListener, InitializingBean {
  private static final Logger LOG = LoggerFactory.getLogger(AchievementsService.class);

  private static final long NV_FLUSH_TIMEOUT_MS = 10_000;
  private static final long ALX_CACHE_MS = 5 * 60 * 1000;
  private static final double BADGE_NOTIFICATION_SIZE = 750; // size of the notification image view
  private static final String UI_BUNDLE = "de/mephisto/vpin/ui/messages/messages";

  @Autowired
  private PreferencesService preferencesService;
  @Autowired
  private EmulatorService emulatorService;
  @Autowired
  private FrontendStatusService frontendStatusService;
  @Autowired
  private FrontendService frontendService;
  @Autowired
  private PlayerService playerService;
  @Autowired
  private ActivePlayerService activePlayerService;
  @Autowired
  private FolderLookupService folderLookupService;
  @Autowired
  private AlxService alxService;
  @Autowired
  private NotificationService notificationService;

  @Autowired
  private ApplicationEventPublisher eventPublisher;
  @Autowired
  private AchievementRuleStore ruleStore;
  @Autowired
  private AchievementStateStore stateStore;
  @Autowired
  private AchievementGameIndex gameIndex;
  @Autowired
  private AchievementRarityCache rarityCache;
  @Autowired
  private ManiaAccountNames maniaAccountNames;
  @Autowired
  private AchievementUnlockRepository unlockRepository;
  @Autowired
  private AchievementSessionRepository sessionRepository;
  @Autowired
  private AchievementPlayerStateRepository stateRepository;
  @Autowired
  private VpxPluginInstaller pluginInstaller;

  /** minimum time between two live checks of a game */
  private static final long LIVE_EVAL_MS = 2000;
  /** the live NVRAM is searched in the .nv file with the first snapshots only */
  private static final int MAX_ALIGN_ATTEMPTS = 20;
  /**
   * interval of the VPX plugin check: notices VPX updates and new plugin builds while the server is running (the
   * release list itself is only read from GitHub once an hour)
   */
  private static final long PLUGIN_CHECK_MINUTES = 15;
  /** VPX is still shutting down when the table exit is reported, the plugin check waits for it */
  private static final long PLUGIN_CHECK_AFTER_EXIT_SECONDS = 15;

  private volatile ScoreServerClient scoreServer = new ScoreServerClient(new ScoreServerListener());
  /** the table played with live tracking, null if none */
  private volatile LiveTable live;
  /** the last launched table if it can not be tracked live, see {@link VpxPluginStatus#untrackedTable} */
  private volatile String untrackedTable;
  private volatile String untrackedReason;

  private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> new Thread(r, "Achievements Evaluation"));
  private final ScheduledExecutorService pluginCheckScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread t = new Thread(r, "Achievements VPX Plugin Check");
    t.setDaemon(true);
    return t;
  });
  private final Map<Integer, ActiveSession> activeSessions = new ConcurrentHashMap<>();
  private final List<AchievementsChangeListener> listeners = new CopyOnWriteArrayList<>();
  private AchievementsSettings settings = new AchievementsSettings();

  private volatile long alxPlaytimeSec = -1;
  /** ids of the games played at least once, updated with the playtime */
  private volatile Set<Integer> alxPlayedGames = Collections.emptySet();
  private volatile long alxFetchedAt = 0;

  /**
   * Notified after achievements of players changed (used by the cloud sync).
   */
  public interface AchievementsChangeListener {
    void achievementsChanged(@NonNull Set<Long> playerIds);
  }

  /**
   * An .nv file and its audits at the table start or exit.
   */
  record NvFile(@NonNull File file, long modified, @NonNull NvramSnapshot audits) {
  }

  /**
   * @param otherNvFiles the other .nv files the game may write instead, e.g. the shared one of VPinMAME
   */
  record ActiveSession(int gameId, String rom, File nvFile, long nvModified, NvramSnapshot start, Instant startedAt,
                       SpikeGameReader.@Nullable Snapshot spikeStart, @Nullable Long spikePlayerId,
                       @NonNull List<NvFile> otherNvFiles) {
  }

  /**
   * Data of the score-server plugin for an evaluated game.
   *
   * @param playerCount  players of the pinball game(s), null if unknown
   * @param bestBall     best ball of player 1, null if unknown
   * @param playerScores player (1 based) -> final score, empty if unknown
   * @param liveTracked  the session is one pinball game reported by the plugin
   * @param liveUnlocks  playerId -> achievements unlocked during the game
   */
  public record GameExtras(@Nullable Integer playerCount, ScoreServerGame.@Nullable BestBall bestBall,
                           @NonNull Map<Integer, Long> playerScores, boolean liveTracked,
                           @NonNull Map<Long, List<AchievementUnlock>> liveUnlocks) {
    static GameExtras of(@NonNull ScoreServerGame game, @Nullable LiveRound round) {
      return new GameExtras(game.getPlayers(), game.getBestBall(1), game.getScores(), true,
          round != null ? round.liveUnlocks : Collections.emptyMap());
    }
  }

  /**
   * A table played while the score-server plugin is connected.
   */
  static class LiveTable {
    final Game game;
    final ActiveSession session;
    byte[] nvRaw;
    Integer offset;
    int alignAttempts;
    /** the plugin reports every pinball game (round_start), games are evaluated one by one */
    boolean roundsMode;
    /** a game of this table was evaluated, the .nv file read at the table start is no baseline anymore */
    boolean evaluated;
    LiveRound round;

    LiveTable(Game game, ActiveSession session) {
      this.game = game;
      this.session = session;
    }
  }

  /**
   * A running pinball game.
   */
  static class LiveRound {
    final ScoreServerGame game;
    /** audits of the first snapshot */
    NvramSnapshot start;
    long lastEval;
    final Map<Long, List<AchievementUnlock>> liveUnlocks = new HashMap<>();

    LiveRound(ScoreServerGame game) {
      this.game = game;
    }
  }

  public void addChangeListener(@NonNull AchievementsChangeListener listener) {
    listeners.add(listener);
  }

  @NonNull
  public AchievementsSettings getSettings() {
    return settings;
  }

  //------------------------------------------- TableStatusChangeListener ---------------------------------------------

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    try {
      Game game = event.getGame();
      // only one table is played at a time, the exit of the others was missed. They would block the plugin check
      if (activeSessions.keySet().removeIf(id -> id != game.getId())) {
        LOG.info("Achievements: the exit of the previous table was not reported, its session is not evaluated.");
      }
      live = null;
      if (!settings.isEnabled()) {
        return;
      }
      String rom = AchievementGameIndex.romOf(game);
      if (rom == null) {
        return;
      }
      if (getTrackedPlayers().isEmpty()) {
        LOG.info("Achievements: no player with \"Track achievements\" enabled, \"{}\" is not tracked. Create a player to use achievements.", game.getGameDisplayName());
        return;
      }
      if (!ruleStore.isSupported(rom)) {
        LOG.info("Achievements: no NVRAM map for ROM '{}', \"{}\" is not tracked.", rom, game.getGameDisplayName());
        return;
      }
      File nvFile = folderLookupService.getNvRamFile(game);
      var reader = ruleStore.getAuditReader(rom);
      SpikeGameReader.Snapshot spikeStart = null;
      Long spikePlayerId = null;
      NvramSnapshot start;
      if (reader.isSpikeRom(rom)) {
        List<Player> players = getCreditedPlayers(game);
        if (players.size() != 1) {
          return; // logged by getCreditedPlayers
        }
        if (nvFile == null || !nvFile.isFile()) {
          LOG.info("Achievements: no .nv file for '{}' yet, the first game of this ROM is not tracked.", rom);
          return;
        }
        spikePlayerId = players.get(0).getId();
        spikeStart = SpikeGameReader.read(Files.readAllBytes(nvFile.toPath()), rom);
        start = reader.readSpike(rom, spikeStart.audit(), spikeStart.audit().latestNumber());
      }
      else {
        start = ruleStore.read(rom, nvFile);
      }
      if (start.isEmpty()) {
        LOG.info("Achievements: no readable .nv file for '{}' yet, the first game of this ROM is not tracked.", rom);
        return;
      }
      ruleStore.ensureRomRules(rom);
      ActiveSession session = new ActiveSession(game.getId(), rom, nvFile, nvFile.lastModified(), start, Instant.now(), spikeStart, spikePlayerId,
          spikeStart == null ? readOtherNvFiles(game, rom, nvFile) : List.of());
      activeSessions.put(game.getId(), session);
      if (spikeStart == null && scoreServer.isRunning()) {
        live = new LiveTable(game, session);
      }
      LOG.info("Achievements: tracking \"{}\" ({}), {} audit fields{}", game.getGameDisplayName(), rom, start.audits().size(),
          spikeStart != null ? ", SPIKE-1 exit tracking" : scoreServer.isRunning() ? ", live tracking on" : "");
      checkLiveTracking(game);
    }
    catch (Exception e) {
      LOG.error("Achievements: failed to start session: {}", e.getMessage(), e);
    }
  }

  @NonNull
  private List<NvFile> readOtherNvFiles(@NonNull Game game, @NonNull String rom, @NonNull File nvFile) {
    List<NvFile> result = new ArrayList<>();
    for (File file : folderLookupService.getNvRamFiles(game)) {
      if (!file.equals(nvFile)) {
        result.add(new NvFile(file, file.lastModified(), ruleStore.read(rom, file)));
      }
    }
    return result;
  }

  /**
   * After the player of the game is known (ActivePlayerStatusListener), before all listeners that take their time.
   */
  @Override
  public int getPriority() {
    return 4000;
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    Game game = event.getGame();
    // VPX could have been updated, or a pending installation (VPX was running) can be done now
    pluginCheckScheduler.schedule(this::checkPlugins, PLUGIN_CHECK_AFTER_EXIT_SECONDS, TimeUnit.SECONDS);
    ActiveSession session = activeSessions.remove(game.getId());
    LiveTable table = live;
    boolean liveSession = table != null && table.session == session;
    if (liveSession) {
      live = null;
    }
    if (session == null) {
      return;
    }
    if (!event.isEmulatorStarted()) {
      LOG.info("Achievements: the emulator of \"{}\" was not started, nothing is evaluated.", game.getGameDisplayName());
      return;
    }
    Instant endedAt = Instant.now();
    // Capture the player at exit, not later when another table might already be running.
    List<Player> spikePlayers = session.spikeStart() != null ? getCreditedPlayers(game) : Collections.emptyList();
    executor.submit(() -> {
      try {
        if (session.spikeStart() != null) {
          if (spikePlayers.size() == 1 && Objects.equals(spikePlayers.get(0).getId(), session.spikePlayerId())) {
            finishSpikeSession(game, session, endedAt, spikePlayers);
          }
          else {
            LOG.info("Achievements: the player of {} changed or is not tracked, the SPIKE-1 session is not evaluated.", session.rom());
          }
          return;
        }
        if (liveSession) {
          finishLiveSession(game, session, table, endedAt);
        }
        else {
          finishSession(game, session, endedAt, null, null, null);
        }
      }
      catch (Exception e) {
        LOG.error("Achievements: evaluation failed for {}: {}", session.rom(), e.getMessage(), e);
      }
      finally {
        scoreServer.clearFinishedGames();
      }
    });
  }

  private void finishSpikeSession(Game game, ActiveSession session, Instant endedAt, List<Player> players) throws Exception {
    File file = session.nvFile();
    long deadline = System.currentTimeMillis() + NV_FLUSH_TIMEOUT_MS;
    while (file.lastModified() == session.nvModified() && System.currentTimeMillis() < deadline) {
      Thread.sleep(500);
    }
    if (file.lastModified() == session.nvModified()) {
      LOG.info("Achievements: {} was not saved since the table start, the SPIKE-1 session is not evaluated.", file.getName());
      return;
    }
    if (isNvFileInUse(file)) {
      return;
    }
    long modified = file.lastModified();
    byte[] data = Files.readAllBytes(file.toPath());
    if (file.lastModified() != modified) {
      LOG.info("Achievements: {} changed while it was read, the SPIKE-1 session is not evaluated.", file.getName());
      return;
    }
    if (isNvFileInUse(file)) {
      return;
    }
    var after = SpikeGameReader.read(data, session.rom());
    long tableSeconds = Math.max(0, endedAt.getEpochSecond() - session.startedAt().getEpochSecond());
    var games = SpikeCompletedGames.read(session.spikeStart(), after, tableSeconds);
    if (games.isEmpty()) {
      LOG.info("Achievements: no completed single-player game found in the SPIKE-1 session of {}.", session.rom());
    }
    var reader = ruleStore.getAuditReader(session.rom());
    for (var completed : games) {
      if (completed.seconds() < settings.getMinSessionSeconds()) {
        LOG.info("Achievements: SPIKE-1 game of {} lasted at least {}s, minimum is {}s, ignored.",
            session.rom(), completed.seconds(), settings.getMinSessionSeconds());
        continue;
      }
      var a = reader.readSpike(session.rom(), completed.start().snapshot(), completed.start().save().generation());
      var b = reader.readSpike(session.rom(), completed.end().snapshot(), completed.end().save().generation());
      // Missing fields must never be interpreted as a zero-valued baseline.
      if (a.isEmpty() || !a.audits().keySet().equals(b.audits().keySet())) {
        LOG.warn("Achievements: incomplete audits for a SPIKE-1 game of {}, ignored.", session.rom());
        continue;
      }
      GameExtras extras = new GameExtras(1, null, Map.of(1, completed.score()), false, Collections.emptyMap());
      evaluateGame(game, session.rom(), a, b, session.startedAt(), endedAt, completed.seconds(), extras, players, completed.score());
      LOG.info("Achievements: SPIKE-1 completed game on {}: score {}, duration at least {}s",
          session.rom(), completed.score(), completed.seconds());
    }
  }

  /**
   * @return true if the table was launched again, the .nv file does not belong to the finished session anymore
   */
  private boolean isNvFileInUse(@NonNull File nvFile) {
    boolean inUse = activeSessions.values().stream().anyMatch(other -> nvFile.equals(other.nvFile()));
    if (inUse) {
      LOG.info("Achievements: {} is in use by a new session, the previous SPIKE-1 session is not evaluated.", nvFile.getName());
    }
    return inUse;
  }

  /**
   * End of a table played with the score-server plugin. With the round protocol, the finished games were evaluated
   * already, only a game still running when the table was closed is evaluated. Otherwise the whole session is
   * evaluated like without the plugin, the plugin only tells the number of players.
   */
  private void finishLiveSession(Game game, ActiveSession session, LiveTable table, Instant endedAt) throws InterruptedException {
    if (table.roundsMode) {
      LiveRound round = table.round;
      table.round = null;
      if (round == null || round.start == null || !round.game.isPlayed()) {
        LOG.info("Achievements: the games of {} were evaluated one by one, no game was running at table exit.", session.rom());
        return;
      }
      LOG.info("Achievements: table {} closed during a game, evaluating it.", session.rom());
      finishSession(game, session, endedAt, table, round, GameExtras.of(round.game, round));
      return;
    }
    List<ScoreServerGame> games = scoreServer.getGamesSince(session.startedAt());
    GameExtras extras = null;
    if (!games.isEmpty()) {
      int players = games.stream().mapToInt(ScoreServerGame::getPlayers).max().orElse(1);
      ScoreServerGame last = games.get(games.size() - 1);
      extras = new GameExtras(players, games.size() == 1 ? last.getBestBall(1) : null,
          games.size() == 1 ? last.getScores() : Collections.emptyMap(), false, Collections.emptyMap());
    }
    finishSession(game, session, endedAt, null, null, extras);
  }

  /**
   * @param table the live data of the table, null if there is none or the whole session is evaluated
   * @param round the game that was running when the table was closed, null to evaluate the whole session
   */
  private void finishSession(Game game, ActiveSession session, Instant endedAt, @Nullable LiveTable table, @Nullable LiveRound round, @Nullable GameExtras extras)
      throws InterruptedException {
    Instant startedAt = round != null ? round.game.getStarted() : session.startedAt();
    long duration = Math.max(0, (endedAt.toEpochMilli() - startedAt.toEpochMilli()) / 1000);
    if (duration < settings.getMinSessionSeconds()) {
      LOG.info("Achievements: game of {} lasted {}s, minimum is {}s, ignored.", session.rom(), duration, settings.getMinSessionSeconds());
      return;
    }

    // VPinMAME writes the .nv file when the emulator exits, wait for it
    NvFile written = findWrittenNvFile(game, session);
    long waited = 0;
    while (written == null && waited < NV_FLUSH_TIMEOUT_MS) {
      Thread.sleep(500);
      waited += 500;
      written = findWrittenNvFile(game, session);
    }
    if (written == null) {
      // VPX crashed or was terminated
      if (table != null && round != null) {
        finishWithLastSnapshot(table, round, startedAt, endedAt, duration, extras);
        return;
      }
      LOG.info("Achievements: the .nv file of {} was not saved since the table start, the game is not evaluated.", session.rom());
      return;
    }
    NvramSnapshot end = ruleStore.read(session.rom(), written.file());
    if (end.isEmpty()) {
      LOG.warn("Achievements: could not read end audits for {}", session.rom());
      return;
    }
    NvramSnapshot start = round != null ? round.start : written.audits();
    if (start.isEmpty()) {
      LOG.info("Achievements: {} was created by this game, the first game of this ROM is not tracked.", written.file().getAbsolutePath());
      return;
    }
    evaluateGame(game, session.rom(), start, end, startedAt, endedAt, duration, extras);
  }

  /**
   * The game does not always write the .nv file that was read at the table start: VPX 10.8.1 with the PinMAME plugin writes
   * the one next to the table, and the NVOffset of a table swaps the files (core.vbs copies "rom vN.nv" to "rom.nv").
   *
   * @return the file written since the table start with its audits at the table start (empty if it did not exist), null
   * if none was written yet
   */
  @Nullable
  private NvFile findWrittenNvFile(@NonNull Game game, @NonNull ActiveSession session) {
    File nvFile = session.nvFile();
    if (nvFile.isFile() && nvFile.lastModified() != session.nvModified()) {
      return new NvFile(nvFile, session.nvModified(), session.start());
    }
    File current = folderLookupService.getNvRamFile(game);
    if (current != null && current.isFile() && !current.equals(nvFile)) {
      boolean offsetSwap = game.getNvOffset() != 0 && Objects.equals(current.getParentFile(), nvFile.getParentFile());
      if (offsetSwap) {
        // the copy keeps the modification date
        return current.lastModified() != session.nvModified() ? new NvFile(current, session.nvModified(), session.start()) : null;
      }
      if (session.otherNvFiles().stream().noneMatch(other -> other.file().equals(current))) {
        return new NvFile(current, 0, NvramSnapshot.empty());
      }
    }
    return session.otherNvFiles().stream()
        .filter(other -> other.file().isFile() && other.file().lastModified() != other.modified())
        .findFirst().orElse(null);
  }

  /**
   * The .nv file was not saved, but the plugin has reported the NVRAM until the end.
   */
  private void finishWithLastSnapshot(LiveTable table, LiveRound round, Instant startedAt, Instant endedAt, long duration, @Nullable GameExtras extras) {
    List<ScoreServerGame.Snapshot> snapshots = round.game.getSnapshots();
    NvramSnapshot end = snapshots.isEmpty() ? NvramSnapshot.empty() : decodeLive(table, snapshots.get(snapshots.size() - 1).data());
    if (end.isEmpty()) {
      LOG.info("Achievements: the .nv file of {} was not saved and there is no live NVRAM, the game is not evaluated.", table.session.rom());
      return;
    }
    LOG.info("Achievements: the .nv file of {} was not saved, the last live NVRAM is used.", table.session.rom());
    evaluateGame(table.game, table.session.rom(), round.start, end, startedAt, endedAt, duration, extras);
  }

  //------------------------------------------- Live tracking (score-server plugin) -----------------------------------

  private class ScoreServerListener implements ScoreServerClient.Listener {
    @Override
    public void roundStarted(@NonNull ScoreServerGame game) {
      LiveTable table = live; // the table may be exited or replaced until the event is processed
      executor.submit(() -> {
        if (table == null) {
          return;
        }
        if (table.round != null && table.round.game.isRunning()) {
          LOG.info("Achievements: the end of the previous game of {} was missed.", table.session.rom());
        }
        table.roundsMode = true;
        table.round = new LiveRound(game);
        if (game.isBootStart() && !table.evaluated) {
          // the live NVRAM is not initialized yet
          table.round.start = table.session.start();
        }
        LOG.info("Achievements: new game started on {}{}", table.session.rom(), game.isPlayed() ? "" : ", waiting for the first points");
      });
    }

    @Override
    public void snapshot(@NonNull ScoreServerGame game, ScoreServerGame.@NonNull Snapshot snapshot) {
      LiveTable table = live;
      executor.submit(() -> {
        try {
          onSnapshot(table, game, snapshot);
        }
        catch (Exception e) {
          LOG.error("Achievements: live evaluation failed: {}", e.getMessage(), e);
        }
      });
    }

    @Override
    public void roundEnded(@NonNull ScoreServerGame game) {
      LiveTable table = live;
      executor.submit(() -> {
        try {
          onRoundEnded(table, game);
        }
        catch (Exception e) {
          LOG.error("Achievements: evaluation of the game failed: {}", e.getMessage(), e);
        }
      });
    }
  }

  private void onSnapshot(@Nullable LiveTable table, ScoreServerGame game, ScoreServerGame.Snapshot snapshot) {
    LiveRound round = table != null ? table.round : null;
    if (round == null || round.game != game || !game.isPlayed()) {
      return;
    }
    NvramSnapshot audits = decodeLive(table, snapshot.data());
    if (audits.isEmpty()) {
      return;
    }
    if (round.start == null) {
      round.start = audits; // first snapshot of the game = baseline
      return;
    }
    // live achievements for single player games only: during ball 1 another player can still join
    if (snapshot.players() > 1 || snapshot.ball() < 2) {
      return;
    }
    long now = System.currentTimeMillis();
    if (now - round.lastEval < LIVE_EVAL_MS) {
      return;
    }
    round.lastEval = now;
    evaluateLive(table, round, audits, Math.max(0, (now - game.getStarted().toEpochMilli()) / 1000));
  }

  private void onRoundEnded(@Nullable LiveTable table, ScoreServerGame game) {
    LiveRound round = table != null ? table.round : null;
    if (round == null || round.game != game) {
      LOG.info("Achievements: end of a game without a tracked start, ignored.");
      return;
    }
    table.round = null;
    if (!game.isPlayed()) {
      LOG.info("Achievements: the game of {} was reported while the ROM was starting and nobody scored, ignored.", table.session.rom());
      return;
    }
    Instant ended = game.getEnded() != null ? game.getEnded() : Instant.now();
    long duration = Math.max(0, (ended.toEpochMilli() - game.getStarted().toEpochMilli()) / 1000);
    if (duration < settings.getMinSessionSeconds()) {
      LOG.info("Achievements: game of {} lasted {}s, minimum is {}s, ignored.", table.session.rom(), duration, settings.getMinSessionSeconds());
      return;
    }
    List<ScoreServerGame.Snapshot> snapshots = game.getSnapshots();
    if (snapshots.isEmpty()) {
      LOG.warn("Achievements: no live NVRAM for the game of {}, not evaluated.", table.session.rom());
      return;
    }
    NvramSnapshot end = decodeLive(table, snapshots.get(snapshots.size() - 1).data());
    if (round.start == null) {
      round.start = decodeLive(table, snapshots.get(0).data());
    }
    if (end.isEmpty() || round.start.isEmpty()) {
      LOG.warn("Achievements: could not decode the live NVRAM of {}, game not evaluated.", table.session.rom());
      return;
    }
    LOG.info("Achievements: game of {} finished ({}s, {} player(s))", table.session.rom(), duration, game.getPlayers());
    table.evaluated = true;
    evaluateGame(table.game, table.session.rom(), round.start, end, game.getStarted(), ended, duration, GameExtras.of(game, round));
  }

  /**
   * Decodes a live NVRAM snapshot with the map of the ROM: the snapshot is copied into the .nv file read at table start.
   */
  @NonNull
  private NvramSnapshot decodeLive(@NonNull LiveTable table, byte @NonNull [] data) {
    try {
      if (table.nvRaw == null) {
        File nvFile = table.session.nvFile();
        table.nvRaw = nvFile != null && nvFile.isFile() ? java.nio.file.Files.readAllBytes(nvFile.toPath()) : new byte[0];
      }
      if (table.nvRaw.length == 0) {
        return NvramSnapshot.empty();
      }
      if (table.offset == null) {
        if (table.alignAttempts >= MAX_ALIGN_ATTEMPTS) {
          return NvramSnapshot.empty();
        }
        table.alignAttempts++;
        table.offset = LiveNvram.align(table.nvRaw, data);
        if (table.offset == null) {
          if (table.alignAttempts == MAX_ALIGN_ATTEMPTS) {
            LOG.warn("Achievements: the live NVRAM of {} was not found in the .nv file, no live tracking.", table.session.rom());
          }
          return NvramSnapshot.empty();
        }
      }
      return ruleStore.read(table.session.rom(), LiveNvram.merge(table.nvRaw, table.offset, data));
    }
    catch (Exception e) {
      LOG.warn("Achievements: failed to decode the live NVRAM: {}", e.getMessage());
      return NvramSnapshot.empty();
    }
  }

  /**
   * Checks the achievements of the running game and stores the reached ones right away. Tallies are not updated,
   * that happens when the game is evaluated at its end.
   */
  private synchronized void evaluateLive(@NonNull LiveTable table, @NonNull LiveRound round, @NonNull NvramSnapshot audits, long durationSec) {
    String rom = table.session.rom();
    List<PlayerNotice> notices = new ArrayList<>();
    for (Player player : getCreditedPlayers(table.game)) {
      long playerId = player.getId();
      List<AchievementUnlock> unlocks = unlockRepository.findByPlayerId(playerId);
      AchievementPlayerState state = stateStore.getState(playerId);
      if (!isWritable(player, state)) {
        continue;
      }
      PlayerProgress progress = stateStore.toProgress(state, unlocks);
      RuleEvaluator.Result result = RuleEvaluator.evaluate(input(rom, round.start, audits, durationSec, false), progress);
      if (result.awards.isEmpty()) {
        continue;
      }
      List<AchievementUnlock> created = new ArrayList<>();
      for (RuleEvaluator.Award award : result.awards) {
        created.add(newUnlock(playerId, award, rom, table.game, Instant.now(), null));
      }
      unlockRepository.saveAll(created);
      round.liveUnlocks.computeIfAbsent(playerId, p -> new ArrayList<>()).addAll(created);
      LOG.info("Achievements: {} ({}) unlocked {} achievement(s) on {} during the game", player.getName(), player.getInitials(), created.size(), rom);
      notices.add(new PlayerNotice(player, created, Collections.emptyList(), null));
    }
    notifyPlayers(table.game, notices, true);
  }

  private RuleEvaluator.Input input(String rom, NvramSnapshot start, NvramSnapshot end, long durationSec, boolean multiplayer) {
    RuleEvaluator.Input in = new RuleEvaluator.Input();
    in.rom = rom;
    in.startAudits = start.audits();
    in.endAudits = end.audits();
    in.durationSec = durationSec;
    in.multiplayer = multiplayer;
    in.globalRules = ruleStore.getGlobalRules();
    in.romRules = ruleStore.ensureRomRules(rom);
    in.manufacturerOfRom = gameIndex::manufacturerOfRom;
    in.installedRoms = gameIndex::installedRoms;
    return in;
  }

  /**
   * A player whose stored progress cannot be read is not evaluated: storing the game would reset the progress.
   */
  private boolean isWritable(@NonNull Player player, @NonNull AchievementPlayerState state) {
    try {
      stateStore.checkWritable(state);
      return true;
    }
    catch (AchievementStateStore.CorruptStateException e) {
      LOG.error("Achievements: game not evaluated for {}: {}", player.getName(), e.getMessage());
      return false;
    }
  }

  private static AchievementUnlock newUnlock(long playerId, RuleEvaluator.Award award, String rom, @Nullable Game game,
                                             Instant unlockedAt, @Nullable Long sessionId) {
    AchievementUnlock u = new AchievementUnlock();
    u.setPlayerId(playerId);
    u.setTitle(award.title());
    u.setAchKey(AchievementKeys.key(award.title()));
    u.setScope(award.scope());
    u.setRom("rom".equals(award.scope()) ? rom : null);
    u.setGameId(game != null ? game.getId() : null);
    if (game != null && "rom".equals(award.scope())) {
      u.setVpsTableId(game.getExtTableId());
      u.setVpsVersionId(game.getExtTableVersionId());
    }
    u.setUnlockedAt(unlockedAt);
    u.setSessionId(sessionId);
    u.setSource(AchievementUnlock.SOURCE_STUDIO);
    return u;
  }

  /**
   * @return the state of the VPX plugins, including whether the plugin is connected right now
   */
  @NonNull
  public VpxPluginStatus getLiveTrackingStatus() {
    VpxPluginStatus status = pluginInstaller.getStatus();
    status.connected = scoreServer.isConnected();
    status.installed = pluginInstaller.isInstalled();
    status.untrackedTable = untrackedTable;
    status.untrackedReason = untrackedReason;
    return status;
  }

  /**
   * Live tracking needs the plugins in the VPX installation of the table and the PinMAME plugin instead of VPinMAME. The
   * other tables are evaluated at the table exit, like without live tracking.
   */
  private void checkLiveTracking(@NonNull Game game) {
    if (!isLiveTrackingActive()) {
      return;
    }
    String reason = null;
    if (!pluginInstaller.isInstalledFor(game.getEmulator())) {
      reason = VpxPluginStatus.UNTRACKED_OTHER_VPX;
    }
    else if (!folderLookupService.isPinMamePluginUsed(game)) {
      reason = VpxPluginStatus.UNTRACKED_VPINMAME;
    }
    untrackedReason = reason;
    untrackedTable = reason != null ? game.getGameDisplayName() : null;
    if (reason != null) {
      LOG.info("Achievements: no live tracking for \"{}\" ({}), the game is evaluated at the table exit.", game.getGameDisplayName(), reason);
    }
  }

  /**
   * Removes the VPX plugins and restores the official PinMAME plugin. The client switches the live tracking off
   * before, otherwise the plugins would be installed again on the next start.
   */
  @NonNull
  public VpxPluginStatus uninstallPlugins() {
    pluginInstaller.uninstall(true);
    return getLiveTrackingStatus();
  }

  /**
   * Installs or repairs the VPX plugins (live tracking must be enabled).
   */
  @NonNull
  public VpxPluginStatus installPlugins() {
    if (!settings.isLiveTrackingEnabled()) {
      return getLiveTrackingStatus();
    }
    pluginInstaller.ensure(true, true);
    return getLiveTrackingStatus();
  }

  /**
   * Connects the score-server client to another address, without the plugin installation. For tests only.
   */
  void startScoreServerClient(java.net.@NonNull URI uri) {
    scoreServer.stop();
    scoreServer = new ScoreServerClient(uri, new ScoreServerListener());
    scoreServer.start();
  }

  boolean isScoreServerConnected() {
    return scoreServer.isConnected();
  }

  void stopScoreServerClient() {
    scoreServer.stop();
    live = null;
  }

  /**
   * Waits until the queued evaluations are done. For tests only.
   */
  void awaitEvaluations() throws Exception {
    executor.submit(() -> {
    }).get(30, java.util.concurrent.TimeUnit.SECONDS);
  }

  /**
   * @param wasEnabled the live tracking was on before
   * @param reenable   the user switched the live tracking on, plugins disabled in VPX are enabled again
   */
  private void applyLiveTracking(boolean wasEnabled, boolean reenable) {
    if (isLiveTrackingActive()) {
      scoreServer.start();
      executor.submit(() -> pluginInstaller.ensure(true, reenable));
    }
    else {
      scoreServer.stop();
      live = null;
      if (wasEnabled) {
        executor.submit(() -> pluginInstaller.uninstall(false));
      }
    }
  }

  private boolean isLiveTrackingActive() {
    return settings.isEnabled() && settings.isLiveTrackingEnabled() && OSUtil.isWindows();
  }

  /**
   * A VPX update (component updater) can make the installed score-server plugin incompatible: checked right away,
   * a table started after the update would crash VPX otherwise.
   */
  @Override
  public void vpxVersionChanged(@NonNull GameEmulator emulator, @Nullable String oldVersion) {
    checkPlugins();
  }

  /**
   * Periodic and after-table-exit check of the VPX plugins: installs a new plugin build, notices a VPX update that
   * replaced the PinMAME plugin, retries an installation postponed because VPX was running. Skipped while a table
   * is played, nothing could be copied anyway.
   */
  private void checkPlugins() {
    try {
      if (activeSessions.isEmpty() && !VpxPluginInstaller.isVpxRunning()) {
        // also with the live tracking off: the plugin files may still be installed
        executor.submit(() -> pluginInstaller.removeIncompatible());
        if (isLiveTrackingActive()) {
          executor.submit(() -> pluginInstaller.ensure());
        }
      }
    }
    catch (Exception e) {
      LOG.warn("Achievements: VPX plugin check failed: {}", e.getMessage());
    }
  }

  //------------------------------------------- Evaluation ------------------------------------------------------------

  /**
   * Evaluates a finished game for the active player. Public for tests and manual re-evaluation.
   */
  public List<Long> evaluateGame(@Nullable Game game, @NonNull String rom, @NonNull NvramSnapshot start, @NonNull NvramSnapshot end,
                                 @NonNull Instant startedAt, @NonNull Instant endedAt, long durationSec) {
    return evaluateGame(game, rom, start, end, startedAt, endedAt, durationSec, null);
  }

  /**
   * Evaluates a finished game for the active player, that is the player who is active when the game ends.
   *
   * @param extras data of the score-server plugin, null without the plugin
   */
  public synchronized List<Long> evaluateGame(@Nullable Game game, @NonNull String rom, @NonNull NvramSnapshot start, @NonNull NvramSnapshot end,
                                              @NonNull Instant startedAt, @NonNull Instant endedAt, long durationSec, @Nullable GameExtras extras) {
    return evaluateGame(game, rom, start, end, startedAt, endedAt, durationSec, extras, getCreditedPlayers(game), null);
  }

  private synchronized List<Long> evaluateGame(@Nullable Game game, @NonNull String rom, @NonNull NvramSnapshot start,
                                               @NonNull NvramSnapshot end, @NonNull Instant startedAt, @NonNull Instant endedAt,
                                               long durationSec, @Nullable GameExtras extras, List<Player> players, @Nullable Long confirmedScore) {
    if (players.isEmpty()) {
      return Collections.emptyList();
    }
    Integer playerCount = extras != null && extras.playerCount() != null ? extras.playerCount() : end.playerCount();
    boolean multiplayer = playerCount != null && playerCount > 1;

    AchievementSession session = new AchievementSession();
    session.setGameId(game != null ? game.getId() : -1);
    session.setRom(rom);
    session.setStartedAt(startedAt);
    session.setEndedAt(endedAt);
    session.setDurationSec(durationSec);
    session.setPlayerCount(playerCount);
    session.setStartAudits(AchievementStateStore.write(start.audits()));
    session.setEndAudits(AchievementStateStore.write(end.audits()));
    if (extras != null) {
      session.setLiveTracked(extras.liveTracked());
      if (extras.bestBall() != null) {
        session.setBestBall(extras.bestBall().points());
        session.setBestBallNo(extras.bestBall().ball());
      }
      if (!extras.playerScores().isEmpty()) {
        session.setPlayerScores(AchievementStateStore.write(extras.playerScores()));
      }
    }
    session = sessionRepository.saveAndFlush(session);

    Map<String, Integer> playerUnlocks = new LinkedHashMap<>();
    Set<Long> changed = new HashSet<>();
    Map<String, Long> sessionDeltas = Collections.emptyMap();
    List<PlayerNotice> notices = new ArrayList<>();

    for (Player player : players) {
      long playerId = player.getId();
      AchievementPlayerState state = stateStore.getState(playerId);
      if (!isWritable(player, state)) {
        continue;
      }
      List<AchievementUnlock> unlocks = unlockRepository.findByPlayerId(playerId);

      // achievements unlocked during the game: evaluated again (tallies), but not stored twice
      List<AchievementUnlock> liveUnlocks = extras != null ? extras.liveUnlocks().getOrDefault(playerId, Collections.emptyList()) : Collections.emptyList();
      Set<String> liveTitles = new HashSet<>();
      Set<Long> liveIds = new HashSet<>();
      for (AchievementUnlock u : liveUnlocks) {
        liveTitles.add(u.getTitle());
        liveIds.add(u.getId());
      }
      List<AchievementUnlock> before = unlocks.stream().filter(u -> !liveIds.contains(u.getId())).toList();
      PlayerProgress progress = stateStore.toProgress(state, before);
      int levelBefore = LevelCalculator.compute(uniqueTitles(before)).level;

      RuleEvaluator.Input input = input(rom, start, end, durationSec, multiplayer);
      input.finalScore = confirmedScore;
      RuleEvaluator.Result result = RuleEvaluator.evaluate(input, progress);
      sessionDeltas = result.sessionDeltas;

      List<AchievementUnlock> created = new ArrayList<>();
      for (RuleEvaluator.Award award : result.awards) {
        if (!liveTitles.contains(award.title())) {
          created.add(newUnlock(playerId, award, rom, game, endedAt, session.getId()));
        }
      }
      unlockRepository.saveAll(created);
      for (AchievementUnlock u : unlocks) {
        if (liveIds.contains(u.getId())) {
          u.setSessionId(session.getId());
          unlockRepository.save(u);
        }
      }

      // like the Watcher: a retriggered achievement backfills a missing VPS id
      if (game != null && game.getExtTableId() != null && !result.retriggered.isEmpty()) {
        Set<String> retriggered = new HashSet<>(result.retriggered);
        for (AchievementUnlock u : unlocks) {
          if (retriggered.contains(u.getTitle()) && "rom".equals(u.getScope()) && u.getVpsTableId() == null) {
            u.setVpsTableId(game.getExtTableId());
            u.setVpsVersionId(game.getExtTableVersionId());
            u.setSyncedAt(null);
            unlockRepository.save(u);
          }
        }
      }

      stateStore.applyProgress(state, progress);
      if (!multiplayer) {
        stateStore.updateFieldBest(state, rom, result.sessionDeltas);
      }

      List<AchievementUnlock> all = new ArrayList<>(unlocks);
      all.addAll(created);
      List<BadgeInfo> newBadges = updateBadges(state, all);
      state.setSummaryDirty(true);
      stateStore.save(state);

      playerUnlocks.put(String.valueOf(playerId), created.size() + liveIds.size());
      changed.add(playerId);
      LOG.info("Achievements: {} ({}) unlocked {} achievement(s) on {}{}{}", player.getName(), player.getInitials(), created.size(), rom,
          liveIds.isEmpty() ? "" : " (+" + liveIds.size() + " during the game)", multiplayer ? " (multiplayer game)" : "");

      int levelAfter = LevelCalculator.compute(uniqueTitles(all)).level;
      notices.add(new PlayerNotice(player, created, newBadges, levelAfter > levelBefore ? LevelCalculator.compute(uniqueTitles(all)) : null));
    }
    // games reported by the plugin usually end while the table is still open
    notifyPlayers(game, notices, extras != null && extras.liveTracked());

    session.setDeltas(AchievementStateStore.write(sessionDeltas));
    session.setPlayerUnlocks(AchievementStateStore.write(playerUnlocks));
    sessionRepository.saveAndFlush(session);

    for (AchievementsChangeListener listener : listeners) {
      try {
        listener.achievementsChanged(changed);
      }
      catch (Exception e) {
        LOG.error("Achievements change listener failed: {}", e.getMessage(), e);
      }
    }
    return new ArrayList<>(changed);
  }

  //------------------------------------------- Badges ----------------------------------------------------------------

  /**
   * Evaluates the badges and stores newly earned ones.
   *
   * @return the newly earned badges
   */
  @NonNull
  public List<BadgeInfo> updateBadges(@NonNull AchievementPlayerState state, @NonNull List<AchievementUnlock> unlocks) {
    Set<String> earned = stateStore.getBadges(state);
    List<BadgeInfo> badges = BadgeEvaluator.evaluate(computeBadgeStats(state, unlocks), earned, state.getSelectedBadge());
    List<BadgeInfo> newOnes = new ArrayList<>();
    for (BadgeInfo b : badges) {
      if (b.earned && !earned.contains(b.id)) {
        earned.add(b.id);
        newOnes.add(b);
      }
    }
    if (!newOnes.isEmpty()) {
      stateStore.setBadges(state, earned);
    }
    return newOnes;
  }

  @NonNull
  public BadgeStats computeBadgeStats(@NonNull AchievementPlayerState state, @NonNull List<AchievementUnlock> unlocks) {
    BadgeStats s = new BadgeStats();
    s.totalAchievements = uniqueTitles(unlocks);
    LevelInfo level = LevelCalculator.compute(s.totalAchievements);
    s.level = level.level;
    s.prestige = level.prestige;
    s.fullyMaxed = level.fullyMaxed;
    s.romsPlayed = new HashSet<>(stateStore.getRomsPlayed(state));
    for (String rom : s.romsPlayed) {
      String mfr = gameIndex.manufacturerOfRom(rom);
      if (mfr != null) {
        s.manufacturerRoms.computeIfAbsent(mfr, m -> new HashSet<>()).add(rom);
      }
    }
    s.totalPlaytimeSec = getAlxPlaytimeSec();
    s.spike1TablesPlayed = countSpike1TablesPlayed();
    s.cloudUploadDone = state.isCloudUploadDone();
    s.maniaNameMatch = maniaAccountNames.matches(playerService.getBuildInPlayer(state.getPlayerId()));

    String playerKey = String.valueOf(state.getPlayerId());
    for (AchievementSession session : sessionRepository.findAll()) {
      Map<String, Integer> pu = AchievementStateStore.read(session.getPlayerUnlocks(), new tools.jackson.core.type.TypeReference<Map<String, Integer>>() {
      });
      if (pu == null || !pu.containsKey(playerKey)) {
        continue;
      }
      int count = pu.get(playerKey);
      s.maxSessionSec = Math.max(s.maxSessionSec, session.getDurationSec());
      s.maxSessionUnlocks = Math.max(s.maxSessionUnlocks, count);
      // achievements are evaluated at the end of a game: a game of at most 5 minutes counts for Speed Demon
      if (session.getDurationSec() <= 300) {
        s.maxUnlocksIn5Min = Math.max(s.maxUnlocksIn5Min, count);
      }
      int hour = ZonedDateTime.ofInstant(session.getStartedAt(), ZoneId.systemDefault()).getHour();
      if (hour < 5) {
        s.nightOwl = true;
      }
    }

    for (AchievementUnlock u : unlocks) {
      if (u.getRom() == null) {
        continue;
      }
      AchievementRarityCache.Rarity rarity = rarityCache.get(u.getRom());
      if (rarity == null) {
        continue;
      }
      RarityTier tier = rarity.tierOf(u.getAchKey());
      if (tier == RarityTier.Legendary) s.hasLegendary = true;
      else if (tier == RarityTier.Epic) s.hasEpic = true;
      else if (tier == RarityTier.Rare) s.hasRare = true;
    }
    return s;
  }

  /**
   * Spike 1 tables have no ROM and therefore no tracked sessions: the play counts of the frontend are used.
   */
  private int countSpike1TablesPlayed() {
    getAlxPlaytimeSec(); // refreshes the played games
    Map<Integer, String> vpsTables = gameIndex.get().vpsTableByGameId;
    Set<String> played = new HashSet<>();
    for (Integer gameId : alxPlayedGames) {
      String vpsTableId = vpsTables.get(gameId);
      if (vpsTableId != null && Spike1Tables.VPS_TABLE_IDS.contains(vpsTableId)) {
        played.add(vpsTableId);
      }
    }
    return played.size();
  }

  public long getAlxPlaytimeSec() {
    if (alxPlaytimeSec >= 0 && System.currentTimeMillis() - alxFetchedAt < ALX_CACHE_MS) {
      return alxPlaytimeSec;
    }
    long total = 0;
    Set<Integer> played = new HashSet<>();
    try {
      AlxSummary summary = alxService.getAlxSummary();
      if (summary != null) {
        for (TableAlxEntry entry : summary.getEntries()) {
          total += entry.getTimePlayedSecs();
          if (entry.getNumberOfPlays() > 0) {
            played.add(entry.getGameId());
          }
        }
      }
    }
    catch (Exception e) {
      LOG.warn("Achievements: failed to read the frontend playtime: {}", e.getMessage());
    }
    alxPlayedGames = played;
    alxPlaytimeSec = total;
    alxFetchedAt = System.currentTimeMillis();
    return total;
  }

  //------------------------------------------- Notifications ---------------------------------------------------------

  /**
   * What a player reached in one evaluation, collected for {@link #notifyPlayers(Game, List, boolean)}.
   */
  record PlayerNotice(Player player, List<AchievementUnlock> created, List<BadgeInfo> newBadges, @Nullable LevelInfo levelUp) {
    boolean isEmpty() {
      return created.isEmpty() && newBadges.isEmpty() && levelUp == null;
    }
  }

  /**
   * Shows the notifications of one evaluation. Every game is credited to all tracked players, so the notices are
   * combined: one notification for the unlocks, one per new badge and one for the level-ups, each naming all
   * players it applies to.
   */
  private void publishServerEvents(@Nullable Game game, @NonNull List<PlayerNotice> notices) {
    if (notices.stream().anyMatch(n -> !n.created().isEmpty())) {
      eventPublisher.publishEvent(new ServerEvent(ServerEventType.ACHIEVEMENT_UNLOCKED, game));
    }
    if (notices.stream().anyMatch(n -> !n.newBadges().isEmpty())) {
      eventPublisher.publishEvent(new ServerEvent(ServerEventType.BADGE_EARNED, game));
    }
    if (notices.stream().anyMatch(n -> n.levelUp() != null)) {
      eventPublisher.publishEvent(new ServerEvent(ServerEventType.LEVEL_UP, game));
    }
  }

  /**
   * @param duringGame true to show the notifications on top of the running table (live tracking), otherwise they are kept
   *                   back until the table was exited
   */
  void notifyPlayers(@Nullable Game game, @NonNull List<PlayerNotice> notices, boolean duringGame) {
    try {
      List<PlayerNotice> relevant = notices.stream().filter(n -> !n.isEmpty()).toList();
      publishServerEvents(game, relevant);
      if (relevant.isEmpty() || !notificationService.isEnabled(NotificationSettings::isAchievementsNotification)) {
        return;
      }
      // shown on the cabinet, so always in the local UI language
      Locale locale = ServerMessages.resolveLocalLocale();
      File wheel = game != null ? frontendService.getNotificationIcon(game) : null;
      String gameName = game != null ? game.getGameDisplayName() : "";

      // unlocks: the players are usually credited with the same achievements
      List<String> unlockers = new ArrayList<>();
      Map<String, AchievementUnlock> unlocked = new LinkedHashMap<>();
      for (PlayerNotice notice : relevant) {
        if (!notice.created().isEmpty()) {
          unlockers.add(displayName(notice.player()));
          for (AchievementUnlock u : notice.created()) {
            unlocked.putIfAbsent(u.getTitle().strip(), u);
          }
        }
      }
      if (!unlocked.isEmpty()) {
        String who = String.join(", ", unlockers);
        AchievementUnlock firstUnlock = unlocked.values().iterator().next();
        String first = AchievementKeys.displayTitle(firstUnlock.getTitle(), firstUnlock.getRom());
        String text = unlocked.size() == 1 ? first : ServerMessages.get("achievements.notification.more", locale, first, unlocked.size() - 1);
        String title = unlocked.size() == 1
            ? ServerMessages.get("achievements.notification.unlocked_one", locale, who)
            : ServerMessages.get("achievements.notification.unlocked_many", locale, who, unlocked.size());
        showNotification(NotificationFactory.createNotification(wheel, gameName, "🏆 " + title, text), duringGame);
      }

      // badges: one notification per badge, naming everybody who earned it
      Map<String, BadgeInfo> badges = new LinkedHashMap<>();
      Map<String, List<String>> badgeOwners = new LinkedHashMap<>();
      for (PlayerNotice notice : relevant) {
        for (BadgeInfo badge : notice.newBadges()) {
          badges.putIfAbsent(badge.id, badge);
          badgeOwners.computeIfAbsent(badge.id, id -> new ArrayList<>()).add(displayName(notice.player()));
        }
      }
      for (BadgeInfo badge : badges.values()) {
        String who = String.join(", ", badgeOwners.get(badge.id));
        Notification n = NotificationFactory.createNotification(null, gameName,
            "🏅 " + ServerMessages.get("achievements.notification.badge", locale, who), badgeName(badge, locale));
        String category = badge.category;
        n.setGraphic(() -> BadgeMedal.create(category, true, BADGE_NOTIFICATION_SIZE));
        showNotification(n, duringGame);
      }

      // level-ups: one notification for all players
      List<String> levelers = new ArrayList<>();
      List<String> levels = new ArrayList<>();
      for (PlayerNotice notice : relevant) {
        if (notice.levelUp() != null) {
          levelers.add(displayName(notice.player()));
          levels.add(ServerMessages.get("achievements.notification.level", locale, notice.levelUp().level, notice.levelUp().name));
        }
      }
      if (levelers.size() > 1) {
        for (int i = 0; i < levels.size(); i++) {
          levels.set(i, levelers.get(i) + ": " + levels.get(i));
        }
      }
      if (!levelers.isEmpty()) {
        Notification n = NotificationFactory.createNotification(wheel, gameName,
            "⭐ " + ServerMessages.get("achievements.notification.level_up", locale, String.join(", ", levelers)),
            String.join(" · ", levels));
        showNotification(n, duringGame);
      }
    }
    catch (Exception e) {
      LOG.warn("Achievements: failed to show notification: {}", e.getMessage());
    }
  }

  private void showNotification(@NonNull Notification notification, boolean duringGame) {
    if (duringGame) {
      notificationService.showNotificationNow(notification);
    }
    else {
      notificationService.showNotification(notification);
    }
  }

  private static String displayName(@NonNull Player player) {
    return player.getName() != null ? player.getName() : player.getInitials();
  }

  /**
   * Localized badge name from the UI bundle (the badge names are translated there), falls back to the English name.
   */
  private static String badgeName(BadgeInfo badge, Locale locale) {
    try {
      ResourceBundle bundle = ResourceBundle.getBundle(UI_BUNDLE, locale, ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
      return bundle.getString("achievements.badge." + badge.id + ".name");
    }
    catch (MissingResourceException e) {
      return badge.name;
    }
  }

  //------------------------------------------- Helpers ---------------------------------------------------------------

  /**
   * The players a game is credited to: the player who was active when it ended (the active one while it is running), if
   * achievements are tracked for this player.
   */
  @NonNull
  List<Player> getCreditedPlayers(@Nullable Game game) {
    Player active = game != null ? activePlayerService.getPlayerOfGame(game.getId()) : activePlayerService.getActivePlayer();
    if (active == null || active.getId() == null) {
      return Collections.emptyList();
    }
    if (!active.isAchievementsEnabled()) {
      LOG.info("Achievements: the player {} does not track achievements, nothing is recorded.", active.getName());
      return Collections.emptyList();
    }
    return List.of(active);
  }

  /**
   * A switch of the active player during a game applies to this game: the achievements already unlocked live are
   * moved to the new active player (dropped if that player has them already or does not track achievements).
   */
  @Override
  public void activePlayerChanged(@Nullable Player previous, @NonNull Player active, boolean showNotification) {
    // Without live game boundaries, a player switch makes SPIKE session attribution ambiguous.
    activeSessions.values().removeIf(session -> {
      boolean switched = session.spikeStart() != null && !Objects.equals(session.spikePlayerId(), active.getId());
      if (switched) {
        LOG.info("Achievements: the player was switched during the SPIKE-1 session of {}, it is not evaluated.", session.rom());
      }
      return switched;
    });
    LiveTable table = live;
    if (table == null || !activePlayerService.isGameRunning(table.game.getId())) {
      // a game that has ended keeps its player, although it may not be evaluated yet
      return;
    }
    executor.submit(() -> {
      try {
        moveLiveUnlocks(active);
      }
      catch (Exception e) {
        LOG.error("Achievements: failed to move the live unlocks to {}: {}", active.getName(), e.getMessage(), e);
      }
    });
  }

  private synchronized void moveLiveUnlocks(@NonNull Player active) {
    LiveTable table = live;
    LiveRound round = table != null ? table.round : null;
    if (round == null || round.liveUnlocks.isEmpty() || active.getId() == null) {
      return;
    }
    long activeId = active.getId();
    Set<Long> changed = new HashSet<>();
    List<AchievementUnlock> moved = new ArrayList<>();
    Set<String> owned = new HashSet<>();
    for (AchievementUnlock u : unlockRepository.findByPlayerId(activeId)) {
      owned.add(u.getTitle().strip());
    }
    for (Iterator<Map.Entry<Long, List<AchievementUnlock>>> it = round.liveUnlocks.entrySet().iterator(); it.hasNext(); ) {
      Map.Entry<Long, List<AchievementUnlock>> entry = it.next();
      if (entry.getKey() == activeId) {
        continue;
      }
      it.remove();
      changed.add(entry.getKey());
      for (AchievementUnlock u : entry.getValue()) {
        if (!active.isAchievementsEnabled() || !owned.add(u.getTitle().strip())) {
          unlockRepository.delete(u);
          continue;
        }
        u.setPlayerId(activeId);
        u.setSyncedAt(null);
        moved.add(unlockRepository.save(u));
      }
      AchievementPlayerState state = stateStore.getState(entry.getKey());
      state.setSummaryDirty(true);
      stateStore.save(state);
    }
    if (changed.isEmpty()) {
      return;
    }
    if (!moved.isEmpty()) {
      round.liveUnlocks.computeIfAbsent(activeId, p -> new ArrayList<>()).addAll(moved);
      changed.add(activeId);
    }
    LOG.info("Achievements: active player switched during the game, {} live unlock(s) moved to {}", moved.size(), active.getName());
    for (AchievementsChangeListener listener : listeners) {
      try {
        listener.achievementsChanged(changed);
      }
      catch (Exception e) {
        LOG.error("Achievements change listener failed: {}", e.getMessage(), e);
      }
    }
  }

  /**
   * The players that may be credited (achievements enabled), used for the cloud sync and restore.
   */
  @NonNull
  public List<Player> getTrackedPlayers() {
    List<Player> result = new ArrayList<>();
    for (Player p : playerService.getBuildInPlayers()) {
      if (p.isAchievementsEnabled() && p.getId() != null) {
        result.add(p);
      }
    }
    return result;
  }

  public static int uniqueTitles(@NonNull List<AchievementUnlock> unlocks) {
    Set<String> titles = new HashSet<>();
    for (AchievementUnlock u : unlocks) {
      titles.add(u.getTitle().strip());
    }
    return titles.size();
  }

  public boolean selectBadge(long playerId, @Nullable String badgeId) {
    AchievementPlayerState state = stateStore.getState(playerId);
    if (badgeId != null && badgeId.isEmpty()) {
      badgeId = null;
    }
    if (badgeId != null) {
      // the UI shows the live evaluation, the stored set is only updated after a game: store badges earned since
      updateBadges(state, unlockRepository.findByPlayerId(playerId));
      if (!stateStore.getBadges(state).contains(badgeId)) {
        LOG.warn("Achievements: player {} has not earned the badge \"{}\"", playerId, badgeId);
        return false;
      }
    }
    state.setSelectedBadge(badgeId);
    state.setSummaryDirty(true);
    stateStore.save(state);
    for (AchievementsChangeListener listener : listeners) {
      listener.achievementsChanged(Set.of(playerId));
    }
    return true;
  }

  /**
   * Deletes all achievement data of a player (when the player is deleted).
   */
  public synchronized void deletePlayerData(long playerId) {
    unlockRepository.deleteAll(unlockRepository.findByPlayerId(playerId));
    // sessions are shared by all players of a game, SQLite reuses the id of a deleted player for the next one
    String key = String.valueOf(playerId);
    for (AchievementSession session : sessionRepository.findAll()) {
      Map<String, Integer> playerUnlocks = AchievementStateStore.read(session.getPlayerUnlocks(), new TypeReference<LinkedHashMap<String, Integer>>() {
      });
      if (playerUnlocks == null || !playerUnlocks.containsKey(key)) {
        continue;
      }
      playerUnlocks.remove(key);
      if (playerUnlocks.isEmpty()) {
        sessionRepository.delete(session);
      }
      else {
        session.setPlayerUnlocks(AchievementStateStore.write(playerUnlocks));
        sessionRepository.save(session);
      }
    }
    if (stateRepository.existsById(playerId)) {
      stateRepository.deleteById(playerId);
    }
    LOG.info("Achievements: deleted the data of player {}", playerId);
  }

  @Override
  public void playerCreated(@NonNull Player player) {
  }

  @Override
  public void playerUpdated(@NonNull Player player) {
  }

  @Override
  public void playerDeleted(@NonNull Player player) {
    if (player.getId() != null) {
      deletePlayerData(player.getId());
    }
  }

  public Map<String, Object> getStatus() {
    Map<String, Object> status = new HashMap<>();
    status.put("enabled", settings.isEnabled());
    status.put("activeSessions", activeSessions.size());
    return status;
  }

  //------------------------------------------- Lifecycle -------------------------------------------------------------

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (PreferenceNames.ACHIEVEMENTS_SETTINGS.equals(propertyName)) {
      boolean wasEnabled = settings.isEnabled() && settings.isLiveTrackingEnabled();
      loadSettings();
      boolean enabled = settings.isEnabled() && settings.isLiveTrackingEnabled();
      if (enabled != wasEnabled) {
        applyLiveTracking(wasEnabled, true);
      }
    }
  }

  private void loadSettings() {
    try {
      AchievementsSettings s = preferencesService.getJsonPreference(PreferenceNames.ACHIEVEMENTS_SETTINGS, AchievementsSettings.class);
      settings = s != null ? s : new AchievementsSettings();
    }
    catch (Exception e) {
      LOG.warn("Failed to read achievement settings: {}", e.getMessage());
      settings = new AchievementsSettings();
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    loadSettings();
    preferencesService.addChangeListener(this);
    frontendStatusService.addTableStatusChangeListener(this);
    playerService.addPlayerLifecycleListener(this);
    activePlayerService.addActivePlayerChangeListener(this);
    emulatorService.addVpxVersionChangeListener(this);
    // before the live tracking installs anything: a plugin of an older VPX version crashes an updated VPX
    executor.submit(() -> pluginInstaller.removeIncompatible());
    applyLiveTracking(false, false);
    pluginCheckScheduler.scheduleWithFixedDelay(this::checkPlugins, PLUGIN_CHECK_MINUTES, PLUGIN_CHECK_MINUTES, TimeUnit.MINUTES);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
