package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.games.TableStatusChangedOrigin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VPinMameOptionsChangeDetectorTest {

  @Mock
  private VPinMameService vPinMameService;

  @Mock
  private GameCachingService gameCachingService;

  @InjectMocks
  private VPinMameOptionsChangeDetector detector;

  private static Game vpxGame(String rom) {
    Game game = mock(Game.class);
    lenient().when(game.isVpxGame()).thenReturn(true);
    lenient().when(game.getRom()).thenReturn(rom);
    lenient().when(game.getEmulatorId()).thenReturn(1);
    return game;
  }

  private static TableStatusChangedEvent event(Game game) {
    return new TableStatusChangedEvent() {
      @Override
      public Game getGame() {
        return game;
      }

      @Override
      public TableStatusChangedOrigin getOrigin() {
        return TableStatusChangedOrigin.ORIGIN_POPPER;
      }

      @Override
      public long getEventAgeMs() {
        return 0;
      }
    };
  }

  private static Map<String, Object> soundMode(int mode) {
    Map<String, Object> values = new HashMap<>();
    values.put("sound_mode", mode);
    values.put("sound", 1);
    return values;
  }

  @Test
  void changedSoundMode_invalidatesRom() {
    Game game = vpxGame("tz_94ch");
    when(vPinMameService.getRegistryValues("tz_94ch")).thenReturn(soundMode(0), soundMode(1));

    detector.tableLaunched(event(game));
    detector.tableExited(event(game));

    verify(gameCachingService).invalidateByRom(1, "tz_94ch");
  }

  @Test
  void unchangedOptions_doNotInvalidate() {
    Game game = vpxGame("tz_94ch");
    when(vPinMameService.getRegistryValues("tz_94ch")).thenReturn(soundMode(1), soundMode(1));

    detector.tableLaunched(event(game));
    detector.tableExited(event(game));

    verifyNoInteractions(gameCachingService);
  }

  @Test
  void keyCreatedDuringPlay_invalidatesRom() {
    Game game = vpxGame("tz_94ch");
    when(vPinMameService.getRegistryValues("tz_94ch")).thenReturn(Map.of(), soundMode(1));

    detector.tableLaunched(event(game));
    detector.tableExited(event(game));

    verify(gameCachingService).invalidateByRom(1, "tz_94ch");
  }

  @Test
  void exitWithoutLaunch_invalidatesRom() {
    Game game = vpxGame("tz_94ch");
    when(vPinMameService.getRegistryValues("tz_94ch")).thenReturn(soundMode(1));

    detector.tableExited(event(game));

    verify(gameCachingService).invalidateByRom(1, "tz_94ch");
  }

  @Test
  void gameWithoutRom_isIgnored() {
    Game game = vpxGame("");

    detector.tableLaunched(event(game));
    detector.tableExited(event(game));

    verifyNoInteractions(vPinMameService, gameCachingService);
  }

  @Test
  void isEqual_comparesBinaryValuesByContent() {
    assertTrue(VPinMameOptionsChangeDetector.isEqual(Map.of("a", new byte[]{1, 2}), Map.of("a", new byte[]{1, 2})));
    assertFalse(VPinMameOptionsChangeDetector.isEqual(Map.of("a", new byte[]{1, 2}), Map.of("a", new byte[]{1, 3})));
    assertFalse(VPinMameOptionsChangeDetector.isEqual(Map.of("a", 1), Map.of("b", 1)));
  }
}
