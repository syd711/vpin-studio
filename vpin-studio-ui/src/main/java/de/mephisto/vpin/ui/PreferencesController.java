package de.mephisto.vpin.ui;

import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.commons.utils.TransitionUtil;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.tables.MediaSupport;
import de.mephisto.vpin.ui.preferences.ClientSettingsPreferencesController;
import de.mephisto.vpin.ui.preferences.PreferenceType;
import de.mephisto.vpin.ui.preferences.PreferencesNavigation;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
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
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class PreferencesController extends SettingsSceneController implements Initializable, StudioEventListener {
  private final static Logger LOG = LoggerFactory.getLogger(PreferencesController.class);

  // Add a public no-args constructor
  public PreferencesController() {
  }

  /**
   * a singleton
   */
  public static PreferencesController instance;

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

  @FXML
  private TextField searchField;

  @FXML
  private Button searchClearBtn;

  private PreferencesNavigation navigation;

  private Node preferencesRoot;

  private PreferenceType dirtyPreferenceType = null;

  private String lastScreen = "preference-settings-cabinet.fxml";

  public static void markDirty(PreferenceType preferenceType) {
    if (instance != null) {
      instance.dirtyPreferenceType = preferenceType;
    }
  }

  public static void open() {
    if (instance == null) {
      try {
        FXMLLoader loader = new FXMLLoader(PreferencesController.class.getResource("scene-preferences.fxml"));
        loader.setResources(Messages.getBundle());
        Node preferencesRoot = loader.load();
        PreferencesController controller = loader.getController();
        preferencesRoot.setUserData(controller);
        preferencesRoot.addEventHandler(KeyEvent.ANY, ke -> {
          if (ke.getCode() == KeyCode.ESCAPE && !ke.isConsumed()) {
            instance.onClose(null);
          }
          else if (ke.getEventType() == KeyEvent.KEY_PRESSED && ke.isShortcutDown() && ke.getCode() == KeyCode.F) {
            instance.navigation.focusSearch();
          }
          // consume all other events, preventing them to bubble up
          ke.consume();
        });
        controller.preferencesRoot = preferencesRoot;

        instance = controller;
      }
      catch (IOException e) {
        LOG.error("Failed to load preferences: {}", e.getMessage(), e);
      }
    }
    instance.onOpen();
  }

  /**
   * The media pages of Standalone mode depend on the emulators, which may have changed since the navigation was built.
   */
  private void refreshMediaPages() {
    if (!Features.IS_STANDALONE) {
      return;
    }
    boolean mediaSupported = MediaSupport.isSupportedByAnyEmulator();
    for (String screen : List.of("preference-asset-sources.fxml", "preference-validators_screens.fxml", "preference-highscore_cards.fxml")) {
      navigation.find(screen).setEnabled(mediaSupported);
      if (!mediaSupported && screen.equals(lastScreen)) {
        lastScreen = "preference-settings-cabinet.fxml";
        navigation.select(lastScreen);
      }
    }
  }

  private void onOpen() {
    refreshMediaPages();
    switchNode(preferencesRoot);
    root.setOpacity(0);
    if (lastScreen != null) {
      loadScreen(lastScreen);
    }
    TransitionUtil.createInFader(root, UIDefaults.FADER_DURATION).play();
  }

  @FXML
  private void onClose(ActionEvent event) {
    closePreferences();
  }

  public void closePreferences() {
    FadeTransition outFader = TransitionUtil.createOutFader(root, UIDefaults.FADER_DURATION);
    outFader.setOnFinished(new EventHandler<ActionEvent>() {
      @Override
      public void handle(ActionEvent event) {
        switchNode(null);
      }
    });
    outFader.play();
    NavigationController.refreshControllerCache();

    if (dirtyPreferenceType != null) {
      PreferenceType preferenceType = dirtyPreferenceType;
      dirtyPreferenceType = null;
      EventManager.getInstance().notifyPreferenceChanged(preferenceType);
    }
  }

  @FXML
  private void onVersionLInk(ActionEvent event) {
    Dialogs.openUpdateInfoDialog(client.getSystemService().getVersion(), true);
  }

  public static void navigate(String preferenceType) {
    if (instance != null) {
      instance.load("preference-" + preferenceType + ".fxml");
    }
  }

  public static void open(String preferenceType) {
    open();
    Platform.runLater(() -> {
      instance.load("preference-" + preferenceType + ".fxml");
    });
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

    try {
      FXMLLoader loader = new FXMLLoader(ClientSettingsPreferencesController.class.getResource(screen));
      loader.setResources(Messages.getBundle());
      Node node = loader.load();
      // the page title is the navigation section of the page
      String sectionTitle = navigation.getSectionTitle(screen);
      if (sectionTitle != null && loader.getNamespace().get("preferenceTitle") instanceof Label titleLabel) {
        titleLabel.setText(sectionTitle);
      }
      preferencesMain.setCenter(node);
    }
    catch (Exception e) {
      LOG.error("Failed to loading settings view {}: {}", screen, e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    buildNavigation();
    navigation.select(lastScreen);

    versionLink.setText(Messages.get("studio.vpin_studio_version", Studio.getVersion()));
    versionLink.setStyle("-fx-font-size: 0.857em;-fx-font-color: " + ThemeColors.WARM_GRAY + ";");
    hostLabel.setText(System.getProperty("os.name"));

    Image image6 = new Image(Studio.class.getResourceAsStream("ko-fi.png"));
    ImageView view6 = new ImageView(image6);
    view6.setPreserveRatio(true);
    view6.setFitHeight(32);
    kofiLink.setGraphic(view6);

    EventManager.getInstance().addListener(this);
  }

  private void buildNavigation() {
    navigation = new PreferencesNavigation(navigationBox, navigationScroller, ClientSettingsPreferencesController.class, this::loadScreen);
    navigation.setSearchField(searchField, searchClearBtn);

    PreferencesNavigation.Section studio = navigation.section(Messages.get("preferences.nav.section.studio"));
    studio.item("preference-settings-cabinet.fxml", Messages.get("preferences.nav.cabinet"), "mdi2t-tablet");
    studio.item("preference-settings_client.fxml", Messages.get("preferences.nav.client"), "mdi2m-monitor");
    studio.item("preference-settings-server.fxml", Messages.get("preferences.nav.server"), "mdi2s-server");
    studio.item("preference-backups.fxml", Messages.get("preferences.nav.backups"), "mdi2h-history").setEnabled(Features.BACKUPS_ENABLED);
    studio.item("preference-webhooks.fxml", Messages.get("preferences.nav.integrations"), "mdi2l-link-variant").setEnabled(Features.WEBHOOKS_ENABLED);
    studio.item("preference-vr.fxml", Messages.get("preferences.nav.vr"), "mdi2v-virtual-reality");
    studio.item("preference-achievements.fxml", Messages.get("preferences.nav.achievements"), "mdi2s-star-outline");
    studio.item("preference-mcp.fxml", Messages.get("preferences.nav.mcp"), "mdi2r-robot-outline");
    studio.item("preference-vpxz.fxml", Messages.get("preferences.nav.vpxz"), "mdi2c-cellphone").setEnabled(Features.VPXZ_ENABLED);

    PreferencesNavigation.Section inGame = navigation.section(Messages.get("preferences.nav.section.ingame"));
    inGame.item("preference-inputs.fxml", Messages.get("preferences.nav.controller"), "mdi2g-gamepad-variant-outline");
    inGame.item("preference-overlay.fxml", Messages.get("preferences.nav.overlay"), "mdi2l-layers-outline").setEnabled(Features.OVERLAY_ENABLED);
    inGame.item("preference-pause-menu.fxml", Messages.get("preferences.nav.pause_menu"), "mdi2p-pause").setEnabled(Features.PAUSE_MENU_ENABLED);
    inGame.item("preference-notifications.fxml", Messages.get("preferences.nav.notifications"), "mdi2b-bell-outline").setEnabled(Features.NOTIFICATIONS_ENABLED);

    // the settings of the installed frontend
    FrontendType frontendType = client.getFrontendService().getFrontendType();
    String frontendName = null;
    String frontendScreen = null;
    String frontendLabel = null;
    if (frontendType.equals(FrontendType.Popper)) {
      frontendName = "PinUP Popper";
      frontendScreen = "preference-popper-settings.fxml";
      frontendLabel = "preferences.nav.popper";
    }
    else if (frontendType.equals(FrontendType.PinballX)) {
      frontendName = "PinballX";
      frontendScreen = "preference-pinballx-settings.fxml";
      frontendLabel = "preferences.nav.pinballx";
    }
    else if (frontendType.equals(FrontendType.PinballY)) {
      frontendName = "PinballY";
      frontendScreen = "preference-pinbally-settings.fxml";
      frontendLabel = "preferences.nav.pinbally";
    }
    if (frontendName != null) {
      PreferencesNavigation.Section frontend = navigation.section(Messages.get("preferences.nav.section.frontend", frontendName));
      frontend.item(frontendScreen, Messages.get(frontendLabel), "mdi2p-play-box-outline");
      frontend.item("preference-asset-sources.fxml", Messages.get("preferences.nav.media_sources"), "mdi2i-image-outline");
    }
    else {
      studio.item("preference-asset-sources.fxml", Messages.get("preferences.nav.media_sources"), "mdi2i-image-outline");
    }

    PreferencesNavigation.Section validators = navigation.section(Messages.get("preferences.nav.section.validators"));
    validators.item("preference-validators_screens.fxml", Messages.get("preferences.nav.validators_screens"), "mdi2c-checkbox-marked-outline");
    validators.item("preference-validators_vpx.fxml", Messages.get("preferences.nav.validators_tables"), "mdi2f-format-list-checks");
    validators.item("preference-validators_backglass.fxml", Messages.get("preferences.nav.validators_backglasses"), "mdi2i-image-frame");

    PreferencesNavigation.Section highscores = navigation.section(Messages.get("preferences.nav.section.highscores"));
    highscores.item("preference-highscore_cards.fxml", Messages.get("preferences.nav.highscore_cards"), "mdi2c-card-text-outline").setEnabled(Features.MEDIA_ENABLED);
    highscores.item("preference-highscores.fxml", Messages.get("preferences.nav.highscores"), "mdi2t-trophy-outline");
    highscores.item("preference-player_rankings.fxml", Messages.get("preferences.nav.rankings"), "mdi2p-podium");

    PreferencesNavigation.Section discord = navigation.section(Messages.get("preferences.nav.section.discord"));
    discord.item("preference-discord_bot.fxml", Messages.get("preferences.nav.discord_bot"), "mdi2r-robot-outline");
    discord.item("preference-discord_faq.fxml", Messages.get("preferences.nav.discord_faq"), "mdi2h-help-circle-outline");
    discord.item("preference-discord_client.fxml", Messages.get("preferences.nav.discord_client"), "mdi2m-message-outline");

    // these pages also have the plugin settings of VPX 10.9
    boolean vpx109 = Studio.client.getEmulatorService().getVpxGameEmulators().stream().anyMatch(GameEmulatorRepresentation::isB2SPluginEmulator);

    // DOF, DOFLinx and PinVol rely on Windows-only tools/APIs on the server (DirectOutput, DOFLinx.exe, PinVol.exe/NirCmd)
    PreferencesNavigation.Section tools = navigation.section(Messages.get("preferences.nav.section.tools"));
    tools.item("preference-backglass.fxml", Messages.get("preferences.nav.backglass_server"), "mdi2m-monitor-dashboard");
    tools.item("preference-dof.fxml", Messages.get("preferences.nav.dof"), "mdi2l-led-strip-variant").setEnabled(Studio.isServerWindows());
    tools.item("preference-doflinx.fxml", Messages.get("preferences.nav.doflinx"), "mdi2l-lightbulb-on-outline").setEnabled(Studio.isServerWindows());
    tools.item("preference-future-pinball.fxml", Messages.get("preferences.nav.future_pinball"), "mdi2g-gamepad-variant-outline").setEnabled(Studio.isServerWindows());
    tools.item("preference-dmd.fxml", Messages.get("preferences.nav.dmd"), "mdi2d-dots-grid").setEnabled(Features.DMD_DEVICE_INI || vpx109);
    tools.item("preference-mame.fxml", Messages.get("preferences.nav.mame"), "mdi2c-chip").setEnabled(Features.VPINMAME_OPTIONS || vpx109);
    tools.item("preference-pinemhi.fxml", Messages.get("preferences.nav.pinemhi"), "mdi2f-format-list-numbered").setEnabled(Features.NVRAM_PARSING_USE_PINEMHI);
    tools.item("preference-pinvol.fxml", Messages.get("preferences.nav.pinvol"), "mdi2v-volume-high").setEnabled(Studio.isServerWindows());

    PreferencesNavigation.Section services = navigation.section(Messages.get("preferences.nav.section.services"));
    services.item("preference-iscored.fxml", Messages.get("preferences.nav.iscored"), "mdi2s-scoreboard-outline");
    services.item("preference-vps.fxml", Messages.get("preferences.nav.vps"), "mdi2g-google-spreadsheet");
    services.item("preference-vpu.fxml", Messages.get("preferences.nav.vpu"), "mdi2w-web").setEnabled(Features.VP_UNIVERSE);
    services.item("preference-vpf.fxml", Messages.get("preferences.nav.vpf"), "mdi2f-forum-outline").setEnabled(Features.VP_FORUMS);
    services.item("preference-wovp.fxml", Messages.get("preferences.nav.wovp"), "mdi2e-earth");

    PreferencesNavigation.Section help = navigation.section(Messages.get("preferences.nav.section.help"));
    help.item("preference-shortcuts.fxml", Messages.get("preferences.nav.shortcuts"), "mdi2k-keyboard-outline");
    help.item("preference-support.fxml", Messages.get("preferences.nav.bug_report"), "mdi2b-bug-outline");
  }
}