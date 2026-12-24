package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.games.EmulatorCrash;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.server.alx.AlxService;
import de.mephisto.vpin.server.frontend.FrontendStatusChangeListener;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class GameStatusService implements TableStatusChangeListener, FrontendStatusChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(GameStatusService.class);

  private final GameStatus status = new GameStatus();

  // true when VPXMonitor detect a VPX window and cannot recognize the Game 
  private boolean forceActive;

  public boolean isActive() {
    return status.isActive() || forceActive;
  }

  public void setForceActive(boolean active) {
    this.forceActive = active;
  }

  @Autowired
  private AlxService alxService;


  public GameStatus getStatus() {
    return status;
  }

  /**
   * Stores the crash of the emulator launched from the Studio, null clears it on a new launch.
   */
  public void setCrash(EmulatorCrash crash) {
    status.setCrash(crash);
  }

  public GameStatus startPause() {
    getStatus().startPause();
    return getStatus();
  }

  public GameStatus finishPause() {
    getStatus().finishPause();
    return getStatus();
  }

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    status.setStarted(OffsetDateTime.now());
    status.setGameId(event.getGame().getId());
    LOG.info("GameStatusService saved \"{}\" as active game.", event.getGame().getGameDisplayName());
  }

  public void setActiveStatus(int gameId) {
    status.setGameId(gameId);
    status.setStarted(OffsetDateTime.now());
    LOG.info("GameStatusService saved gameId \"{}\" as active game.", gameId);
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    resetStatus();
  }

  @Override
  public void frontendLaunched() {
    status.setGameId(-1);
  }

  @Override
  public void frontendExited() {
    resetStatus();
  }

  @Override
  public void frontendRestarted() {
    resetStatus();
  }

  public void init(FrontendStatusService frontendStatusService) {
    frontendStatusService.addTableStatusChangeListener(this);
    frontendStatusService.addFrontendStatusChangeListener(this);
  }

  public void resetStatus() {
    status.finishPause();
    // in Standalone mode, the pauses are already considered, see StandaloneStatisticsService
    if (status.getGameId() != -1 && !Features.IS_STANDALONE) {
      long pauseDurationMs = getStatus().getPauseDurationMs();
      alxService.substractPlayTimeForGame(status.getGameId(), pauseDurationMs);
    }
    status.setGameId(-1);
    SLOG.info("Resetted active game status");
  }

}
