package de.mephisto.vpin.app;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.fx.OverlayController;
import de.mephisto.vpin.commons.utils.LogFolderMigration;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.controller.GameController;
import de.mephisto.vpin.commons.utils.controller.GameControllerInputListener;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.preferences.OverlaySettings;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * A standalone Overlay window
 */
public class VPinStudioApp extends Application implements GameControllerInputListener {
  static {
    // before the Logger field: logback must not have opened the log files yet, "vpin-studio-menu" was the old rollover name
    LogFolderMigration.migrate("vpin-studio-app", "vpin-studio-menu");
  }

  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static void main(String[] args) {
    if (!LogFolderMigration.getMoved().isEmpty()) {
      LOG.info("Moved old log files into {}: {}", SystemInfo.LOGS, LogFolderMigration.getMoved());
    }
    launch(args);
  }

  @Override
  public void start(Stage overlayStage) {
    ServerFX.client = new VPinStudioClient("localhost");

    try {
      Platform.setImplicitExit(false);
      OverlaySettings overlaySettings = ServerFX.getOverlaySettings(false);
      Screen screen = ServerFX.resolveFxScreen(ServerFX.resolveOverlayMonitor(overlaySettings));
      Rectangle2D bounds = screen.getBounds();

      BorderPane root = new BorderPane();
      final Scene scene = new Scene(root, bounds.getWidth(), bounds.getHeight(), true, SceneAntialiasing.BALANCED);
      scene.setCursor(Cursor.NONE);

      overlayStage.setX(bounds.getMinX());
      overlayStage.setY(bounds.getMinY());

      overlayStage.setScene(scene);
      overlayStage.setFullScreenExitHint("");
      overlayStage.setAlwaysOnTop(true);
      overlayStage.setFullScreen(true);
      overlayStage.setTitle("VPin Studio Overlay");
      overlayStage.getScene().getStylesheets().add(ServerFX.class.getResource("stylesheet.css").toExternalForm());

      String designType = overlaySettings.getDesignType();
      String resource = ServerFX.resolveDashboard(designType, screen);
      FXMLLoader overlayLoader = new FXMLLoader(OverlayController.class.getResource(resource));
      overlayLoader.setResources(Messages.getBundle());
      Parent widgetRoot = overlayLoader.load();
      OverlayController controller = overlayLoader.getController();
      root.setCenter(widgetRoot);

      GameController.getInstance().addListener(this);

      overlayStage.show();
      controller.refreshData(overlaySettings, screen);
    }
    catch (Exception e) {
      LOG.error("Failed to launch VPin Studio App: " + e.getMessage(), e);
      WidgetFactory.showAlert(overlayStage, "Error", "Failed to launch VPin Studio App: " + e.getMessage());
      System.exit(-1);
    }

  }

  @Override
  public void controllerEvent(String name) {
    GameController.getInstance().removeListener(this);
    System.exit(0);
  }
}