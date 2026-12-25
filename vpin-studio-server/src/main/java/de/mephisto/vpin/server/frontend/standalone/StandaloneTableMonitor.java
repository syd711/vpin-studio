package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.VPXCommandLineService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import de.mephisto.vpin.server.vpx.VpxTableLog;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * There is no frontend in Standalone mode that reports the start and the end of a table. This service detects tables that
 * have not been launched by the Studio but by the frontend or the editor of VPX, so that their scores are scanned and
 * submitted (competitions, VPin Mania, iScored) like the ones of all other tables.
 * <p>
 * The table is read from the log of VPX, nothing is detected if the log is disabled ({@code [Editor] EnableLog=0}). The table
 * is exited when VPX logs that its player is closed or has returned to the frontend, when VPX is closed or the next table is
 * loaded.
 */
@Service
public class StandaloneTableMonitor {
  private final static Logger LOG = LoggerFactory.getLogger(StandaloneTableMonitor.class);

  private static final int POLL_INTERVAL_SECONDS = 5;
  /** the window of the player may be re-created */
  private static final int REQUIRED_MISSES = 2;
  /** the number of polls without a running VPX after which the log files are resolved again */
  private static final int LOG_FILES_INTERVAL = 60;
  /** time for VPX to show its window after it has been started by the Studio */
  private static final long STUDIO_LAUNCH_WINDOW_MS = 60_000;

  private final FrontendStatusService frontendStatusService;
  private final GameService gameService;
  private final EmulatorService emulatorService;
  private final VpxSettingsService vpxSettingsService;
  private final VPXCommandLineService vpxCommandLineService;

  //non-final and package-private so that tests can replace it
  BooleanSupplier vpxRunningCheck = SystemService::isVPXRunning;

  private final Map<File, VpxTableLog> logs = new LinkedHashMap<>();
  private String currentTable;
  private boolean ignored;
  private int misses;
  /** the frontend of VPX is only reported on the start of VPX, not when a table returns to it */
  private boolean started;
  private volatile Runnable frontendListener;

  public StandaloneTableMonitor(@NonNull FrontendStatusService frontendStatusService, @NonNull GameService gameService,
                                @NonNull EmulatorService emulatorService, @NonNull VpxSettingsService vpxSettingsService,
                                @NonNull VPXCommandLineService vpxCommandLineService) {
    this.frontendStatusService = frontendStatusService;
    this.gameService = gameService;
    this.emulatorService = emulatorService;
    this.vpxSettingsService = vpxSettingsService;
    this.vpxCommandLineService = vpxCommandLineService;
  }

  /**
   * @param listener called when VPX has been started with its own frontend
   */
  public void setFrontendListener(@Nullable Runnable listener) {
    this.frontendListener = listener;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void start() {
    if (!Features.IS_STANDALONE) {
      return;
    }
    // a table that is running already can't be assigned, the log may belong to an older session
    ignored = vpxRunningCheck.getAsBoolean();
    updateLogFiles();
    ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
      Thread thread = new Thread(r, "Standalone Table Monitor");
      thread.setDaemon(true);
      return thread;
    });
    scheduler.scheduleWithFixedDelay(this::check, POLL_INTERVAL_SECONDS, POLL_INTERVAL_SECONDS, TimeUnit.SECONDS);
    LOG.info("Monitoring tables that are started outside of the Studio.");
  }

  void check() {
    try {
      if (!vpxRunningCheck.getAsBoolean()) {
        misses++;
        if (misses >= REQUIRED_MISSES) {
          ignored = false;
          started = false;
          exitCurrentTable();
          if (misses % LOG_FILES_INTERVAL == REQUIRED_MISSES) {
            // emulators may have been added
            updateLogFiles();
          }
          logs.values().forEach(VpxTableLog::reset);
        }
        return;
      }
      misses = 0;

      if (frontendStatusService.isStudioLaunchActive() || vpxCommandLineService.isLaunchedByStudio(currentTable == null ? STUDIO_LAUNCH_WINDOW_MS : 0)) {
        // has its own monitoring or is no actual play, e.g. the camera mode
        ignored = true;
        exitCurrentTable();
      }
      if (ignored) {
        return;
      }

      String table = readTable();
      if (table != null) {
        started = true;
      }
      else if (!started && logs.values().stream().anyMatch(VpxTableLog::isFrontendShown)) {
        started = true;
        if (frontendListener != null) {
          frontendListener.run();
        }
      }
      if (table != null && table.equals(currentTable)) {
        return;
      }
      exitCurrentTable();
      if (table == null) {
        return;
      }
      currentTable = table;
      Game game = findGame(new File(table));
      if (game == null) {
        LOG.info("VPX has loaded \"{}\", which is not known.", table);
        return;
      }
      frontendStatusService.notifyExternalLaunch(game);
    }
    catch (Exception e) {
      //an exception would cancel the scheduled task silently
      LOG.error("Monitoring of tables started outside of the Studio failed: {}", e.getMessage(), e);
    }
  }

  private void exitCurrentTable() {
    if (currentTable != null) {
      currentTable = null;
      frontendStatusService.notifyExternalExit();
    }
  }

  private void updateLogFiles() {
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      for (File file : vpxSettingsService.getLogFiles(emulator)) {
        logs.computeIfAbsent(file, VpxTableLog::new);
      }
    }
  }

  @Nullable
  private String readTable() {
    for (VpxTableLog log : logs.values()) {
      String table = log.readTable();
      if (table != null) {
        return table;
      }
    }
    return null;
  }

  @Nullable
  private Game findGame(@NonNull File file) {
    List<Game> games = gameService.getKnownGames(-1);
    for (Game game : games) {
      if (game.getGameFile() != null && game.getGameFile().getAbsoluteFile().equals(file.getAbsoluteFile())) {
        return game;
      }
    }
    if (!file.isAbsolute()) {
      List<Game> matches = games.stream().filter(game -> game.getGameFile() != null && game.getGameFile().getName().equalsIgnoreCase(file.getName())).toList();
      return matches.size() == 1 ? matches.getFirst() : null;
    }
    return null;
  }
}
