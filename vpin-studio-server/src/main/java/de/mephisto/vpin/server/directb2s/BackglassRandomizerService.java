package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Activates another random backglass version after a game, for tables with {@link Game#isBackglassRandomized()}.
 * This is done on the table exit and not on the launch, because not all frontends wait for the launch event and tables
 * started outside of the Studio are only detected when the backglass has been loaded already.
 */
@Service
public class BackglassRandomizerService implements TableStatusChangeListener, InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassRandomizerService.class);

  /** the emulator or the backglass server may still use the file when the exit event is fired */
  final static int RETRY_DELAY_SECONDS = 3;
  final static int MAX_ATTEMPTS = 10;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private GameStatusService gameStatusService;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameCachingService gameCachingService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private BackglassService backglassService;

  //non-final and package-private for testing
  Random random = new Random();
  ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread thread = new Thread(r, "Backglass Randomizer");
    thread.setDaemon(true);
    return thread;
  });

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    //ignore
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    if (event.isEmulatorStarted()) {
      schedule(event.getGame().getId(), 1);
    }
  }

  private void schedule(int gameId, int attempt) {
    scheduler.schedule(() -> randomize(gameId, attempt), RETRY_DELAY_SECONDS, TimeUnit.SECONDS);
  }

  void randomize(int gameId, int attempt) {
    try {
      // the game of the exit event may be outdated, the option can be changed during the game
      Game game = gameService.getGame(gameId);
      if (game == null || !game.isBackglassRandomized()) {
        return;
      }
      if (isBackglassInUse(game)) {
        LOG.info("Skipped randomizing the backglass of \"{}\", it is used by the running table.", game.getGameDisplayName());
        return;
      }

      DirectB2S b2s = backglassService.getDirectB2SAndVersions(game);
      // the user has deactivated the backglass if there is no active version
      if (b2s == null || !b2s.isEnabled() || b2s.getVersions().size() < 2) {
        return;
      }

      // the first version is the active one
      List<String> candidates = b2s.getVersions().subList(1, b2s.getVersions().size());
      String version = candidates.get(random.nextInt(candidates.size()));
      try {
        backglassService.setAsDefault(game.getEmulatorId(), version);
      }
      catch (RuntimeException e) {
        if (attempt < MAX_ATTEMPTS) {
          LOG.info("Backglass of \"{}\" can't be changed yet (attempt {}/{}): {}", game.getGameDisplayName(), attempt, MAX_ATTEMPTS, e.getMessage());
          schedule(gameId, attempt + 1);
        }
        else {
          LOG.warn("Failed to randomize the backglass of \"{}\": {}", game.getGameDisplayName(), e.getMessage());
        }
        return;
      }

      LOG.info("Activated backglass version \"{}\" for the next game of \"{}\"", version, game.getGameDisplayName());
      gameCachingService.invalidate(gameId);
      gameLifecycleService.notifyGameAssetsChanged(gameId, AssetType.DIRECTB2S, b2s.getFileName());
    }
    catch (Exception e) {
      LOG.error("Failed to randomize the backglass of game {}: {}", gameId, e.getMessage(), e);
    }
  }

  /**
   * @return true if the table has been launched again, or another table that shares the backglass
   */
  private boolean isBackglassInUse(Game game) {
    int activeGameId = gameStatusService.getStatus().getGameId();
    if (activeGameId <= 0) {
      return false;
    }
    if (activeGameId == game.getId()) {
      return true;
    }
    Game activeGame = gameService.getGame(activeGameId);
    return activeGame != null && activeGame.getEmulator() != null && game.getEmulator() != null
        && activeGame.getDirectB2SFile().equals(game.getDirectB2SFile());
  }

  @Override
  public void afterPropertiesSet() {
    frontendStatusService.addTableStatusChangeListener(this);
  }
}
