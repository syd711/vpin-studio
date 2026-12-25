package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.frontend.standalone.StandaloneConnector.InfoCounters;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.games.TableStatusChangedOrigin;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * Counts the plays and the playtime of the tables in Standalone mode, where no frontend does this. VPX 10.9 counts both
 * itself, but only if the table has an information file (see VpxTableInfoFile), so the Studio only adds what VPX has not
 * counted. Tables that are started without the Studio are only counted by VPX.
 */
@Service
public class StandaloneStatisticsService implements TableStatusChangeListener, InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(StandaloneStatisticsService.class);

  private final StandaloneConnector connector;
  private final FrontendStatusService frontendStatusService;
  private final GameStatusService gameStatusService;

  //non-final and package-private so that tests can replace it
  Supplier<Instant> clock = Instant::now;

  @Nullable
  private Session session;

  public StandaloneStatisticsService(@NonNull StandaloneConnector connector, @NonNull FrontendStatusService frontendStatusService,
                                     @NonNull GameStatusService gameStatusService) {
    this.connector = connector;
    this.frontendStatusService = frontendStatusService;
    this.gameStatusService = gameStatusService;
  }

  /**
   * The counters of VPX must be read before it is started, it increases the number of plays when the table is loaded.
   */
  @Override
  public synchronized void tableLaunching(@NonNull Game game) {
    if (!Features.IS_STANDALONE) {
      return;
    }
    // there is no exit event for a running table that is replaced by the next one
    if (session != null && session.started != null && frontendStatusService.isStudioLaunchDetected()) {
      finish(session, clock.get());
    }
    session = createSession(game);
  }

  @Override
  public synchronized void tableLaunched(TableStatusChangedEvent event) {
    if (!Features.IS_STANDALONE) {
      return;
    }
    if (TableStatusChangedOrigin.ORIGIN_EXTERNAL.equals(event.getOrigin())) {
      // VPX has already increased its counters, so they can't be compared anymore
      session = null;
      return;
    }
    if (session == null || session.gameId != event.getGame().getId()) {
      session = createSession(event.getGame());
    }
    session.started = clock.get();
  }

  @Override
  public synchronized void tableExited(TableStatusChangedEvent event) {
    Session finished = session;
    session = null;
    if (!Features.IS_STANDALONE || finished == null || finished.started == null || finished.gameId != event.getGame().getId()
        || !event.isEmulatorStarted()) {
      return;
    }
    finish(finished, clock.get().minusMillis(event.getEventAgeMs()));
  }

  @NonNull
  private Session createSession(@NonNull Game game) {
    connector.resetOutdatedInfoCounters(game.getId());
    return new Session(game.getId(), connector.getInfoCounters(game.getId()));
  }

  private void finish(@NonNull Session finished, @NonNull Instant end) {
    InfoCounters before = finished.counters;
    InfoCounters after = connector.getInfoCounters(finished.gameId);
    boolean known = before != null && after != null;
    boolean playCounted = known && after.plays() > before.plays();
    // missing if VPX has been killed or crashed
    boolean timeCounted = known && after.seconds() > before.seconds();
    if (playCounted && timeCounted) {
      LOG.info("The play of game {} has been counted by VPX.", finished.gameId);
      return;
    }

    int seconds = 0;
    if (!timeCounted) {
      // ends a pause that is still active, e.g. if the table has been exited in the pause menu
      GameStatus status = gameStatusService.finishPause();
      long millis = Duration.between(finished.started, end).toMillis() - status.getPauseDurationMs();
      seconds = (int) Math.max(0, millis / 1000);
    }
    connector.addPlay(finished.gameId, playCounted ? 0 : 1, seconds, finished.started);
    LOG.info("Counted play of game {}: {} seconds", finished.gameId, seconds);
  }

  /**
   * Before the {@link GameStatusService}, which resets the pause duration, and the listeners that wait on the table exit.
   */
  @Override
  public int getPriority() {
    return 3000;
  }

  @Override
  public void afterPropertiesSet() {
    frontendStatusService.addTableStatusChangeListener(this);
  }

  private static class Session {
    private final int gameId;
    @Nullable
    private final InfoCounters counters;
    @Nullable
    private Instant started;

    private Session(int gameId, @Nullable InfoCounters counters) {
      this.gameId = gameId;
      this.counters = counters;
    }
  }
}
