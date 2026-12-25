package de.mephisto.vpin.commons.fx.pausemenu;

import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.utils.VpxPlayerWindow;
import de.mephisto.vpin.commons.utils.WindowsKeyboard;
import de.mephisto.vpin.restclient.preferences.PauseMenuSettings;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.vpx.VpxPauseKey;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.awt.event.KeyEvent;
import java.util.HashSet;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

/**
 * Pauses the running game with the pause key of its emulator as long as the pause menu or the overlay covers it. VPX does
 * not pause anymore when it loses the focus (10.9 build 7447 and newer), so it would run on behind them without the key.
 * The key is a toggle, so it is only pressed if the state of the game requires it.
 */
public class GamePause {
  private final static Logger LOG = LoggerFactory.getLogger(GamePause.class);

  private static final long KEY_PRESS_MS = 100;
  private static final long DEFAULT_RESUME_DELAY_MS = 1000;

  private static final GamePause INSTANCE = new GamePause(
      gameId -> ServerFX.client.getVpxService().getPauseKey(gameId),
      () -> ServerFX.client.getGameStatusService().getStatus().getGameId(),
      GamePause::pressPauseKey);

  interface KeyPresser {
    /**
     * @return false if the key has not been pressed
     */
    boolean press(@NonNull VpxPauseKey key) throws Exception;
  }

  private final IntFunction<VpxPauseKey> pauseKey;
  private final IntSupplier activeGameId;
  private final KeyPresser keyPresser;

  /** the windows that cover the game, it is resumed when the last one is closed */
  private final Set<Object> owners = new HashSet<>();
  /** the game the pause key has been pressed for, -1 if there is none */
  private int pausedGameId = -1;

  GamePause(@NonNull IntFunction<VpxPauseKey> pauseKey, @NonNull IntSupplier activeGameId, @NonNull KeyPresser keyPresser) {
    this.pauseKey = pauseKey;
    this.activeGameId = activeGameId;
    this.keyPresser = keyPresser;
  }

  @NonNull
  public static GamePause getInstance() {
    return INSTANCE;
  }

  public static long getResumeDelay(@NonNull PauseMenuSettings settings) {
    return settings.getUnpauseDelay() > 0 ? settings.getUnpauseDelay() : DEFAULT_RESUME_DELAY_MS;
  }

  /**
   * Must be called before the window that covers the game is shown, because the emulator needs the focus.
   *
   * @param owner identifies this pause, a new object for every window that is shown
   */
  public synchronized void pause(@NonNull Object owner, int gameId) {
    owners.add(owner);
    try {
      VpxPauseKey key = pauseKey.apply(gameId);
      boolean paused = key.getPaused() != null ? key.getPaused() : pausedGameId == gameId;
      if (paused) {
        LOG.info("Skipped pause key, the game is already paused.");
      }
      else {
        pausedGameId = keyPresser.press(key) ? gameId : -1;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to pause the game: {}", e.getMessage(), e);
    }
  }

  /**
   * Resumes the game after the delay, unless it is covered (again) by then. Blocks for the time of the delay. Games that
   * have already been paused before are not resumed.
   */
  public void resume(@NonNull Object owner, long delayMs) {
    synchronized (this) {
      if (!owners.remove(owner)) {
        return;
      }
    }
    try {
      Thread.sleep(delayMs);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    resumeIfUncovered();
  }

  private synchronized void resumeIfUncovered() {
    if (pausedGameId == -1 || !owners.isEmpty()) {
      return;
    }
    try {
      if (activeGameId.getAsInt() != pausedGameId) {
        LOG.info("Skipped pause key, the paused game is not running anymore.");
        pausedGameId = -1;
        return;
      }
      VpxPauseKey key = pauseKey.apply(pausedGameId);
      if (Boolean.FALSE.equals(key.getPaused())) {
        LOG.info("Skipped pause key, the game is already running.");
        pausedGameId = -1;
      }
      else if (keyPresser.press(key)) {
        pausedGameId = -1;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to resume the game: {}", e.getMessage(), e);
    }
  }

  private static boolean pressPauseKey(@NonNull VpxPauseKey key) throws Exception {
    if (key.getScanCodes().isEmpty()) {
      LOG.warn("The pause key can not be pressed, VPX has no keyboard key for \"Pause\".");
      return false;
    }
    if (!OSUtil.isWindows()) {
      Robot robot = new Robot();
      robot.keyPress(KeyEvent.VK_P);
      Thread.sleep(KEY_PRESS_MS);
      robot.keyRelease(KeyEvent.VK_P);
      LOG.info("Sent pause key 'P'");
      return true;
    }
    //other emulators are not detected here, they have the focus already
    if (VpxPlayerWindow.isOpen() && !VpxPlayerWindow.activate()) {
      LOG.warn("The pause key has not been pressed, the VPX window could not be activated.");
      return false;
    }
    WindowsKeyboard.press(key.getScanCodes(), KEY_PRESS_MS);
    LOG.info("Sent pause key, scan code(s) {}", key.getScanCodes());
    return true;
  }
}
