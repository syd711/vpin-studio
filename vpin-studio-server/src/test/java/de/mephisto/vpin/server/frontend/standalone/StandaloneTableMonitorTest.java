package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.server.VPinStudioServer;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.vpx.VPXCommandLineService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

class StandaloneTableMonitorTest {
  @TempDir
  File folder;

  private final FrontendStatusService frontendStatusService = mock(FrontendStatusService.class);
  private final GameService gameService = mock(GameService.class);
  private final EmulatorService emulatorService = mock(EmulatorService.class);
  private final VpxSettingsService vpxSettingsService = mock(VpxSettingsService.class);
  private final VPXCommandLineService vpxCommandLineService = mock(VPXCommandLineService.class);
  private final AtomicBoolean running = new AtomicBoolean();
  private final StandaloneTableMonitor monitor = new StandaloneTableMonitor(frontendStatusService, gameService, emulatorService,
      vpxSettingsService, vpxCommandLineService);

  private boolean standalone;
  private Game first;
  private Game second;

  @BeforeEach
  void setUp() {
    standalone = VPinStudioServer.Features.IS_STANDALONE;
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));
    when(vpxSettingsService.getLogFiles(emulator)).thenReturn(List.of(new File(folder, "vpinball.log")));
    first = game("First.vpx");
    second = game("Second.vpx");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(first, second));
    monitor.vpxRunningCheck = running::get;
    // resolves the log files
    monitor.check();
    monitor.check();
  }

  @AfterEach
  void tearDown() {
    VPinStudioServer.Features.IS_STANDALONE = standalone;
  }

  private Game game(String name) {
    Game game = mock(Game.class);
    when(game.getGameFile()).thenReturn(new File(folder, name));
    return game;
  }

  private void log(String line) throws IOException {
    Files.writeString(new File(folder, "vpinball.log").toPath(), "2026-12-25 10:00:00.000 INFO  [Main] [x@1] " + line + "\n",
        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
  }

  private void load(String name) throws IOException {
    log("LoadGameFromFilename " + new File(folder, name).getAbsolutePath());
  }

  @Test
  void firesLaunchAndExit() throws IOException {
    log("Starting VPX - v10.9.0");
    load("First.vpx");
    running.set(true);
    monitor.check();
    monitor.check();
    verify(frontendStatusService, times(1)).notifyExternalLaunch(first);

    running.set(false);
    monitor.check();
    verify(frontendStatusService, never()).notifyExternalExit();
    monitor.check();
    monitor.check();
    verify(frontendStatusService, times(1)).notifyExternalExit();
  }

  @Test
  void reportsTheStartOfTheFrontendOnce() throws IOException {
    java.util.concurrent.atomic.AtomicInteger starts = new java.util.concurrent.atomic.AtomicInteger();
    monitor.setFrontendListener(starts::incrementAndGet);
    log("Starting VPX - v10.9.0");
    running.set(true);
    monitor.check();
    org.junit.jupiter.api.Assertions.assertEquals(0, starts.get());
    log("Creating main window");
    monitor.check();
    monitor.check();
    org.junit.jupiter.api.Assertions.assertEquals(1, starts.get());

    // a table returns to the frontend
    load("First.vpx");
    log("Table switch converted to in-place transition");
    monitor.check();
    log("Table switch converted to in-place transition");
    monitor.check();
    org.junit.jupiter.api.Assertions.assertEquals(1, starts.get());
  }

  @Test
  void nextTableOfTheFrontend_exitsThePreviousOne() throws IOException {
    log("Starting VPX - v10.9.0");
    running.set(true);
    monitor.check();
    verify(frontendStatusService, never()).notifyExternalLaunch(any());

    load("First.vpx");
    monitor.check();
    load("Second.vpx");
    monitor.check();

    var order = inOrder(frontendStatusService);
    order.verify(frontendStatusService).notifyExternalLaunch(first);
    order.verify(frontendStatusService).notifyExternalExit();
    order.verify(frontendStatusService).notifyExternalLaunch(second);
  }

  @Test
  void launchesOfTheStudioAreIgnored() throws IOException {
    when(vpxCommandLineService.isLaunchedByStudio(anyLong())).thenReturn(true);
    log("Starting VPX - v10.9.0");
    load("First.vpx");
    running.set(true);
    monitor.check();
    when(vpxCommandLineService.isLaunchedByStudio(anyLong())).thenReturn(false);
    monitor.check();
    verify(frontendStatusService, never()).notifyExternalLaunch(any());
  }

  @Test
  void closedPlayer_firesTheExitWhileVpxIsRunning() throws IOException {
    log("Starting VPX - v10.9.0");
    load("First.vpx");
    running.set(true);
    monitor.check();
    log("Player closed.");
    monitor.check();
    monitor.check();
    verify(frontendStatusService, times(1)).notifyExternalExit();
    verify(frontendStatusService, times(1)).notifyExternalLaunch(first);
  }
}
