package de.mephisto.vpin.server.doftester;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.doftester.DOFCustomEvent;
import de.mephisto.vpin.restclient.doftester.DOFCustomEventSettings;
import de.mephisto.vpin.restclient.doftester.ServerEventType;
import de.mephisto.vpin.restclient.util.ReturnMessage;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionChangeListener;
import de.mephisto.vpin.server.competitions.CompetitionLifecycleService;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.frontend.FrontendStatusChangeListener;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.highscores.Highscore;
import de.mephisto.vpin.server.highscores.HighscoreChangeEvent;
import de.mephisto.vpin.server.highscores.HighscoreChangeListener;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.listeners.ServerEvent;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.players.ActivePlayerChangeListener;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import jakarta.annotation.PreDestroy;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Fires the custom DOF events of the DOF tester for server events.
 * <p>
 * DOF can not be used by two applications at the same time, so like the notifications, events that occur while a table
 * is played are kept back and fired after the table has been exited. The events are fired one after the other by a
 * single worker thread.
 */
@Service
public class DOFCustomEventService implements InitializingBean, PreferenceChangedListener, HighscoreChangeListener,
    CompetitionChangeListener, FrontendStatusChangeListener, TableStatusChangeListener, ActivePlayerChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(DOFCustomEventService.class);

  /**
   * A server event fires a custom event only once within this time, e.g. a highscore scan reports every changed position.
   */
  static final long COOLDOWN_MS = 5_000;

  /**
   * The emulator releases the DOF controllers some time after the exit event.
   */
  static final long EXIT_GRACE_MS = 3_000;

  /**
   * The emulator process is not visible right after the launch event. Until then, a launched table counts as played.
   */
  static final long LAUNCH_GRACE_MS = 60_000;

  private static final long IDLE_POLL_MS = 2_000;

  @Autowired
  private DOFTesterService dofTesterService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private GameService gameService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private CompetitionLifecycleService competitionLifecycleService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private ActivePlayerService activePlayerService;

  record Job(@NonNull DOFCustomEvent event, @Nullable Game game) {
  }

  private volatile List<DOFCustomEvent> events = List.of();
  private final BlockingQueue<Job> queue = new LinkedBlockingQueue<>();
  /** custom event id -> time it was queued last */
  private final Map<String, Long> lastQueued = new ConcurrentHashMap<>();

  private volatile long tableLaunchedAt = 0;
  private volatile long tableExitedAt = 0;
  private Thread worker;

  //------------------------------------------- Dispatching -----------------------------------------------------------

  /**
   * Queues the enabled custom events of the given server event.
   *
   * @param game the table of the server event, null if it has none
   */
  public void fire(@NonNull ServerEventType type, @Nullable Game game) {
    for (DOFCustomEvent event : getMatchingEvents(events, type, game)) {
      long now = System.currentTimeMillis();
      Long last = lastQueued.get(event.getId());
      if (last != null && now - last < COOLDOWN_MS) {
        continue;
      }
      lastQueued.put(event.getId(), now);
      LOG.info("Queued {} for {}{}", event, type, game != null ? " of '" + game.getGameDisplayName() + "'" : "");
      queue.offer(new Job(event, game));
    }
  }

  @NonNull
  static List<DOFCustomEvent> getMatchingEvents(@NonNull List<DOFCustomEvent> events, @NonNull ServerEventType type, @Nullable Game game) {
    return events.stream()
        .filter(DOFCustomEvent::isEnabled)
        .filter(event -> type.equals(event.getEventType()))
        .filter(event -> event.getEffectiveGameId() <= 0 || (game != null && game.getId() == event.getEffectiveGameId()))
        .toList();
  }

  private void work() {
    while (!Thread.currentThread().isInterrupted()) {
      try {
        Job job = queue.take();
        awaitIdle();
        ReturnMessage result = dofTesterService.fireCustomEvent(job.event(), job.game());
        if (!result.isOk()) {
          LOG.warn("Failed to fire {}: {}", job.event(), result.getMessage());
        }
      }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      catch (Exception e) {
        LOG.error("Failed to fire custom DOF event: {}", e.getMessage(), e);
      }
    }
  }

  /**
   * Waits until no table is played: the emulator owns the DOF controllers.
   */
  private void awaitIdle() throws InterruptedException {
    while (true) {
      long sinceExit = System.currentTimeMillis() - tableExitedAt;
      if (sinceExit < EXIT_GRACE_MS) {
        Thread.sleep(EXIT_GRACE_MS - sinceExit);
        continue;
      }
      boolean launching = tableLaunchedAt > 0 && System.currentTimeMillis() - tableLaunchedAt < LAUNCH_GRACE_MS;
      if (!launching && !SystemService.isPinballEmulatorRunning()) {
        return;
      }
      Thread.sleep(IDLE_POLL_MS);
    }
  }

  //------------------------------------------- Server events ---------------------------------------------------------

  @EventListener
  public void onServerEvent(@NonNull ServerEvent event) {
    fire(event.type(), event.game());
  }

  @EventListener(ApplicationReadyEvent.class)
  public void onApplicationReady() {
    fire(ServerEventType.SERVER_STARTED, null);
  }

  @Override
  public void highscoreChanged(@NonNull HighscoreChangeEvent event) {
    if (!NotificationService.isPlayEvent(event)) {
      return;
    }
    fire(ServerEventType.HIGHSCORE_CHANGED, event.getGame());
    if (event.getNewScore().getPosition() == 1) {
      fire(ServerEventType.HIGHSCORE_FIRST_PLACE, event.getGame());
    }
  }

  @Override
  public void highscoreUpdated(@NonNull Game game, @NonNull Highscore highscore) {
    //not used
  }

  @Override
  public void competitionStarted(@NonNull Competition competition) {
    fire(ServerEventType.COMPETITION_STARTED, gameService.getGame(competition.getGameId()));
  }

  @Override
  public void competitionFinished(@NonNull Competition competition, @Nullable Player winner, @NonNull ScoreSummary scoreSummary) {
    fire(ServerEventType.COMPETITION_FINISHED, gameService.getGame(competition.getGameId()));
  }

  @Override
  public void frontendLaunched() {
    fire(ServerEventType.FRONTEND_LAUNCHED, null);
  }

  @Override
  public void frontendExited() {
    //not used
  }

  @Override
  public void frontendRestarted() {
    //not used
  }

  @Override
  public void tableLaunching(@NonNull Game game) {
    tableLaunchedAt = System.currentTimeMillis();
  }

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    tableLaunchedAt = System.currentTimeMillis();
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    tableLaunchedAt = 0;
    tableExitedAt = System.currentTimeMillis();
    fire(ServerEventType.TABLE_EXITED, event.getGame());
  }

  @Override
  public void activePlayerChanged(@Nullable Player previous, @NonNull Player active, boolean showNotification) {
    fire(ServerEventType.ACTIVE_PLAYER_CHANGED, null);
  }

  //------------------------------------------- Lifecycle -------------------------------------------------------------

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) {
    if (PreferenceNames.DOF_CUSTOM_EVENT_SETTINGS.equals(propertyName)) {
      DOFCustomEventSettings settings = preferencesService.getJsonPreference(PreferenceNames.DOF_CUSTOM_EVENT_SETTINGS, DOFCustomEventSettings.class);
      events = settings != null && settings.getEvents() != null ? List.copyOf(settings.getEvents()) : List.of();
    }
  }

  @Override
  public void afterPropertiesSet() {
    preferenceChanged(PreferenceNames.DOF_CUSTOM_EVENT_SETTINGS, null, null);
    preferencesService.addChangeListener(this);
    highscoreService.addHighscoreChangeListener(this);
    competitionLifecycleService.addCompetitionChangeListener(this);
    frontendStatusService.addFrontendStatusChangeListener(this);
    frontendStatusService.addTableStatusChangeListener(this);
    activePlayerService.addActivePlayerChangeListener(this);

    worker = Thread.ofPlatform().daemon().name("dof-custom-events").start(this::work);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }

  @PreDestroy
  public void shutdown() {
    if (worker != null) {
      worker.interrupt();
    }
  }
}
