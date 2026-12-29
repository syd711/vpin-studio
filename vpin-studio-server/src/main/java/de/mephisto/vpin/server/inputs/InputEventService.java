package de.mephisto.vpin.server.inputs;

import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.fx.pausemenu.PauseMenu;
import de.mephisto.vpin.commons.fx.pausemenu.PauseMenuStatusChangeListener;
import de.mephisto.vpin.commons.utils.controller.GameController;
import de.mephisto.vpin.commons.utils.controller.GameControllerInputListener;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.highscores.logging.HighscoreEventLog;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.restclient.preferences.OverlaySettings;
import de.mephisto.vpin.restclient.preferences.PauseMenuSettings;
import de.mephisto.vpin.restclient.webhooks.WebhookEventType;
import de.mephisto.vpin.server.VPinStudioServerTray;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusChangeListener;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.jobs.JobQueue;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.recorder.RecorderService;
import de.mephisto.vpin.server.recorder.ScreenshotService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vr.VRService;
import java.util.Locale;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.commons.fx.notifications.NotificationFactory;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.webhooks.WebhooksService;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.standalone.StandaloneTableMonitor;
import de.mephisto.vpin.server.vpx.VpxInputService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

import java.awt.*;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

@Service
public class InputEventService implements TableStatusChangeListener, FrontendStatusChangeListener, PreferenceChangedListener, GameControllerInputListener, PauseMenuStatusChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(InputEventService.class);

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private RecorderService recorderService;

  @Autowired
  private GameService gameService;

  @Autowired
  private ScreenshotService screenshotService;

  @Autowired
  private VpxInputService vpxInputService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private StandaloneTableMonitor standaloneTableMonitor;

  @Autowired
  private VRService vrService;

  @Autowired
  private NotificationService notificationService;

  @Autowired
  private ActivePlayerService activePlayerService;

  @Autowired
  private JobQueue queue;

  @Autowired
  private WebhooksService webhooksService;

  private ShutdownThread shutdownThread;
  private volatile boolean launchOverlayOnStartup = false;

  private volatile boolean frontendIsRunning = false;
  private volatile boolean emulatorRunning = false;

  private final Map<String, Long> timingMap = new ConcurrentHashMap<>();
  private final DoublePressTracker doublePressTracker = new DoublePressTracker();
  /** single press actions of keys that are also bound to a double press, waiting for a possible second press */
  private final Map<String, ScheduledFuture<?>> pendingSinglePresses = new ConcurrentHashMap<>();
  private final ScheduledExecutorService singlePressScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread t = new Thread(r, "Single Key Press");
    t.setDaemon(true);
    return t;
  });
  private PauseMenuSettings pauseMenuSettings;

  //-------------- Event Listening -------------------------------------------------------------------------------------

  @Override
  public void controllerEvent(String name) {
    //reset shutdown thread
    shutdownThread.notifyKeyEvent();

    if (pauseMenuSettings == null) {
      LOG.warn("Ignoring key event '{}', pause menu settings have not been loaded yet.", name);
      return;
    }

    if (isEventDebounced(name)) {
      return;
    }

    if (isEventFiltered(name)) {
      return;
    }

    //always hide the overlay on any key press
    if (ServerFX.isOverlayShowing()) {
      onToggleOverlayEvent(name);
      return;
    }

    //registered after the overlay check: the key press that hides the overlay must not count as the first of a pair
    boolean doublePressed = doublePressTracker.registerPress(name, System.currentTimeMillis(), pauseMenuSettings.getDoublePressIntervalMs());
    //an open pause menu is always closed with a single press of the pause key
    boolean pauseDouble = pauseMenuSettings.isPauseButtonDoublePress() && !isPauseMenuVisible();

    if (name.equals("Q") && frontendStatusService.getGameStatus().isActive()
        && vpxInputService.isExitedWithQ(gameService.getGame(frontendStatusService.getGameStatus().getGameId()))) {
      HighscoreEventLog highscoreEventLog = SLOG.finalizeEventLog();
      if (highscoreEventLog != null) {
        gameService.saveEventLog(highscoreEventLog);
      }
      return;
    }

    //a key bound to a single press and to a double press action: the single press action waits whether a second press follows
    if (isBoundToSingleAndDoublePress(name, getBindings(pauseDouble))) {
      if (doublePressed) {
        cancelPendingSinglePress(name);
        dispatch(name, pauseDouble, true, false, true);
      }
      else {
        scheduleSinglePress(name, pauseDouble);
      }
      return;
    }

    dispatch(name, pauseDouble, doublePressed, true, true);
  }

  /**
   * Executes the actions bound to the key.
   *
   * @param singleActions execute the actions bound to a single press
   * @param doubleActions execute the actions bound to a double press (only if doublePressed)
   */
  private void dispatch(String name, boolean pauseDouble, boolean doublePressed, boolean singleActions, boolean doubleActions) {
    boolean showPauseInsteadOfOverlay = pauseMenuSettings.isUseOverlayKey();

    //a key that requires a double press is treated as unbound for this event until it was pressed twice
    String pauseBtn = actionKey(pauseMenuSettings.getPauseButton(), pauseDouble, doublePressed, singleActions, doubleActions);
    String overlayBtn = actionKey(pauseMenuSettings.getOverlayButton(), pauseMenuSettings.isOverlayButtonDoublePress(), doublePressed, singleActions, doubleActions);
    String recordBtn = actionKey(pauseMenuSettings.getRecordingButton(), pauseMenuSettings.isRecordingButtonDoublePress(), doublePressed, singleActions, doubleActions);
    String screenshotBtn = actionKey(pauseMenuSettings.getScreenshotButton(), pauseMenuSettings.isScreenshotButtonDoublePress(), doublePressed, singleActions, doubleActions);
    String resetBtn = actionKey(pauseMenuSettings.getResetButton(), pauseMenuSettings.isResetButtonDoublePress(), doublePressed, singleActions, doubleActions);
    String vrToggleBtn = actionKey(pauseMenuSettings.getVrToggleButton(), pauseMenuSettings.isVrToggleButtonDoublePress(), doublePressed, singleActions, doubleActions);
    String playerSwitchBtn = actionKey(pauseMenuSettings.getPlayerSwitchButton(), pauseMenuSettings.isPlayerSwitchButtonDoublePress(), doublePressed, singleActions, doubleActions);

    if (name.equals(recordBtn)) {
      if (frontendStatusService.getGameStatus().isActive() && SystemService.isPinballEmulatorRunning()) {
        LOG.info("Active game found for to recording, triggering recorder.");
        SLOG.info("Active game found for to recording, triggering recorder.");
        recorderService.startInGameRecording();
        return;
      }
      else {
        LOG.info("Record button pressed, but no active game found.");
        return;
      }
    }

    if (name.equals(screenshotBtn)) {
      if (frontendStatusService.getGameStatus().isActive() && SystemService.isPinballEmulatorRunning()) {
        LOG.info("Active game found for to screenshot, starting generation.");
        screenshotService.takeScreenshots(frontendStatusService.getGameStatus().getGameId());
        return;
      }
      else {
        LOG.info("Screenshot button pressed, but no active game found, take menu screenshots.");
        screenshotService.takeScreenshots(-1);
        return;
      }
    }

    //checks the binding, not overlayBtn: that is null for an overlay key that waits for its second press
    if (pauseMenuSettings.getOverlayButton() != null) {
      if (name.equals(overlayBtn) || (showPauseInsteadOfOverlay && name.equals(pauseBtn))) {
        if (showPauseInsteadOfOverlay && isPauseMenuAvailable(SystemService.isPinballEmulatorRunning(),
            frontendStatusService.getGameStatus().isActive(), this::isVpxFrontendShown)) {
          onTogglePauseMenu();
          return;
        }

        if (isFrontendAvailable()) {
          onToggleOverlayEvent(name);
          return;
        }
      }
    }

    //handle pause menu toggling
    //fall back to a live process check: emulatorRunning is only updated via tableLaunched/tableExited callbacks,
    //so if that notification was ever missed the cached flag would otherwise wedge the pause button permanently.
    if (name.equals(pauseBtn) && !emulatorRunning && SystemService.isPinballEmulatorRunning() && !isVpxFrontendShown()) {
      LOG.warn("emulatorRunning flag was stale (false) while the emulator process is actually running, correcting it.");
      emulatorRunning = true;
    }
    if (name.equals(pauseBtn) && emulatorRunning) {
      onPauseMenuEvent();
      return;
    }

    //handle key based reset
    if (name.equals(resetBtn) && (frontendIsRunning || emulatorRunning)) {
      onResetEvent();
      return;
    }

    //handle key based vr toggle
    if (name.equals(vrToggleBtn) && (isFrontendAvailable() || emulatorRunning)) {
      onVrToggle();
      return;
    }

    //handle key based player switch, the notification is shown by the ActivePlayerStatusListener
    if (name.equals(playerSwitchBtn) && (isFrontendAvailable() || emulatorRunning)) {
      onPlayerSwitch();
      return;
    }
  }

  /**
   * In Standalone mode, VPX may also run with its own frontend: there is nothing to pause, so the overlay is shown.
   */
  static boolean isPauseMenuAvailable(boolean emulatorRunning, boolean gameActive, BooleanSupplier vpxFrontendShown) {
    return emulatorRunning && (gameActive || !vpxFrontendShown.getAsBoolean());
  }

  /**
   * Reads the log of VPX: a running VPX without an active game may also be a table that is unknown or was just started.
   */
  private boolean isVpxFrontendShown() {
    return Features.IS_STANDALONE && vpxInputService.isFrontendShown(emulatorService.getVpxGameEmulators());
  }

  /**
   * Standalone mode has no frontend that could be started: its keys work as long as the server runs. Not used for the
   * reset key, which restarts the frontend.
   */
  private boolean isFrontendAvailable() {
    return frontendIsRunning || Features.IS_STANDALONE;
  }

  /**
   * Returns the bound key of an action, or null if the action requires a double press and the current
   * key event did not complete one.
   */
  static String actionKey(String key, boolean doublePressRequired, boolean doublePressed) {
    return actionKey(key, doublePressRequired, doublePressed, true, true);
  }

  /**
   * Returns the bound key of an action, or null if the action is not executed for this key event.
   *
   * @param singleActions the actions bound to a single press are executed
   * @param doubleActions the actions bound to a double press are executed
   */
  static String actionKey(String key, boolean doublePressRequired, boolean doublePressed, boolean singleActions, boolean doubleActions) {
    if (key == null) {
      return null;
    }
    if (doublePressRequired) {
      return doubleActions && doublePressed ? key : null;
    }
    return singleActions ? key : null;
  }

  /**
   * A key binding of an action.
   *
   * @param doublePress the action is executed on a double press of the key
   */
  record Binding(String key, boolean doublePress) {
  }

  private List<Binding> getBindings(boolean pauseDouble) {
    List<Binding> bindings = new ArrayList<>();
    bindings.add(new Binding(pauseMenuSettings.getPauseButton(), pauseDouble));
    bindings.add(new Binding(pauseMenuSettings.getOverlayButton(), pauseMenuSettings.isOverlayButtonDoublePress()));
    bindings.add(new Binding(pauseMenuSettings.getRecordingButton(), pauseMenuSettings.isRecordingButtonDoublePress()));
    bindings.add(new Binding(pauseMenuSettings.getScreenshotButton(), pauseMenuSettings.isScreenshotButtonDoublePress()));
    bindings.add(new Binding(pauseMenuSettings.getResetButton(), pauseMenuSettings.isResetButtonDoublePress()));
    bindings.add(new Binding(pauseMenuSettings.getVrToggleButton(), pauseMenuSettings.isVrToggleButtonDoublePress()));
    bindings.add(new Binding(pauseMenuSettings.getPlayerSwitchButton(), pauseMenuSettings.isPlayerSwitchButtonDoublePress()));
    return bindings;
  }

  /**
   * @return true if the key is bound to an action on a single press and to another one on a double press
   */
  static boolean isBoundToSingleAndDoublePress(String name, List<Binding> bindings) {
    boolean single = false;
    boolean twice = false;
    for (Binding binding : bindings) {
      if (name.equals(binding.key())) {
        if (binding.doublePress()) {
          twice = true;
        }
        else {
          single = true;
        }
      }
    }
    return single && twice;
  }

  /**
   * Executes the single press actions of the key after the double press interval, unless a second press came first.
   */
  private void scheduleSinglePress(String name, boolean pauseDouble) {
    long delay = pauseMenuSettings.getDoublePressIntervalMs();
    ScheduledFuture<?> pending = singlePressScheduler.schedule(() -> {
      if (pendingSinglePresses.remove(name) == null) {
        return;
      }
      try {
        dispatch(name, pauseDouble, false, true, false);
      }
      catch (Exception e) {
        LOG.error("Failed to execute the key event '{}': {}", name, e.getMessage(), e);
      }
    }, delay, TimeUnit.MILLISECONDS);
    ScheduledFuture<?> previous = pendingSinglePresses.put(name, pending);
    if (previous != null) {
      previous.cancel(false);
    }
  }

  private void cancelPendingSinglePress(String name) {
    ScheduledFuture<?> pending = pendingSinglePresses.remove(name);
    if (pending != null) {
      pending.cancel(false);
    }
  }

  private boolean isPauseMenuVisible() {
    return !GraphicsEnvironment.isHeadless() && PauseMenu.getInstance().isVisible();
  }

  //-------------- Event Execution -------------------------------------------------------------------------------------

  private void onToggleOverlayEvent(String eventName) {
    ServerFX.ifAvailable(fx -> {
      boolean wasVisible = fx.isOverlayVisible();
      LOG.info("Toggling overlay for key event '{}', was visible: {}", eventName, wasVisible);
      SLOG.info("Toggle overlay visibility, was visible: " + wasVisible);
      fx.showOverlay(!wasVisible);
    });
  }

  private void hideOverlay(String reason) {
    if (ServerFX.isOverlayShowing()) {
      LOG.info("Hiding overlay: {}", reason);
      ServerFX.ifAvailable(fx -> fx.showOverlay(false));
    }
  }

  private void onTogglePauseMenu() {
    LOG.info("Toggle pause menu show");
    SLOG.info("Toggle pause menu show");
    ServerFX.ifAvailable(fx -> fx.togglePauseMenu());
  }

  private void onPauseMenuEvent() {
    if (emulatorRunning) {
      ServerFX.ifAvailable(fx -> fx.togglePauseMenu());
    }
    else {
      ServerFX.ifAvailable(fx -> fx.exitPauseMenu());
    }
  }

  private void onResetEvent() {
    frontendIsRunning = false;
    emulatorRunning = false;
    new Thread(() -> {
      frontendService.restartFrontend();
      frontendStatusService.notifyFrontendRestart();
    }).start();
  }

  private void onVrToggle() {
    new Thread(() -> {
      if (!vrService.isVRModeEnabled()) {
        LOG.info("Ignored VR toggle button, the VR support is not enabled.");
        return;
      }
      String message;
      String profileName = vrService.getActiveProfileName();
      try {
        String on = profileName != null ? "vr.notification.on_profile" : "vr.notification.on";
        message = vrService.toggleVRMode() ? on : "vr.notification.off";
      }
      catch (IllegalStateException e) {
        LOG.warn("VR mode not switched: {}", e.getMessage());
        message = "vr.notification.vpx_running";
      }
      //there is no other feedback on the cabinet
      Locale locale = ServerMessages.resolveLocalLocale();
      notificationService.showNotificationNow(NotificationFactory.createNotification(null,
          ServerMessages.get("vr.notification.title", locale),
          "vr.notification.on_profile".equals(message) ? ServerMessages.get(message, locale, profileName) : ServerMessages.get(message, locale)));
    }, "VR Toggle").start();
  }


  private void onPlayerSwitch() {
    new Thread(() -> {
      Player player = activePlayerService.switchToNextPlayer();
      if (player != null) {
        SLOG.info("Player switch button pressed, active player is now " + player.getName());
      }
    }, "Player Switch").start();
  }

  private boolean isEventFiltered(String name) {
    if (pauseMenuSettings != null) {
      String inputFilterList = pauseMenuSettings.getInputFilterList();
      if (!StringUtils.isEmpty(inputFilterList)) {
        String[] split = inputFilterList.toLowerCase().split(",");
        for (String s : split) {
          if (!StringUtils.isEmpty(s) && name.toLowerCase().contains(s)) {
            return true;
          }
        }
      }
    }
    return false;
  }


  private synchronized boolean isEventDebounced(String eventName) {
    long inputDebounceMs = pauseMenuSettings.getInputDebounceMs();
    String pauseKey = pauseMenuSettings.getPauseButton();
    String overlayKey = pauseMenuSettings.getOverlayButton();

    if (inputDebounceMs > 0) {
      if (overlayKey != null) {
        //plain comparison: String#matches would compile the key name as a regex on every key stroke
        //and fail for key names like "[" or "\"
        if (overlayKey.equals(eventName)) {
          if (timingMap.containsKey(overlayKey) && (System.currentTimeMillis() - timingMap.get(overlayKey)) < inputDebounceMs) {
            LOG.info("Debouncer: Skipped overlay key event, because it event within debounce range.");
            return true;
          }
          timingMap.put(overlayKey, System.currentTimeMillis());
          return false;
        }
      }

      if (pauseKey != null) {
        if (pauseKey.equals(eventName)) {
          if (timingMap.containsKey(pauseKey) && (System.currentTimeMillis() - timingMap.get(pauseKey)) < inputDebounceMs) {
            LOG.info("Debouncer: Skipped pause key event, because it event within debounce range.");
            return true;
          }
          timingMap.put(pauseKey, System.currentTimeMillis());
          return false;
        }
      }
    }
    return false;
  }

  @Override
  public void frontendLaunched() {
    frontendIsRunning = true;

    //disable this for recording mode
    if (!frontendStatusService.isEventsEnabled()) {
      return;
    }

    if (this.launchOverlayOnStartup) {
      ServerFX.ifAvailable(fx -> fx.showOverlay(true, 1000));
    }
  }

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    emulatorRunning = true;
    frontendIsRunning = true;
    //the overlay can still be shown during the game via the overlay key, but must not cover a game that was just
    //started without a key press (Studio, MCP, frontend autostart)
    hideOverlay("table launched");
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    //VPX is still running if the table returned to the frontend of VPX
    emulatorRunning = SystemService.isPinballEmulatorRunning() && !isVpxFrontendShown();
    frontendIsRunning = true;
    if (!emulatorRunning) {
      ServerFX.ifAvailable(fx -> fx.exitPauseMenu());
    }
  }

  @Override
  public void frontendExited() {
    emulatorRunning = false;
    frontendIsRunning = false;
    hideOverlay("frontend exited");
    ServerFX.ifAvailable(fx -> fx.exitPauseMenu());
  }

  @Override
  public void frontendRestarted() {
    frontendIsRunning = true;
    emulatorRunning = false;
  }

  public void resetShutdownTimer() {
    if (shutdownThread != null) {
      shutdownThread.reset();
    }
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) {
    timingMap.clear();
    doublePressTracker.clear();

    try {
      switch (propertyName) {
        case PreferenceNames.OVERLAY_SETTINGS: {
          OverlaySettings overlaySettings = preferencesService.getJsonPreference(PreferenceNames.OVERLAY_SETTINGS, OverlaySettings.class);
          this.launchOverlayOnStartup = overlaySettings.isShowOnStartup();
          LOG.info("Show overlay on startup: {}", this.launchOverlayOnStartup);
          break;
        }
        case PreferenceNames.PAUSE_MENU_SETTINGS: {
          pauseMenuSettings = preferencesService.getJsonPreference(PreferenceNames.PAUSE_MENU_SETTINGS, PauseMenuSettings.class);
          LOG.info("Pause menu and input settings have been loaded: {}", pauseMenuSettings.toJson());
          break;
        }
      }
    }
    catch (Exception e) {
      LOG.error("Error updating {} settings: {}", this.getClass().getSimpleName(), e.getMessage(), e);
    }
  }

  @EventListener(ApplicationReadyEvent.class)
  public void onApplicationReady() {
    ServerFX.client = new VPinStudioClient("localhost");

    if (!GraphicsEnvironment.isHeadless()) {
      new Thread(() -> {
        try {
          Thread.currentThread().setName("JavaFX App Thread Launcher");
          ServerFX.main(new String[]{});
        } catch (Throwable e) {
          // e.g. missing JavaFX natives for this platform: release the waiting startup thread
          LOG.error("Failed to start JavaFX Application: {}", e.getMessage(), e);
          ServerFX.latch.countDown();
        }
      }).start();

      LOG.info("Waiting for JavaFX initialization...");
      boolean overlayAvailable = ServerFX.waitForOverlay();
      LOG.info("JavaFX initialization completed.");

      new VPinStudioServerTray();
      LOG.info("Application tray created.");

      if (overlayAvailable) {
        ServerFX.getInstance().setOverlayTitle(
            frontendService.getFrontendType().equals(FrontendType.Popper) ? "PinUP Popper" : "VPin Studio Overlay");
      }
      LOG.info("Finished initialization of OverlayWindowFX");
    }

    shutdownThread = new ShutdownThread(preferencesService, queue);
    shutdownThread.start();

    try {
      InetAddress localHost = InetAddress.getLocalHost();
      LOG.info("Server Address: {}/{}", localHost.getHostName(), localHost.getHostAddress());
    }
    catch (UnknownHostException e) {
      //
    }

    preferenceChanged(PreferenceNames.OVERLAY_SETTINGS, null, null);
    preferenceChanged(PreferenceNames.PAUSE_MENU_SETTINGS, null, null);

    preferencesService.addChangeListener(this);

    frontendIsRunning = frontendService.isFrontendRunning();
    if (frontendIsRunning) {
      frontendLaunched();
    }
    else if (Features.IS_STANDALONE && launchOverlayOnStartup) {
      //there is no frontend launch that would show it
      ServerFX.ifAvailable(fx -> fx.showOverlay(true, 1000));
    }

    standaloneTableMonitor.setFrontendListener(() -> {
      if (launchOverlayOnStartup) {
        ServerFX.ifAvailable(fx -> fx.showOverlay(true));
      }
    });

    LOG.info("Added VPin service status listener.");
    frontendStatusService.addTableStatusChangeListener(this);
    frontendStatusService.addFrontendStatusChangeListener(this);

    GameController.getInstance().addListener(this);

    if (!GraphicsEnvironment.isHeadless()) {
      PauseMenu.getInstance().addListener(this);
    }

    LOG.info("Server startup finished, running version is {}", systemService.getVersion());
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }

  public void shutdown() {
    shutdownThread.shutdown();
    LOG.info("Shutdown watcher has been shut down.");
  }

  @Override
  public void pauseMenuShow() {
    webhooksService.notifyGamePauseHooks(frontendStatusService.getGameStatus().getGameId(), WebhookEventType.update);
  }

  @Override
  public void pauseMenuHide() {
    webhooksService.notifyGameUnPauseHooks(frontendStatusService.getGameStatus().getGameId(), WebhookEventType.update);
  }
}
