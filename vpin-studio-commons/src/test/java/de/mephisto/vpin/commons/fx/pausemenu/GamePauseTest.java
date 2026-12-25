package de.mephisto.vpin.commons.fx.pausemenu;

import de.mephisto.vpin.restclient.vpx.VpxPauseKey;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * No key is pressed, the game is simulated.
 */
class GamePauseTest {
  private boolean paused;
  private boolean stateKnown = true;
  private boolean keyWorks = true;
  private int activeGame = 1;
  private int presses;

  private final GamePause pause = new GamePause(gameId -> {
    VpxPauseKey key = new VpxPauseKey();
    key.setPaused(stateKnown ? paused : null);
    return key;
  }, () -> activeGame, key -> {
    if (keyWorks) {
      paused = !paused;
      presses++;
    }
    return keyWorks;
  });

  @Test
  void pausesAndResumes() {
    pause.pause("menu", 1);
    assertTrue(paused);
    pause.resume("menu", 0);
    assertFalse(paused);
    pause.resume("menu", 0);
    assertEquals(2, presses);
  }

  @Test
  void overlayAboveThePauseMenu() {
    for (boolean known : new boolean[]{true, false}) {
      stateKnown = known;
      pause.pause("menu", 1);
      pause.pause("overlay", 1);
      assertTrue(paused);
      pause.resume("overlay", 0);
      assertTrue(paused, "the menu is still open");
      pause.resume("menu", 0);
      assertFalse(paused);
    }
  }

  @Test
  void reopenedBeforeTheGameIsResumed() throws Exception {
    pause.pause("first", 1);
    Thread resume = new Thread(() -> pause.resume("first", 300));
    resume.start();
    Thread.sleep(100);
    pause.pause("second", 1);
    resume.join();
    assertTrue(paused);
    pause.resume("second", 0);
    assertFalse(paused);
  }

  @Test
  void gamePausedByThePlayerStaysPaused() {
    paused = true;
    pause.pause("menu", 1);
    pause.resume("menu", 0);
    assertTrue(paused);
    assertEquals(0, presses);
  }

  @Test
  void gameIsNotRunningAnymore() {
    pause.pause("menu", 1);
    activeGame = -1;
    pause.resume("menu", 0);
    assertEquals(1, presses);
    // the next game is paused again
    activeGame = 1;
    paused = false;
    stateKnown = false;
    pause.pause("menu", 1);
    assertTrue(paused);
  }

  @Test
  void keyWasNotPressed() {
    keyWorks = false;
    stateKnown = false;
    pause.pause("menu", 1);
    keyWorks = true;
    pause.resume("menu", 0);
    assertFalse(paused);
    assertEquals(0, presses);
  }

  @Test
  void resumedByTheEmulator() {
    pause.pause("menu", 1);
    paused = false;
    pause.resume("menu", 0);
    assertFalse(paused);
    assertEquals(1, presses);
  }
}
