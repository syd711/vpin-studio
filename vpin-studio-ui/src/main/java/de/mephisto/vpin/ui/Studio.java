package de.mephisto.vpin.ui;

import de.mephisto.vpin.ui.tables.VpmuSupport;
import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.fx.ConfirmationResult;
import de.mephisto.vpin.commons.utils.LogFolderMigration;
import de.mephisto.vpin.commons.utils.runtime.RuntimeUpdater;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.fx.apng.ApngImageLoaderFactory;
import de.mephisto.vpin.commons.utils.*;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.RestClient;
import de.mephisto.vpin.connectors.mania.VPinManiaClient;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientErrorHandler;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.mania.ManiaConfig;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.system.FeaturesInfo;
import de.mephisto.vpin.restclient.system.OperatingSystem;
import de.mephisto.vpin.restclient.system.SystemId;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.jobs.JobPoller;
import de.mephisto.vpin.commons.utils.network.MacAddressDetector;
import de.mephisto.vpin.ui.launcher.LauncherController;
import de.mephisto.vpin.ui.support.BugReportDialog;
import de.mephisto.vpin.ui.tables.ClearCacheProgressModel;
import de.mephisto.vpin.ui.tables.TableReloadProgressModel;
import de.mephisto.vpin.ui.tables.vbsedit.VBSManager;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FileMonitoringService;
import de.mephisto.vpin.ui.util.FxThreadWatchdog;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.WindowsFileAssociations;
import javafx.application.Application;
import javafx.application.HostServices;
import javafx.application.Platform;
import javafx.event.EventHandler;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonType;
import javafx.scene.image.Image;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.scene.shape.Rectangle;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.WindowEvent;
import net.sf.sevenzipjbinding.SevenZip;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StreamUtils;

import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class Studio extends Application {
  static {
    // before the Logger field: logback must not have opened the log files yet, macOS logs into OSLOG_PATH
    if (System.getProperty("OSLOG_PATH") == null) {
      LogFolderMigration.migrate("vpin-studio-ui");
    }
  }

  private final static Logger LOG = LoggerFactory.getLogger(Studio.class);
  private static final String MACOS_APP_NAME = "vpin-studio.app";

  /**
   * The static features activated, static for a simple access in code
   */
  public static FeaturesInfo Features;

  /**
   * The operating system the connected server is running on, static for a simple access in code
   */
  public static OperatingSystem ServerOS;

  public static Stage stage;

  public static VPinStudioClient client;
  public static VPinManiaClient maniaClient;

  public static HostServices hostServices;

  private static ServerSocket ss;
  private static final double SPLASH_CORNER_RADIUS = 6;
  private static Stage splash;
  private static SplashScreenController splashController;

  public static void main(String[] args) {
    if (!LogFolderMigration.getMoved().isEmpty()) {
      LOG.info("Moved old log files into {}: {}", SystemInfo.LOGS, LogFolderMigration.getMoved());
    }
    launch(args);
  }

  public static boolean isServerWindows() {
    return ServerOS == OperatingSystem.WINDOWS;
  }

  private static VPinStudioClientErrorHandler errorHandler;

  @Override
  public void start(Stage stage) throws IOException {
    try (InputStream banner = getClass().getResourceAsStream("/banner.txt")) {
      String txt = StreamUtils.copyToString(banner, StandardCharsets.UTF_8);
      LOG.info("\n" + txt);
    }

    Platform.setImplicitExit(false);

    // Set OS-specific system properties (e.g. MAC_WRITE_PATH) BEFORE anything that might rely on them, such as logging
    runOperatingSystemChecks();

    FxThreadWatchdog.start();

    // the client only updates its own runtime if it does not share it with the server, see RuntimeUpdater
    RuntimeUpdater.markAsClient();
    Thread runtimeCleanup = new Thread(RuntimeUpdater::cleanup, "Runtime Cleanup");
    runtimeCleanup.setDaemon(true);
    runtimeCleanup.start();

    // Initialize i18n locale from local settings BEFORE any UI or FXMLLoader usage
    if (StringUtils.isBlank(LocalUISettings.getString(LocalUISettings.LANGUAGE))) {
      // no language configured yet: fall back to the system locale, but only if a matching translation exists
      String systemLanguage = Locale.getDefault().getLanguage();
      if (Messages.resolveLocale(systemLanguage).getLanguage().equalsIgnoreCase(systemLanguage)) {
        Messages.setLanguage(systemLanguage);
      }
    }
    Messages.reload();
    RestClient.setLocale(Messages.getLocale());
    BugReportDialog.installAlertButton();

    runExtensionsInstallation();

    LOG.info("Studio Starting...");
    LOG.info("Locale: " + Locale.getDefault().getDisplayName());
    LOG.info("TimeZone: " + TimeZone.getDefault().getDisplayName());
    LOG.info("OS: " + System.getProperty("os.name"));
    try {
      ss = new ServerSocket(1044);
    }
    catch (IOException e) {
      LOG.error("Application already running!");
      WidgetFactory.showAlert(stage, Messages.get("dialog.another_vpin_studio_client_is_already_running"));
      System.exit(-1);
    }

    try {
      LOG.info("Creating splash screen...");
      splash = createSplash();
    }
    catch (Exception e) {
      LOG.error("Failed to create splash: " + e.getMessage(), e);
    }

    Studio.stage = stage;
    Studio.hostServices = getHostServices();

    StudioUpdatePreProcessing.execute();

    Studio.errorHandler = e -> {
      client.setErrorHandler(null);
      Platform.runLater(() -> {
        Studio.stage.close();
        NavigationController.refreshControllerCache();
        NavigationController.refreshViewCache();

        Studio.loadLauncher(createLauncherStage());
        WidgetFactory.showAlert(stage, Messages.get("dialog.server_connection_failed"), Messages.get("dialog.you_have_been_disconnected_from_the_server"));
      });
    };

    // offload connection logic so the splash screen can actually render
    new Thread(() -> {
      try {
        if (splashController != null) {
          splashController.setStatus(Messages.get("studio.splash.connecting_to_last_server"));
        }

        // The macOS client never has a server on the same machine: the stored connections are checked first there,
        // localhost (a development server) last.
        boolean localhostFirst = !OSUtil.isMac();
        if (localhostFirst) {
          if (splashController != null) {
            splashController.setStatus(Messages.get("studio.splash.checking_localhost"));
          }
          if (tryConnect(stage, "localhost")) {
            return;
          }
        }

        if (splashController != null) {
          splashController.setStatus(Messages.get("studio.splash.checking_connections"));
        }
        for (ConnectionEntry connection : new ConnectionProperties().getConnections()) {
          if (splashController != null) {
            splashController.setStatus(Messages.get("studio.splash.checking_connection", connection.getName()));
          }
          if (tryConnect(stage, connection.getIp())) {
            return;
          }
        }

        if (!localhostFirst && tryConnect(stage, "localhost")) {
          return;
        }

        //replace the OverlayFX client with the Studio one, the launcher uses it until a connection is chosen
        Studio.client = new VPinStudioClient("localhost");
        ServerFX.client = Studio.client;
        Platform.runLater(() -> loadLauncher(stage));
      }
      catch (Exception e) {
        LOG.error("Failed to initialize server connection: " + e.getMessage(), e);
        Platform.runLater(() -> loadLauncher(stage));
      }
    }, "Studio Connection Initializer").start();
  }

  /**
   * Loads the Studio for the given host if a server answers there. The version is checked first, so that
   * unreachable hosts only cost one request and no error logs.
   */
  private static boolean tryConnect(Stage stage, String host) {
    VPinStudioClient candidate = new VPinStudioClient(host);
    String version = candidate.getSystemService().getVersion();
    if (StringUtils.isEmpty(version)) {
      return false;
    }
    // loadStudio sets the client, features and server OS
    Platform.runLater(() -> loadStudio(stage, candidate));
    return true;
  }

  private static OperatingSystem resolveServerOS(VPinStudioClient c) {
    SystemId systemId = c.getSystemService().getSystemId();
    // legacy or unreachable servers provide no system id, these are Windows systems
    if (systemId == null || systemId.getOperatingSystem() == null) {
      return OperatingSystem.WINDOWS;
    }
    return systemId.getOperatingSystem();
  }

  /**
   * Releases the single-instance lock (port 1044) so a freshly-launched instance
   * can acquire it immediately. Must be called before spawning a replacement process.
   */
  public static void releaseInstanceLock() {
    if (ss != null) {
      try {
        ss.close();
      }
      catch (IOException e) {
        LOG.error("Failed to release instance lock: " + e.getMessage(), e);
      }
    }
  }

  private void runOperatingSystemChecks() {
    if (OSUtil.isMac()) {
      //Get location where JAR was launched from
      System.setProperty("MAC_JAR_PATH", this.getClass().getProtectionDomain().getCodeSource().getLocation().toString());
      int endOfPath = System.getProperty("MAC_JAR_PATH").toLowerCase().indexOf(MACOS_APP_NAME) + MACOS_APP_NAME.length();
      String APP_Substring = System.getProperty("MAC_JAR_PATH").substring(5, endOfPath);

      //Get Application Paths
      System.setProperty("MAC_APP_PATH", APP_Substring);

      //Update to where jar is actually from and for updating
      System.setProperty("MAC_JAR_PATH", System.getProperty("MAC_APP_PATH") + "/Contents/app");

      //Set path for writing stuff
      System.setProperty("MAC_WRITE_PATH", System.getProperty("user.home") + "/Library/Application Support/VPin-Studio/");
    }
  }

  public static Stage createLauncherStage() {
    return new Stage(StageStyle.TRANSPARENT);
  }

  private void runExtensionsInstallation() {
    // install our APNGImageLoader
    ApngImageLoaderFactory.install();
  }

  public static HostServices getStudioHostServices() {
    return hostServices;
  }

  public static void loadLauncher(Stage stage) {
    LOG.info("load launcher...");
    try {
      if (splash != null) {
        splash.hide();
      }

      Studio.stage = stage;
      Rectangle2D screenBounds = Screen.getPrimary().getBounds();
      FXMLLoader loader = new FXMLLoader(LauncherController.class.getResource("scene-launcher.fxml"));
      loader.setResources(Messages.getBundle());
      Parent root = loader.load();
      WidgetFactory.applyClientStyle(root);

      Scene scene = new Scene(root);
      scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
      stage.setTitle(Messages.get("studio.launcher.title"));
      if (!OSUtil.isMac()) {//Let MacOS handle this to use dynamic icons
        stage.getIcons().add(new Image(Studio.class.getResourceAsStream("logo-64.png")));
      }
      stage.setScene(scene);
      stage.initStyle(StageStyle.TRANSPARENT);
      stage.setX((screenBounds.getWidth() / 2) - (880 / 2));
      stage.setY((screenBounds.getHeight() / 2) - (520 / 2));

      LauncherController controller = loader.getController();
      controller.setStage(stage);
      stage.show();
    }
    catch (IOException e) {
      LOG.error("Failed to load launcher: " + e.getMessage(), e);
    }
  }

  public static void loadStudio(Stage stage, VPinStudioClient client) {
    LOG.info("Launching Studio...");
    try {
      if (splashController != null) {
        splashController.setStatus(Messages.get("studio.splash.initializing_application"));
      }

      try {
        if (splashController != null) {
          splashController.setStatus(Messages.get("studio.splash.checking_sevenzip_binaries"));
        }
        File sevenZipTempFolder = new File(System.getProperty("java.io.tmpdir"), "sevenZip/");
        if (!sevenZipTempFolder.exists()) {
          sevenZipTempFolder.mkdirs();
        }
        if (!SevenZip.isInitializedSuccessfully()) {
          SevenZip.initSevenZipFromPlatformJAR(sevenZipTempFolder);
          LOG.info("Installed sevenZip");
        }
      }
      catch (Exception e) {
        LOG.error("Failed to initialize SevenZip (.rar support): " + e.getMessage(), e);
      }

      if (splash == null) {
        splash = createSplash();
      }

      //replace the OverlayFX client with the Studio one
      Studio.client = client;
      Studio.Features = client.getSystemService().getFeatures();
      VpmuSupport.loadRomSets();
      Studio.ServerOS = resolveServerOS(client);
      ServerFX.client = Studio.client;

      stage.setOnCloseRequest(new EventHandler<WindowEvent>() {
        @Override
        public void handle(WindowEvent event) {
          if (!exit()) {
            event.consume();
          }
        }
      });

      // run later to let the splash render properly
      JFXFuture.runAsync(() -> {
            if (splashController != null) {
              splashController.setStatus(Messages.get("studio.splash.fetching_data_from_server"));
            }
            //force pre-caching, this way, the table overview does not need to execute single GET requests
            new Thread(() -> {
              Studio.client.getVpsService().invalidateAll();
              LOG.info("Pre-cached VPS tables");
            }, "Pre-cached VPS tables Thread").start();

            // Store the MAC address of remote cabinets, so that WOL is available when they are asleep.
            // This must happen here, as stored connections are auto-connected without showing the launcher.
            final String host = client.getHost();
            new Thread(() -> {
              try {
                // servers since 6.0.5 report the MAC of the adapter we reached them on, ARP is the fallback
                // (it does not work on macOS for all setups and not across subnets)
                SystemId systemId = client.getSystemService().getSystemId();
                String macAddress = systemId != null && !StringUtils.isEmpty(systemId.getMacAddress())
                    ? systemId.getMacAddress() : MacAddressDetector.detect(host);
                new ConnectionProperties().updateMacAddress(host, macAddress);
              }
              catch (Exception e) {
                LOG.error("Failed to update MAC address for {}: {}", host, e.getMessage(), e);
              }
            }, "MAC Address Detection Thread").start();

            createManiaClient();

            // reinitialize a new EventManager each time application starts
            EventManager.initialize();
          })
          .thenLater(() -> {
            Studio.stage = stage;

            List<Integer> unknownGameIds = client.getGameService().getUnknownGameIds();
            if (unknownGameIds != null && !unknownGameIds.isEmpty()) {
              if (splashController != null) {
                splashController.setStatus(Messages.get("studio.splash.scanning_for_table_changes"));
              }
              LOG.info("Initial scan of " + unknownGameIds.size() + " unknown tables.");
              ProgressDialog.createProgressDialog(new TableReloadProgressModel(unknownGameIds));
              ProgressDialog.createProgressDialog(ClearCacheProgressModel.getReloadGamesClearCacheModel(false));
            }

            if (splashController != null) {
              splashController.setStatus(Messages.get("studio.splash.loading_preferences"));
            }
            UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
            client.getGameService().setIgnoredEmulatorIds(uiSettings.getIgnoredEmulatorIds());

            if (StringUtils.isNotBlank(uiSettings.getLanguage())) {
              Messages.setLanguage(uiSettings.getLanguage());
            }
            else {
              // no language chosen on the server yet (fresh install): keep the OS-locale
              // language already resolved at startup and persist it as the explicit choice
              uiSettings.setLanguage(Messages.getLanguageTag());
              try {
                client.getPreferenceService().setJsonPreference(uiSettings, true);
              }
              catch (Exception e) {
                LOG.error("Failed to persist auto-detected language preference: {}", e.getMessage(), e);
              }
            }
            RestClient.setLocale(Messages.getLocale());

            Rectangle2D screenBounds = Screen.getPrimary().getBounds();

            if (screenBounds.getWidth() > screenBounds.getHeight()) {
              LOG.info("Window Mode: Landscape");
            }
            else {
              LOG.info("Window Mode: Portrait");
            }

            if (splashController != null) {
              splashController.setStatus(Messages.get("studio.splash.building_user_interface"));
            }
            FXMLLoader loader = new FXMLLoader(Studio.class.getResource("scene-root.fxml"));
            loader.setResources(Messages.getBundle());
            Parent root = null;
            try {
              root = loader.load();
            }
            catch (IOException e) {
              LOG.error("Failed to load Studio: {}", e.getMessage(), e);
              return;
            }

            WidgetFactory.applyClientStyle(root);

            Rectangle position = LocalUISettings.getPosition();

            Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
            double width = bounds.getWidth() - (bounds.getWidth() * 10 / 100);
            double height = bounds.getHeight() - (bounds.getHeight() * 10 / 100);
            if (position.getWidth() > 800 && position.getHeight() > 600) {
              width = position.getWidth();
              height = position.getHeight();
            }
            Scene scene = new Scene(root, width, height, javafx.scene.paint.Color.TRANSPARENT);
            if (!OSUtil.isMac()) {//Let MacOS handle this to use dynamic icons
              stage.getIcons().add(new Image(Objects.requireNonNull(Studio.class.getResourceAsStream("logo-128.png"))));
            }
            stage.setScene(scene);
            stage.setMinWidth(1100); // below NavigationController.OVERLAY_THRESHOLD, the navigation collapses there
            stage.setMinHeight(700);
            stage.setResizable(true);
            stage.initStyle(StageStyle.TRANSPARENT);

            if (position.getX() != -1 && WidgetFactory.isOnScreen(position)) {
              stage.setX(position.getX());
              stage.setY(position.getY());
            }
            else {
              stage.setX((screenBounds.getWidth() / 2) - (width / 2));
              stage.setY((screenBounds.getHeight() / 2) - (height / 2));
            }

            // ResizeHelper.addResizeListener(stage);
            FXResizeHelper.install(stage, 30, 6);

            // OLE use event bubbling, from most specific node up to windows
            //scene.addEventFilter(KeyEvent.KEY_PRESSED, new StudioKeyEventHandler(stage));
            scene.addEventHandler(KeyEvent.KEY_PRESSED, new StudioKeyEventHandler(stage));

            client.setErrorHandler(errorHandler);
            stage.show();
            // Windows Snap, Win + Arrow keys and Snap Layouts for the custom title bar
            FXResizeHelper.enableNativeWindowManagement(stage);
            if (splash != null) {
              splash.hide();
            }

            //launch VPSMonitor
            if (splashController != null) {
              splashController.setStatus(Messages.get("studio.splash.finalizing_startup"));
            }
            VBSManager.getInstance();
          })
          .onErrorLater(ex -> LOG.error("Failed to load Studio UI: {}", ex.getMessage(), ex));
    }
    catch (Exception e) {
      LOG.error("Failed to load Studio: " + e.getMessage(), e);
    }
  }

  private static Stage createSplash() throws Exception {
    LOG.info("Load FXML for splash screen...");
    FXMLLoader loader = new FXMLLoader(SplashScreenController.class.getResource("scene-splash.fxml"));
    loader.setResources(Messages.getBundle());
    StackPane root = loader.load();
    splashController = loader.getController();

    double imgWidth = 800, imgHeight = 534;
    try (InputStream imgStream = Studio.class.getResourceAsStream(SplashScreenController.randomImage())) {
      Image image = new Image(imgStream);
      splashController.setImage(image);
      if (image.getWidth() > 0) { // Ensure image loaded successfully before using its dimensions
        imgWidth = image.getWidth();
        imgHeight = image.getHeight();
      }
    }

    // rounded corners: transparent scene, root clipped to a rounded rectangle
    Rectangle clip = new Rectangle(imgWidth, imgHeight);
    clip.setArcWidth(SPLASH_CORNER_RADIUS * 2);
    clip.setArcHeight(SPLASH_CORNER_RADIUS * 2);
    root.setClip(clip);
    root.setBackground(new Background(new BackgroundFill(Paint.valueOf(ThemeColors.CARD_BACKGROUND), new CornerRadii(SPLASH_CORNER_RADIUS), null)));

    Scene scene = new Scene(root, imgWidth, imgHeight, Color.TRANSPARENT);
    Rectangle2D screenBounds = Screen.getPrimary().getBounds();

    Stage stage = new Stage(StageStyle.TRANSPARENT);
    //stage.setAlwaysOnTop(true); // Ensure splash screen is always on top
    if (!OSUtil.isMac()) {//Let MacOS handle this to use dynamic icons
      stage.getIcons().add(new Image(Objects.requireNonNull(Studio.class.getResourceAsStream("logo-64.png"))));
    }
    stage.setScene(scene);
    stage.setX((screenBounds.getWidth() / 2) - (imgWidth / 2));
    stage.setY((screenBounds.getHeight() / 2) - (imgHeight / 2));
    stage.setResizable(false);
    LOG.info("stage.show for splash screen...");
    stage.show();
    return stage;
  }

  private static void createManiaClient() {
    try {
      if (Features.MANIA_ENABLED) {
        ManiaConfig config = Studio.client.getManiaService().getConfig();

        Studio.maniaClient = new VPinManiaClient(config.getUrl(), null);
        ServerFX.maniaClient = Studio.maniaClient;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to create mania client: " + e.getMessage());
      Features.MANIA_ENABLED = false;
    }
  }

  public static String getVersion() {
    try {
      final Properties properties = new Properties();
      InputStream resourceAsStream = Studio.class.getClassLoader().getResourceAsStream("version.properties");
      properties.load(resourceAsStream);
      resourceAsStream.close();
      return properties.getProperty("vpin.studio.version");
    }
    catch (IOException e) {
      LOG.error("Failed to read version number: " + e.getMessage(), e);
    }
    return null;
  }

  public static void browse(@Nullable String url) {
    if (!StringUtils.isEmpty(url)) {
      String osName = System.getProperty("os.name");
      if (osName.contains("Windows")) {
        if(url.startsWith("http")) {
          Desktop desktop = Desktop.isDesktopSupported() ? Desktop.getDesktop() : null;
          if (desktop != null && desktop.isSupported(Desktop.Action.BROWSE)) {
            try {
              desktop.browse(new URI(url));
            }
            catch (Exception e) {
              LOG.error("Failed to open macOS file: " + e.getMessage(), e);
            }
          }
        }
        else {
          try {
            new ProcessBuilder("cmd", "/c", "start", "", url).start();
          }
          catch (IOException e) {
            LOG.error("Browse failed: {}", e.getMessage());
          }
        }
      }
      else if (osName.toLowerCase().contains("mac")) {
        Desktop desktop = Desktop.isDesktopSupported() ? Desktop.getDesktop() : null;
        if (desktop != null && desktop.isSupported(Desktop.Action.BROWSE)) {
          try {
            desktop.browse(new URI(url));
          }
          catch (Exception e) {
            LOG.error("Failed to open macOS file: " + e.getMessage(), e);
          }
        }
      }
      else if (osName.toLowerCase().contains("nux")) {
        try {
          Runtime.getRuntime().exec(new String[]{"xdg-open", url});
        }
        catch (IOException e) {
          LOG.error("Error opening browser: " + e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_opening_browser", e.getMessage()));
        }
      }
      else {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_determine_operating_system_for_name", String.valueOf(osName)));
      }
    }
  }

  public static boolean open(@Nullable File file) {
    if (file != null && file.exists()) {
      String osName = System.getProperty("os.name");
      if (osName.contains("Windows")) {
        try {
          new ProcessBuilder("cmd", "/c", "start", "", file.getAbsolutePath()).start();
        }
        catch (IOException e) {
          LOG.error("Open failed: {}", e.getMessage());
          return false;
        }
        return true;
      }
      else {
        Desktop desktop = Desktop.isDesktopSupported() ? Desktop.getDesktop() : null;
        if (desktop != null && desktop.isSupported(Desktop.Action.OPEN)) {
          try {
            desktop.open(file);
            return true;
          }
          catch (Exception e) {
            LOG.error("Failed to open {} file: {}", osName, e.getMessage(), e);
          }
        }
      }

    }
    return false;
  }


  /**
   * Opens a table file (.ini, .res, .pov, VR .ini) of the server with the external editor, saving it there pushes the
   * changes back to the server.
   */
  public static boolean editGameFile(@NonNull GameRepresentation game, @NonNull String filePath) throws Exception {
    if (game.isIniShared() && filePath.equals(game.getIniPath())) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.ini_shared_edit", FilenameUtils.getName(filePath.replace('\\', '/'))),
          Messages.get("dialog.ini_shared_edit_help"));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        return false;
      }
    }
    TextEditorFile textEditorFile = new TextEditorFile(TextEditorFileTypes.LOCAL_GAME_FILE);
    textEditorFile.setFileId(String.valueOf(game.getId()));
    textEditorFile.setPath(filePath);
    TextEditorFile loaded = client.getTextEditorService().getText(textEditorFile);
    String fileName = FilenameUtils.getName(filePath.replace('\\', '/'));
    if (FileMonitoringService.getInstance().openExternal(loaded, game.getId(), fileName) == null) {
      LOG.info("No external editor could be started for {}, using the Studio editor", fileName);
      if (Dialogs.openTextEditor(textEditorFile, fileName)) {
        EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
      }
    }
    return true;
  }

  /**
   * File types whose default action ("open") runs them instead of opening them in an editor.
   */
  private static final Set<String> SCRIPT_EXTENSIONS = Set.of("vbs", "vbe", "js", "jse", "wsf", "wsh", "bat", "cmd", "ps1", "hta", "exe", "com", "lnk");
  /**
   * Text file types that are associated with a text editor on Windows.
   */
  private static final Set<String> TEXT_EXTENSIONS = Set.of("txt", "ini", "cfg", "log", "xml", "json", "md", "csv", "properties");

  /**
   * Opens the file with the text editor of the OS.
   * On Windows text files and scripts whose type is associated with an editor (e.g. .vbs → VS Code) are opened with
   * that program. Scripts that would be executed and files without a text association are opened with their "edit"
   * verb, Notepad as fallback.
   *
   * @return true if an editor was started
   */
  public static boolean edit(@Nullable File file) {
    return edit(file, true);
  }

  /**
   * @param showErrors false if the caller handles a failed start itself (e.g. with the Studio editor as fallback)
   * @return true if an editor was started
   */
  public static boolean edit(@Nullable File file, boolean showErrors) {
    if (file == null || !file.exists()) {
      return false;
    }
    String osName = System.getProperty("os.name");
    if (osName.contains("Windows")) {
      String extension = FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT);
      boolean openWithAssociation = SCRIPT_EXTENSIONS.contains(extension)
          ? WindowsFileAssociations.isOpenedByProgram(extension)
          : TEXT_EXTENSIONS.contains(extension);
      if (openWithAssociation) {
        try {
          new ProcessBuilder("cmd", "/c", "start", "", file.getAbsolutePath()).start();
          return true;
        }
        catch (IOException e) {
          LOG.error("Open failed: {}", e.getMessage());
        }
      }
      try {
        Desktop desktop = Desktop.isDesktopSupported() ? Desktop.getDesktop() : null;
        if (desktop != null && desktop.isSupported(Desktop.Action.EDIT)) {
          desktop.edit(file);
          return true;
        }
      }
      catch (Exception e) {
        LOG.info("No edit action registered for {}, using Notepad: {}", file.getName(), e.getMessage());
      }
      try {
        new ProcessBuilder("notepad.exe", file.getAbsolutePath()).start();
        return true;
      }
      catch (IOException e) {
        LOG.error("Starting Notepad failed: {}", e.getMessage());
      }
    }
    else if (osName.toLowerCase().contains("mac")) {
      try {
        Runtime.getRuntime().exec(new String[]{"/usr/bin/open", "-t", file.getAbsolutePath()});
        return true;
      }
      catch (IOException e) {
        LOG.error("Error opening editor: " + e.getMessage(), e);
        if (showErrors) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_opening_browser", e.getMessage()));
        }
      }
    }
    else if (osName.toLowerCase().contains("nux")) {
      try {
        Runtime.getRuntime().exec(new String[]{"xdg-open", file.getAbsolutePath()});
        return true;
      }
      catch (IOException e) {
        LOG.error("Error opening editor: " + e.getMessage(), e);
        if (showErrors) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_opening_browser", e.getMessage()));
        }
      }
    }
    else if (showErrors) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_determine_operating_system_for_name", String.valueOf(osName)));
    }
    return false;
  }

  public static boolean exit() {
    try {
      UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
      ServerSettings serverSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
      boolean launchFrontendOnExit = serverSettings.isLaunchPopperOnExit();

      if (!launchFrontendOnExit && !uiSettings.isHideFrontendLaunchQuestion()) {
        Frontend frontend = Studio.client.getFrontendService().getFrontendCached();
        ConfirmationResult confirmationResult = WidgetFactory.showConfirmationWithCheckbox(stage, Messages.get("dialog.exit_and_launch", frontend.getName()), Messages.get("dialog.exit_and_launch", frontend.getName()), Messages.get("dialog.exit"), Messages.get("dialog.select_the_checkbox_below_if_you_do"), null, Messages.get("dialog.do_not_show_again"), false);
        if (confirmationResult.isCancelClicked()) {
          return false;
        }

        if (confirmationResult.isOkClicked()) {
          new Thread(() -> {
            client.getFrontendService().restartFrontend();
          }).start();
        }

        if (confirmationResult.isChecked()) {
          uiSettings.setHideFrontendLaunchQuestion(true);
          client.getPreferenceService().setJsonPreference(uiSettings);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Shutdown failed, continue to exit... {}", e.getMessage());
    }

    AtomicBoolean polling = new AtomicBoolean(false);
    try {
      final ExecutorService executor = Executors.newFixedThreadPool(1);
      final Future<?> future = executor.submit(() -> {
        client.getSystemService().setMaintenanceMode(false);
        polling.set(JobPoller.getInstance().isPolling());
      });
      future.get(2000, TimeUnit.MILLISECONDS);
      executor.shutdownNow();
    }
    catch (Exception e) {
      //ignore
    }


    if (polling.get()) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.jobs_running"), Messages.get("dialog.there_are_still_jobs_running"), Messages.get("dialog.these_jobs_will_continue_after_quitting"), Messages.get("dialog.got_it_exit_vpin_studio"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        System.exit(0);
      }
    }
    else {
      System.exit(0);
    }
    return true;
  }
}