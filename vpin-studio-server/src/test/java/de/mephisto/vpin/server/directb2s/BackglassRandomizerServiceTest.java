package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BackglassRandomizerServiceTest {
  private static final int GAME_ID = 5;

  @Mock
  private de.mephisto.vpin.server.frontend.FrontendStatusService frontendStatusService;
  @Mock(answer = org.mockito.Answers.RETURNS_DEEP_STUBS)
  private GameStatusService gameStatusService;
  @Mock
  private GameService gameService;
  @Mock
  private GameCachingService gameCachingService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @Mock
  private BackglassService backglassService;
  @InjectMocks
  private BackglassRandomizerService service;

  private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
  private final Game game = mock(Game.class);

  @BeforeEach
  void setUp() {
    service.scheduler = scheduler;
    when(game.getId()).thenReturn(GAME_ID);
    when(game.getEmulatorId()).thenReturn(1);
    when(game.isBackglassRandomized()).thenReturn(true);
    when(gameService.getGame(GAME_ID)).thenReturn(game);
    when(gameStatusService.getStatus().getGameId()).thenReturn(-1);
  }

  private void versions(String... versions) {
    DirectB2S b2s = new DirectB2S();
    for (String version : versions) {
      b2s.addVersion(version);
    }
    when(backglassService.getDirectB2SAndVersions(game)).thenReturn(b2s);
  }

  @Test
  void neverSelectsTheActiveVersion() {
    versions("T (1).directb2s", "T (2).directb2s", "T.directb2s");
    Set<String> selected = new HashSet<>();
    when(backglassService.setAsDefault(anyInt(), anyString())).thenAnswer(i -> {
      selected.add(i.getArgument(1));
      return null;
    });
    for (int i = 0; i < 100; i++) {
      service.randomize(GAME_ID, 1);
    }
    assertThat(selected).containsExactlyInAnyOrder("T (1).directb2s", "T (2).directb2s");
  }

  @Test
  void notifiesAboutTheChange() {
    versions("T.directb2s", "T (1).directb2s");
    service.randomize(GAME_ID, 1);
    verify(gameCachingService).invalidate(GAME_ID);
    verify(gameLifecycleService).notifyGameAssetsChanged(GAME_ID, AssetType.DIRECTB2S, "T.directb2s");
  }

  @Test
  void ignoresDisabledOption() {
    versions("T.directb2s", "T (1).directb2s");
    when(game.isBackglassRandomized()).thenReturn(false);
    assertUnchanged();
  }

  @Test
  void ignoresDeactivatedBackglass() {
    versions("T (1).directb2s", "T (2).directb2s");
    assertUnchanged();
  }

  @Test
  void ignoresSingleVersion() {
    versions("T.directb2s");
    assertUnchanged();
  }

  @Test
  void ignoresTableLaunchedAgain() {
    versions("T.directb2s", "T (1).directb2s");
    when(gameStatusService.getStatus().getGameId()).thenReturn(GAME_ID);
    assertUnchanged();
  }

  @Test
  void retriesLockedFileAndGivesUp() {
    versions("T.directb2s", "T (1).directb2s");
    when(backglassService.setAsDefault(anyInt(), anyString())).thenThrow(new RuntimeException("in use"));

    service.randomize(GAME_ID, BackglassRandomizerService.MAX_ATTEMPTS);
    verify(scheduler, never()).schedule(any(Runnable.class), anyLong(), any());

    service.randomize(GAME_ID, 1);
    verify(scheduler).schedule(any(Runnable.class), anyLong(), any());
    verify(gameCachingService, never()).invalidate(anyInt());
  }

  @Test
  void onlyScheduledIfTheEmulatorWasStarted() {
    TableStatusChangedEvent event = mock(TableStatusChangedEvent.class, RETURNS_DEEP_STUBS);
    when(event.isEmulatorStarted()).thenReturn(false);
    service.tableExited(event);
    verify(scheduler, never()).schedule(any(Runnable.class), anyLong(), any());

    when(event.isEmulatorStarted()).thenReturn(true);
    service.tableExited(event);
    verify(scheduler).schedule(any(Runnable.class), anyLong(), any());
  }

  private void assertUnchanged() {
    service.randomize(GAME_ID, 1);
    verify(backglassService, never()).setAsDefault(anyInt(), anyString());
  }
}
