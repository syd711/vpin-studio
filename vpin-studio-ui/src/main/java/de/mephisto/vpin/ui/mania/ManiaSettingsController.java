package de.mephisto.vpin.ui.mania;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.commons.utils.TransitionUtil;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.preferences.PreferenceChangeListener;
import de.mephisto.vpin.ui.HeaderResizeableController;
import de.mephisto.vpin.ui.SettingsSceneController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.mania.util.ManiaHelper;
import de.mephisto.vpin.ui.preferences.PreferencesNavigation;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.animation.FadeTransition;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class ManiaSettingsController extends SettingsSceneController implements Initializable, PreferenceChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(ManiaSettingsController.class);

  // Add a public no-args constructor
  public ManiaSettingsController() {
  }

  /**
   * a singleton
   */
  private static ManiaSettingsController instance;

  @FXML
  private Pane root;

  @FXML
  private Hyperlink versionLink;

  @FXML
  private Hyperlink kofiLink;

  @FXML
  private Label hostLabel;

  @FXML
  private BorderPane preferencesMain;

  @FXML
  private VBox navigationBox;

  @FXML
  private ScrollPane navigationScroller;

  private PreferencesNavigation navigation;
  private final List<PreferencesNavigation.Item> registeredItems = new ArrayList<>();

  private Node preferencesRoot;
  private static Node rootPane;

  private String lastScreen = "mania-account-settings.fxml";
  private static boolean open = false;
  private static ManiaSettingsController INSTANCE = null;

  public static void navigateTo(String id) {
    try {
      INSTANCE.load(id + ".fxml");
    }
    catch (Exception e) {
      LOG.error("Failed to navigate to: {}", id, e);
    }
  }

  /**
   * Opens the VPin Mania settings with the given screen, e.g. "mania-discord-settings.fxml".
   */
  public static void open(String screen) {
    if (open) {
      instance.load(screen);
      return;
    }
    if (instance != null) {
      instance.lastScreen = screen;
    }
    else {
      pendingScreen = screen;
    }
    HeaderResizeableController.toggleManiaView();
  }

  private static String pendingScreen;

  public static boolean toggle() {
    if (open) {
      switchNode(null);
    }
    else {
      if (instance == null) {
        try {
          FXMLLoader loader = new FXMLLoader(ManiaSettingsController.class.getResource("scene-mania-preferences.fxml"));
          loader.setResources(Messages.getBundle());
          Node preferencesRoot = loader.load();
          ManiaSettingsController controller = loader.getController();
          preferencesRoot.setUserData(controller);
          preferencesRoot.addEventHandler(KeyEvent.ANY, ke -> {
            if (ke.getCode() == KeyCode.ESCAPE && !ke.isConsumed()) {
              instance.onClose(null);
            }
            // consume all other events, preventing them to bubble up
            ke.consume();
          });
          controller.preferencesRoot = preferencesRoot;
          instance = controller;
        }
        catch (IOException e) {
          LOG.error("Failed to load preferences: " + e.getMessage(), e);
        }
      }
      instance.onOpen();
    }

    open = !open;
    return open;
  }

  private void onOpen() {
    switchNode(preferencesRoot);
    root.setOpacity(0);
    if (pendingScreen != null) {
      lastScreen = pendingScreen;
      pendingScreen = null;
    }
    load(lastScreen);
    TransitionUtil.createInFader(root, UIDefaults.FADER_DURATION).play();
  }

  @FXML
  private void onClose(ActionEvent event) {
    doClose();
  }

  private static void doClose() {
    FadeTransition outFader = TransitionUtil.createOutFader(rootPane, UIDefaults.FADER_DURATION);
    outFader.setOnFinished(new EventHandler<ActionEvent>() {
      @Override
      public void handle(ActionEvent event) {
        HeaderResizeableController.toggleManiaView();
      }
    });
    outFader.play();
    open = false;

  }

  @FXML
  private void onVersionLInk(ActionEvent event) {
    Dialogs.openUpdateInfoDialog(client.getSystemService().getVersion(), true);
  }

  @FXML
  private void onDiscordLink() {
    Studio.browse(UIDefaults.DISCORD_INVITE_LINK);
  }

  @FXML
  private void onKofiLink() {
    Studio.browse("https://ko-fi.com/syd711");
  }

  private void load(String screen) {
    navigation.select(screen);
    loadScreen(screen);
  }

  private void loadScreen(String screen) {
    lastScreen = screen;

    ManiaSettingsLoadProgressModel progressModel = new ManiaSettingsLoadProgressModel(screen);
    ProgressDialog.createProgressDialog(progressModel);
    ManiaSettingsData data = progressModel.getData();
    setRegistered(data.isRegistered());

    try {
      FXMLLoader loader = new FXMLLoader(ManiaSettingsController.class.getResource(screen));
      loader.setResources(Messages.getBundle());
      Node node = loader.load();
      Object controller = loader.getController();
      if (controller instanceof ManiaSettingsPage) {
        ((ManiaSettingsPage) controller).setData(data);
      }
      preferencesMain.setCenter(node);
    }
    catch (Exception e) {
      LOG.error("Failed to loading friends view: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    INSTANCE = this;

    client.getPreferenceService().addListener(this);
    navigation = new PreferencesNavigation(navigationBox, navigationScroller, ManiaSettingsController.class, this::loadScreen);
    PreferencesNavigation.Section cabinet = navigation.section(Messages.get("preferences.nav.section.mania_cabinet"));
    cabinet.item("mania-account-settings.fxml", Messages.get("preferences.nav.mania_account"), "mdi2t-tablet");
    registeredItems.add(cabinet.item("mania-privacy-settings.fxml", Messages.get("preferences.nav.mania_privacy"), "mdi2s-shield-lock-outline"));
    registeredItems.add(cabinet.item("mania-discord-settings.fxml", Messages.get("preferences.nav.mania_discord"), "mdi2m-message-outline"));
    setRegistered(ManiaHelper.isRegistered());
    navigation.select(lastScreen);

    versionLink.setText(Messages.get("studio.vpin_studio_version", Studio.getVersion()));
    versionLink.setStyle("-fx-font-size: 0.857em;-fx-font-color: " + ThemeColors.WARM_GRAY + ";");
    hostLabel.setText(System.getProperty("os.name"));

    Image image6 = new Image(Studio.class.getResourceAsStream("ko-fi.png"));
    ImageView view6 = new ImageView(image6);
    view6.setPreserveRatio(true);
    view6.setFitHeight(32);
    kofiLink.setGraphic(view6);
  }

  @Override
  public void preferencesChanged(String key, Object value) {
    if (PreferenceNames.MANIA_SETTINGS.equals(key)) {
      setRegistered(ManiaHelper.isRegistered());
    }
  }

  /**
   * The privacy and Discord settings are only available for a registered cabinet.
   */
  private void setRegistered(boolean registered) {
    registeredItems.forEach(item -> item.setEnabled(registered));
  }
}