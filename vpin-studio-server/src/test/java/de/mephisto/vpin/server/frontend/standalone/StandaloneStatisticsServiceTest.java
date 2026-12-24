package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.server.VPinStudioServer;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.standalone.StandaloneConnector.InfoCounters;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class StandaloneStatisticsServiceTest {
  private static final Instant START = Instant.parse("2026-12-24T12:00:00Z");

  private final StandaloneConnector connector = mock(StandaloneConnector.class);
  private final FrontendStatusService frontendStatusService = mock(FrontendStatusService.class);
  private final GameStatusService gameStatusService = mock(GameStatusService.class);
  private final GameStatus status = mock(GameStatus.class);
  private final StandaloneStatisticsService service = new StandaloneStatisticsService(connector, frontendStatusService, gameStatusService);

  private boolean standalone;

  @BeforeEach
  void setUp() {
    standalone = VPinStudioServer.Features.IS_STANDALONE;
    VPinStudioServer.Features.IS_STANDALONE = true;
    when(gameStatusService.finishPause()).thenReturn(status);
    service.clock = () -> START;
  }

  @AfterEach
  void tearDown() {
    VPinStudioServer.Features.IS_STANDALONE = standalone;
  }

  private static Game game(int id) {
    Game game = new Game();
    game.setId(id);
    return game;
  }

  private static TableStatusChangedEvent event(int id, boolean emulatorStarted) {
    TableStatusChangedEvent event = mock(TableStatusChangedEvent.class);
    when(event.getGame()).thenReturn(game(id));
    when(event.isEmulatorStarted()).thenReturn(emulatorStarted);
    return event;
  }

  private void play(InfoCounters before, InfoCounters after, boolean emulatorStarted) {
    when(connector.getInfoCounters(1)).thenReturn(before, after);
    service.tableLaunching(game(1));
    service.tableLaunched(event(1, true));
    service.clock = () -> START.plusSeconds(600);
    service.tableExited(event(1, emulatorStarted));
  }

  @Test
  void countsPlay_withoutPauses() {
    when(status.getPauseDurationMs()).thenReturn(60_000L);
    play(new InfoCounters(0, 0), new InfoCounters(0, 0), true);
    verify(connector).addPlay(1, 1, 540, START);
  }

  @Test
  void playCountedByVpx_isNotCountedTwice() {
    play(new InfoCounters(3, 100), new InfoCounters(4, 700), true);
    verify(connector, never()).addPlay(anyInt(), anyInt(), anyInt(), any());
  }

  @Test
  void killedVpx_onlyMissesThePlaytime() {
    play(new InfoCounters(3, 100), new InfoCounters(4, 100), true);
    verify(connector).addPlay(1, 0, 600, START);
  }

  @Test
  void emulatorNeverStarted_isNoPlay() {
    play(new InfoCounters(0, 0), new InfoCounters(0, 0), false);
    verify(connector, never()).addPlay(anyInt(), anyInt(), anyInt(), any());
  }

  @Test
  void runningTableReplacedByNextOne_isCounted() {
    when(connector.getInfoCounters(anyInt())).thenReturn(new InfoCounters(0, 0));
    when(frontendStatusService.isStudioLaunchDetected()).thenReturn(true);
    service.tableLaunching(game(1));
    service.tableLaunched(event(1, true));
    service.clock = () -> START.plusSeconds(30);
    service.tableLaunching(game(2));
    verify(connector).addPlay(1, 1, 30, START);
  }

  @Test
  void otherFrontends_areIgnored() {
    VPinStudioServer.Features.IS_STANDALONE = false;
    play(new InfoCounters(0, 0), new InfoCounters(0, 0), true);
    verify(connector, never()).addPlay(anyInt(), anyInt(), anyInt(), any());
  }
}
