package de.mephisto.vpin.commons.fx;

import de.mephisto.vpin.restclient.preferences.PauseMenuSettings;
import de.mephisto.vpin.commons.utils.VpxPlayerWindow;
import de.mephisto.vpin.commons.fx.pausemenu.GamePause;
import de.mephisto.vpin.commons.FrontendScreensManager;
import de.mephisto.vpin.commons.MonitorInfoUtil;
import de.mephisto.vpin.commons.fx.apng.ApngImageLoaderFactory;
import de.mephisto.vpin.commons.fx.pausemenu.PauseMenu;
import de.mephisto.vpin.commons.fx.pausemenu.model.FrontendScreenAsset;
import de.mephisto.vpin.connectors.mania.VPinManiaClient;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.cards.CardSettings;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.preferences.OverlaySettings;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.SceneAntialiasing;
import javafx.scene.layout.BorderPane;
import javafx.stage.Screen;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.io.File;
import java.lang.invoke.MethodHandles;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import de.mephisto.vpin.commons.utils.i18n.Messages;

/**
 * Coordinates Fixing:
 * <p>
 * x
 * |
 * -y ------- +y
 * |
 * -x
 */
public class ServerFX extends Application {
  private final static org.slf4j.Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final CountDownLatch latch = new CountDownLatch(1);
  public static int TO_FRONT_DELAY = 2500;
  /**
   * how often the overlay is brought to front after it has been shown, frontends tend to grab the focus back
   */
  private static final int TO_FRONT_REPEATS = 4;

  private BorderPane root;

  public static VPinStudioClient client;
  public static VPinManiaClient maniaClient;
  private OverlayController overlayController;

  private static ServerFX INSTANCE = null;

  private Stage overlayStage;
  private Stage maintenanceStage;
  private MaintenanceController maintenanceController;

  /**
   * The requested overlay state and the single source of truth for it: it is reset when showing the overlay fails.
   */
  private volatile boolean overlayVisible = false;
  /**
   * Incremented by every show/hide request, so that outdated requests (e.g. a test timeout or a slow data load)
   * do not override a newer one.
   */
  private final AtomicInteger overlayGeneration = new AtomicInteger();
  /**
   * Prepares the overlay off the FX thread, single threaded to keep the show/hide requests in order.
   */
  private final ScheduledExecutorService overlayExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread t = new Thread(r, "Overlay");
    t.setDaemon(true);
    return t;
  });

  /**
   * The pause of the game that is covered by the overlay, null if there is none. Only used by the overlay executor.
   */
  private OverlayPause overlayPause;

  /**
   * @param timed true if the play time is stopped for the overlay, an open pause menu does this on its own
   */
  private record OverlayPause(boolean timed, long resumeDelay, Object owner) {
  }

  public static ServerFX getInstance() {
    return INSTANCE;
  }

  /**
   * Runs the action against the overlay, if there is one: there is none when the server runs headless
   * or JavaFX failed to start.
   *
   * @return true if the action was run
   */
  public static boolean ifAvailable(Consumer<ServerFX> action) {
    ServerFX instance = INSTANCE;
    if (instance == null) {
      return false;
    }
    action.accept(instance);
    return true;
  }

  /**
   * @return true if there is an overlay and it is (requested to be) visible
   */
  public static boolean isOverlayShowing() {
    ServerFX instance = INSTANCE;
    return instance != null && instance.overlayVisible;
  }

  public static void main(String[] args) {
    System.setProperty("java.awt.headless", "false");
    ApngImageLoaderFactory.install();
    Application.launch(args);
  }

  public static List<ServerFXListener> listeners = new ArrayList<>();

  public static void addListener(ServerFXListener listener) {
    listeners.add(listener);
  }

  public void setOverlayTitle(String title) {
    Platform.runLater(() -> overlayStage.setTitle(title));
  }

  public boolean isOverlayVisible() {
    return overlayVisible;
  }

  /**
   * Blocks until the overlay has been created, or JavaFX failed to start.
   *
   * @return true if the overlay is available
   */
  public static boolean waitForOverlay() {
    try {
      if (!latch.await(2, TimeUnit.MINUTES)) {
        LOG.error("JavaFX did not start within 2 minutes, continuing without the overlay.");
        return false;
      }
      if (INSTANCE == null) {
        LOG.error("JavaFX failed to start, continuing without the overlay.");
        return false;
      }
      LOG.info("OverlayFX creation finished.");
      for (ServerFXListener listener : listeners) {
        listener.fxInitialized();
      }
      return true;
    }
    catch (InterruptedException e) {
      LOG.warn("Overlay waiting failed: {}", e.getMessage());
    }
    return false;
  }

  //-------------- Overlay ---------------------------------------------------------------------------------------------

  /**
   * Shows or hides the overlay. Can be called from any thread, the data is loaded off the FX thread.
   */
  public void showOverlay(boolean visible) {
    showOverlay(visible, 0);
  }

  /**
   * Shows or hides the overlay after the given delay. Can be called from any thread.
   */
  public void showOverlay(boolean visible, long delayMs) {
    if (overlayVisible == visible) {
      return;
    }
    overlayVisible = visible;
    int generation = overlayGeneration.incrementAndGet();
    overlayExecutor.schedule(() -> {
      if (generation != overlayGeneration.get()) {
        return; //superseded by a newer request
      }
      if (visible) {
        prepareAndShowOverlay(generation);
      }
      else {
        OverlayPause pause = overlayPause;
        overlayPause = null;
        Platform.runLater(() -> {
          hideOverlayStage();
          returnToGame(generation, pause);
        });
      }
    }, delayMs, TimeUnit.MILLISECONDS);
  }

  /**
   * Shows the overlay for the given time, a key press hides it earlier.
   */
  public void testOverlay(int seconds) {
    LOG.info("Testing overlay for {} seconds.", seconds);
    showOverlay(true);
    int generation = overlayGeneration.get();
    overlayExecutor.schedule(() -> {
      if (generation == overlayGeneration.get()) {
        showOverlay(false);
      }
    }, Math.max(1, seconds), TimeUnit.SECONDS);
  }

  private void prepareAndShowOverlay(int generation) {
    try {
      //the settings may have been changed by another client: this client's cache is never invalidated otherwise
      OverlaySettings overlaySettings = getOverlaySettings(true);
      MonitorInfo monitor = resolveOverlayMonitor(overlaySettings);
      pauseGame();

      Platform.runLater(() -> {
        if (generation != overlayGeneration.get()) {
          return;
        }
        try {
          Screen screen = resolveFxScreen(monitor);
          String resource = resolveDashboard(overlaySettings.getDesignType(), screen);

          FXMLLoader loader = new FXMLLoader(OverlayController.class.getResource(resource));
          loader.setResources(Messages.getBundle());
          Parent widgetRoot = loader.load();

          disposeOverlayContent();
          overlayController = loader.getController();
          root.setCenter(widgetRoot);

          placeOnScreen(overlayStage, screen);
          overlayStage.getScene().setCursor(Cursor.NONE);
          overlayStage.show();
          overlayStage.toFront();
          overlayController.refreshData(overlaySettings, screen);
          bringToFront(generation);
        }
        catch (Exception e) {
          LOG.error("Failed to show overlay: {}", e.getMessage(), e);
          resetVisibility(generation);
        }
      });
    }
    catch (Exception e) {
      LOG.error("Failed to prepare overlay: {}", e.getMessage(), e);
      resetVisibility(generation);
    }
  }

  private void resetVisibility(int generation) {
    if (generation == overlayGeneration.get()) {
      //also resumes the game
      showOverlay(false);
    }
  }

  /**
   * The overlay can be opened during a game, which would run on behind it.
   */
  private void pauseGame() {
    if (overlayPause != null) {
      //hidden and shown again before the game was resumed
      return;
    }
    try {
      GameStatus status = client.getGameStatusService().getStatus();
      if (status == null || !status.isActive()) {
        return;
      }
      client.getPreferenceService().clearCache(PreferenceNames.PAUSE_MENU_SETTINGS);
      PauseMenuSettings settings = client.getJsonPreference(PreferenceNames.PAUSE_MENU_SETTINGS, PauseMenuSettings.class);
      if (!settings.isPressPause()) {
        return;
      }
      boolean timed = !PauseMenu.getInstance().isVisible();
      overlayPause = new OverlayPause(timed, GamePause.getResumeDelay(settings), new Object());
      if (timed) {
        client.getGameStatusService().startPause();
      }
      GamePause.getInstance().pause(overlayPause.owner(), status.getGameId());
    }
    catch (Exception e) {
      LOG.error("Failed to pause the game for the overlay: {}", e.getMessage(), e);
    }
  }

  /**
   * Windows activates any window after the overlay has been hidden, VPX would not get the keyboard inputs then.
   */
  private void returnToGame(int generation, @Nullable OverlayPause pause) {
    Thread t = new Thread(() -> {
      try {
        if (generation == overlayGeneration.get() && !PauseMenu.getInstance().isVisible()) {
          VpxPlayerWindow.activate();
        }
        if (pause != null && pause.timed()) {
          client.getGameStatusService().finishPause();
        }
      }
      catch (Exception e) {
        LOG.error("Failed to return to the game: {}", e.getMessage(), e);
      }
      finally {
        if (pause != null) {
          GamePause.getInstance().resume(pause.owner(), pause.resumeDelay());
        }
      }
    }, "Overlay Exit");
    t.setDaemon(true);
    t.start();
  }

  private void hideOverlayStage() {
    disposeOverlayContent();
    overlayStage.hide();
  }

  /**
   * Stops what the overlay content may still be running (e.g. media on an external page) and releases it.
   */
  private void disposeOverlayContent() {
    if (overlayController != null) {
      overlayController.dispose();
      overlayController = null;
    }
    root.setCenter(null);
  }

  /**
   * Brings the overlay to front a few times while it is shown, because frontends tend to grab the focus back.
   */
  private void bringToFront(int generation) {
    Thread t = new Thread(() -> {
      for (int i = 0; i < TO_FRONT_REPEATS; i++) {
        try {
          Thread.sleep(TO_FRONT_DELAY);
        }
        catch (InterruptedException e) {
          return;
        }
        if (generation != overlayGeneration.get()) {
          return;
        }
        Platform.runLater(() -> {
          if (generation == overlayGeneration.get() && overlayStage.isShowing()) {
            overlayStage.toFront();
          }
        });
      }
    }, "Overlay To Front");
    t.setDaemon(true);
    t.start();
  }

  /**
   * @param reload true to bypass the client cache, e.g. when the settings may have been changed by another client
   */
  @NonNull
  public static OverlaySettings getOverlaySettings(boolean reload) {
    if (reload) {
      client.getPreferenceService().clearCache(PreferenceNames.OVERLAY_SETTINGS);
    }
    OverlaySettings settings = client.getJsonPreference(PreferenceNames.OVERLAY_SETTINGS, OverlaySettings.class);
    return settings != null ? settings : new OverlaySettings();
  }

  /**
   * The monitor selected for the overlay, the primary monitor if none is selected or the selected one is gone.
   */
  @Nullable
  public static MonitorInfo resolveOverlayMonitor(@NonNull OverlaySettings overlaySettings) {
    MonitorInfo monitor = null;
    try {
      monitor = client.getSystemService().getScreenInfo(overlaySettings.getOverlayScreenId());
    }
    catch (Exception e) {
      LOG.error("Failed to read overlay screen: {}", e.getMessage());
    }
    if (monitor == null) {
      if (overlaySettings.getOverlayScreenId() != -1) {
        LOG.warn("Overlay screen {} not found, using the primary monitor.", overlaySettings.getOverlayScreenId());
      }
      monitor = MonitorInfoUtil.getPrimaryMonitor();
    }
    return monitor;
  }

  /**
   * Maps the monitor to the JavaFX screen. JavaFX screen bounds are used for positioning and sizing because AWT/JNA
   * coordinates use different DPI reference scales than JavaFX. Must be called once the toolkit is running.
   */
  @NonNull
  public static Screen resolveFxScreen(@Nullable MonitorInfo monitor) {
    if (monitor == null) {
      return Screen.getPrimary();
    }
    return Screen.getScreens().stream()
        .min(Comparator.comparingDouble(s ->
            Math.pow(s.getBounds().getMinX() - monitor.getScaledX(), 2) +
                Math.pow(s.getBounds().getMinY() - monitor.getMinY(), 2)))
        .orElse(Screen.getPrimary());
  }

  /**
   * Moves the full screen stage onto the given screen.
   */
  public static void placeOnScreen(@NonNull Stage stage, @NonNull Screen screen) {
    Rectangle2D bounds = screen.getBounds();
    if (stage.getX() == bounds.getMinX() && stage.getY() == bounds.getMinY() && stage.isFullScreen()) {
      return;
    }
    //full screen sticks to the screen the stage was on, so it has to be left to change the screen
    stage.setFullScreen(false);
    stage.setX(bounds.getMinX());
    stage.setY(bounds.getMinY());
    stage.setWidth(bounds.getWidth());
    stage.setHeight(bounds.getHeight());
    stage.setFullScreen(true);
  }

  /**
   * The long side of the screen in JavaFX (logical) pixels, which is what the layout is rendered in.
   */
  public static double getLongSide(@NonNull Screen screen) {
    Rectangle2D bounds = screen.getBounds();
    return Math.max(bounds.getWidth(), bounds.getHeight());
  }

  public static boolean isPortrait(@NonNull Screen screen) {
    Rectangle2D bounds = screen.getBounds();
    return bounds.getWidth() < bounds.getHeight();
  }

  public static String resolveDashboard(String value, @NonNull Screen screen) {
    String fxml = "scene-overlay-" + resolveDashboardResolution(getLongSide(screen));
    if (!StringUtils.isEmpty(value)) {
      fxml = fxml + value;
    }

    fxml = fxml + ".fxml";
    LOG.info("Using Dashboard " + fxml);
    return fxml;
  }

  private static String resolveDashboardResolution(double width) {
    String resource = "uhd";
    if (width < 3000 && width > 2000) {
      resource = "wqhd";
    }
    else if (width <= 2000) {
      resource = "hd";
    }
    return resource;
  }

  //-------------- Stage Helpers ---------------------------------------------------------------------------------------

  public static void forceShow(Stage stage) {
    Platform.runLater(() -> {
      stage.toFront();
    });
    stage.show();
  }

  public static void toFront(Stage stage, boolean visible) {
    toFront(Arrays.asList(stage), visible);
  }

  public static void toFront(List<Stage> stages, boolean visible) {
    try {
      Thread.sleep(TO_FRONT_DELAY);
    }
    catch (InterruptedException e) {
      //ignore
    }
    Platform.runLater(() -> {
      stages.forEach(s -> s.getScene().setCursor(Cursor.NONE));
      if (visible) {
        stages.stream().forEach(Stage::toFront);
        LOG.info("Forcing to front for stage.");
      }
    });
  }

  //-------------- Maintenance -----------------------------------------------------------------------------------------

  public void setMaintenanceVisible(boolean b) {
    if (!b) {
      //the stage is disposed on hide: a hidden stage would keep the looping maintenance video decoding.
      //Disabling maintenance mode is also called when it was never shown, so there may be nothing to do.
      if (maintenanceStage != null) {
        maintenanceStage.hide();
        if (maintenanceController != null) {
          maintenanceController.dispose();
        }
        maintenanceStage = null;
        maintenanceController = null;
      }
      return;
    }

    if (maintenanceStage != null) {
      maintenanceStage.setFullScreen(true);
      maintenanceStage.show();
      return;
    }

    BorderPane root = new BorderPane();
    Screen screen = resolveFxScreen(resolveOverlayMonitor(getOverlaySettings(true)));
    final Scene scene = new Scene(root, screen.getBounds().getWidth(), screen.getBounds().getHeight());
    scene.setCursor(Cursor.NONE);

    maintenanceStage = new Stage();
    maintenanceStage.setX(screen.getBounds().getMinX());
    maintenanceStage.setY(screen.getBounds().getMinY());

    maintenanceStage.setScene(scene);
    maintenanceStage.setFullScreenExitHint("");
    maintenanceStage.setAlwaysOnTop(true);
    maintenanceStage.setFullScreen(true);
    maintenanceStage.getScene().getStylesheets().add(ServerFX.class.getResource("stylesheet.css").toExternalForm());

    try {
      String resource = "scene-maintenance.fxml";
      FXMLLoader loader = new FXMLLoader(MaintenanceController.class.getResource(resource));
      loader.setResources(Messages.getBundle());
      Parent widgetRoot = loader.load();
      maintenanceController = loader.getController();
      maintenanceController.setScreen(screen);
      root.setCenter(widgetRoot);
    }
    catch (Exception e) {
      LOG.error("Failed to init maintenance screen: " + e.getMessage(), e);
    }

    maintenanceStage.setFullScreen(true);
    maintenanceStage.show();
  }

  //-------------- Pause Menu ------------------------------------------------------------------------------------------

  public void togglePauseMenu() {
    Platform.runLater(() -> {
      PauseMenu.getInstance().togglePauseMenu();
    });
  }

  public void testPauseMenu(int gameId, int duration) {
    GameStatus gameStatus = new GameStatus();
    gameStatus.setGameId(gameId);
    gameStatus.setStarted(OffsetDateTime.now());
    Platform.runLater(() -> {
      LOG.info("Received pause menu test event for game id " + gameId);

      PauseMenu.getInstance().togglePauseMenu(gameStatus, true);
    });

    try {
      Thread.sleep(duration * 1000);
    }
    catch (InterruptedException e) {
      throw new RuntimeException(e);
    }

    Platform.runLater(() -> {
      PauseMenu.getInstance().togglePauseMenu(gameStatus, true);
    });
  }

  public void exitPauseMenu() {
    if (!GraphicsEnvironment.isHeadless()) {
      Platform.runLater(() -> {
        PauseMenu.getInstance().exitPauseMenu();
      });
    }
  }

  public void showHighscoreCard(@NonNull CardSettings cardSettings, @Nullable FrontendPlayerDisplay display, String mimeType, File file) {
    try {
      int notificationTime = cardSettings.getNotificationTime();
      LOG.info("Showing highscore card " + file.getAbsolutePath() + " for " + notificationTime + "ms");
      if (notificationTime > 0) {
        int rotation = 0;
        String rotationValue = cardSettings.getNotificationRotation();
        if (rotationValue != null) {
          try {
            rotation = Integer.parseInt(rotationValue);
          }
          catch (NumberFormatException e) {
            LOG.info("Error reading card rotation value: " + e.getMessage());
          }
        }

        FrontendScreenAsset asset = new FrontendScreenAsset();
        asset.setName(file.getName());
        asset.setDisplay(display);
        asset.setRotation(rotation);
        asset.setDuration(notificationTime);
        asset.setMimeType(mimeType);
        asset.setUrl(file.toURI().toURL());

        FrontendScreensManager.getInstance().showScreen(asset);
      }
      else {
        LOG.info("Skipping highscore card overlay, zero time set.");
      }
    }
    catch (Exception e) {
      LOG.error("Failed to open highscore card notification: " + e.getMessage());
    }
  }

  @Override
  public void start(Stage primaryStage) throws Exception {
    INSTANCE = this;

    this.overlayStage = primaryStage;
    Platform.setImplicitExit(false);

    try {
      root = new BorderPane();
      //placed on the primary screen for now, it is moved to the overlay screen every time it is shown
      Rectangle2D bounds = Screen.getPrimary().getBounds();
      final Scene scene = new Scene(root, bounds.getWidth(), bounds.getHeight(), true, SceneAntialiasing.BALANCED);
      scene.setCursor(Cursor.NONE);

      overlayStage.setX(bounds.getMinX());
      overlayStage.setY(bounds.getMinY());

      overlayStage.setScene(scene);
      overlayStage.setFullScreenExitHint("");
      overlayStage.setAlwaysOnTop(true);
      overlayStage.setFullScreen(true);
      overlayStage.getScene().getStylesheets().add(ServerFX.class.getResource("stylesheet.css").toExternalForm());

      PauseMenu.getInstance().loadPauseMenu();
    }
    catch (Exception e) {
      LOG.error("ServerFX startup error: {}", e.getMessage(), e);
    }
    latch.countDown();
  }

  public void shutdown() {
    overlayExecutor.shutdownNow();
    Platform.exit();
  }
}
