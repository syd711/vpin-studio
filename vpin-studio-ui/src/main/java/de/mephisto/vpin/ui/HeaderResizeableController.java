package de.mephisto.vpin.ui;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.commons.utils.FXResizeHelper;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.representations.PreferenceEntryRepresentation;
import de.mephisto.vpin.ui.mania.ManiaSettingsController;
import de.mephisto.vpin.ui.mania.util.ManiaHelper;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.util.AvatarFactory;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.control.MenuButton;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ToggleGroup;
import javafx.util.Duration;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.net.URL;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class HeaderResizeableController implements Initializable, StudioEventListener {
  private static final PseudoClass MAXIMIZED = PseudoClass.getPseudoClass("maximized");
  private final static Logger LOG = LoggerFactory.getLogger(HeaderResizeableController.class);
  private final Debouncer debouncer = new Debouncer();

  @FXML
  private Button maximizeBtn;

  @FXML
  private Button minimizeBtn;

  @FXML
  private Button maniaOpenBtn;

  @FXML
  private Button maniaBtn;

  @FXML
  private Label maniaIconLabel;

  @FXML
  private MenuButton playerSwitchBtn;

  /** the cabinet can switch the active player too (key, pause menu), there is no push channel from the server */
  private static final int ACTIVE_PLAYER_POLL_SECONDS = 10;
  private static final double PLAYER_AVATAR_SIZE = 18;

  private final Map<String, Image> avatarCache = new HashMap<>();
  private long shownActivePlayerId = -1;
  private boolean playersLoading = false;

  @FXML
  private Label titleLabel;

  @FXML
  private BorderPane header;

  private static MouseEvent event;
  private static Button FRIENDS_BTN;

  @FXML
  private void onMouseClick(MouseEvent e) {
    // a double click on a title bar control (e.g. the player selector) does not maximize the window
    if (e.getClickCount() == 2 && !FXResizeHelper.isOnButton(e.getPickResult().getIntersectedNode())) {
      FXResizeHelper helper = (FXResizeHelper) getStage().getUserData();
      boolean isMaximize = helper.switchWindowedMode(e);
      refreshWindowMaximizedState(isMaximize);
    }
  }

  @FXML
  private void onManiaOpen() {
    Studio.browse("https://app.vpin-mania.net");
  }

  @FXML
  private void onMania() {
    if (ToolbarController.newVersion != null) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.update", String.valueOf(ToolbarController.newVersion)), Messages.get("dialog.you_need_the_latest_vpin_studio_version"), null, Messages.get("dialog.update_2"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        Dialogs.openUpdateDialog();
      }
      return;
    }

    // the check requests the cabinet from VPin Mania, so it must not block the UI
    maniaBtn.setDisable(true);
    JFXFuture.supplyAsync(ManiaHelper::isRegistered)
        .thenAcceptLater(registered -> {
          maniaBtn.setDisable(false);
          openMania(registered);
        })
        .onErrorLater(e -> {
          LOG.error("VPin Mania registration check failed: {}", e.getMessage(), e);
          maniaBtn.setDisable(false);
        });
  }

  private void openMania(boolean registered) {
    if (!registered) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.registration_required"), Messages.get("dialog.you_need_to_register_your_cabinet_for"), null, Messages.get("dialog.register_cabinet"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        boolean register = ManiaHelper.register();
        if (register) {
          toggleManiaView();
        }
      }
      return;
    }

    Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
    if (cabinet != null) {
      toggleManiaView();
    }
  }

  public static void toggleManiaView() {
    boolean open = ManiaSettingsController.toggle();
    if (open) {
      if (!FRIENDS_BTN.getStyleClass().contains("bar-button-selected")) {
        FRIENDS_BTN.getStyleClass().add("bar-button-selected");
      }
    }
    else {
      FRIENDS_BTN.getStyleClass().remove("bar-button-selected");
    }
  }

  private Stage getStage() {
    if (header.getScene() != null) {
      return (Stage) header.getScene().getWindow();
    }
    return null;
  }

  @FXML
  private void onCloseClick() {
    Studio.exit();
  }

  @FXML
  private void onDragDone() {
    if (titleLabel.getText() != null && !titleLabel.getText().contains("Launcher")) {
      debouncer.debounce("position", () -> {
        int y = (int) getStage().getY();
        int x = (int) getStage().getX();
        int width = (int) getStage().getWidth();
        int height = (int) getStage().getHeight();
        if (width > 0 && height > 0) {
          LocalUISettings.saveLocation(x, y, width, height);
        }
      }, 500);
    }
  }

  @FXML
  private void onMaximize() {
    FXResizeHelper helper = (FXResizeHelper) getStage().getUserData();
    boolean isMaximize = helper.switchWindowedMode(event);
    refreshWindowMaximizedState(isMaximize);
  }

  private void refreshWindowMaximizedState(boolean isMaximized) {
    FontIcon icon = WidgetFactory.createIcon(isMaximized ? "mdi2w-window-restore" : "mdi2w-window-maximize");
    icon.setIconSize(16);
    maximizeBtn.setGraphic(icon);

    header.pseudoClassStateChanged(MAXIMIZED, isMaximized);
    if (header.getScene() != null && header.getScene().getRoot() != null) {
      header.getScene().getRoot().pseudoClassStateChanged(MAXIMIZED, isMaximized);
    }
  }

  @FXML
  private void onHideClick() {
    getStage().setIconified(true);
  }

  //------------------------------------------- Player switcher -------------------------------------------------------

  @Override
  public void playersChanged() {
    refreshPlayers(false);
  }

  @Override
  public void activePlayerChanged(PlayerRepresentation activePlayer) {
    long id = activePlayer != null ? activePlayer.getId() : -1;
    if (id != shownActivePlayerId) {
      // switched in another view, the event was fired already
      shownActivePlayerId = id;
      refreshPlayers(false);
    }
  }

  /**
   * Loads the players and the active player, the switcher is only shown with two or more players.
   *
   * @param notify fire the active player event if the active player has changed
   */
  private void refreshPlayers(boolean notify) {
    if (playersLoading) {
      return;
    }
    playersLoading = true;
    JFXFuture.supplyAsync(() -> {
      List<PlayerRepresentation> players = new ArrayList<>(client.getPlayerService().getPlayers());
      PlayerRepresentation active = client.getPlayerService().getActivePlayer();
      Map<Long, Image> avatars = new HashMap<>();
      for (PlayerRepresentation p : players) {
        avatars.put(p.getId(), loadAvatar(p));
      }
      return new Object[]{players, active, avatars};
    }).thenAcceptLater(result -> {
      playersLoading = false;
      @SuppressWarnings("unchecked") List<PlayerRepresentation> players = (List<PlayerRepresentation>) result[0];
      PlayerRepresentation active = (PlayerRepresentation) result[1];
      @SuppressWarnings("unchecked") Map<Long, Image> avatars = (Map<Long, Image>) result[2];
      applyPlayers(players, active, avatars);
      long activeId = active != null ? active.getId() : -1;
      if (activeId != shownActivePlayerId) {
        shownActivePlayerId = activeId;
        if (notify) {
          EventManager.getInstance().notifyActivePlayerChanged(active);
        }
      }
    }).onErrorLater(e -> {
      playersLoading = false;
      LOG.warn("Failed to load the players for the player switcher: {}", e.getMessage());
    });
  }

  private void applyPlayers(List<PlayerRepresentation> players, PlayerRepresentation active, Map<Long, Image> avatars) {
    playerSwitchBtn.setVisible(players.size() > 1 && active != null);
    playerSwitchBtn.getItems().clear();
    if (!playerSwitchBtn.isVisible()) {
      return;
    }
    playerSwitchBtn.setText(displayName(active));
    playerSwitchBtn.setGraphic(createAvatarView(avatars.get(active.getId())));

    ToggleGroup group = new ToggleGroup();
    for (PlayerRepresentation player : players) {
      RadioMenuItem item = new RadioMenuItem(displayName(player));
      item.setToggleGroup(group);
      item.setGraphic(createAvatarView(avatars.get(player.getId())));
      item.setSelected(player.getId() == active.getId());
      item.setOnAction(e -> switchTo(player));
      playerSwitchBtn.getItems().add(item);
    }
  }

  private void switchTo(PlayerRepresentation player) {
    JFXFuture.supplyAsync(() -> client.getPlayerService().setActivePlayer(player.getId()))
        .thenAcceptLater(active -> refreshPlayers(true))
        .onErrorLater(e -> {
          LOG.error("Failed to switch the active player: {}", e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("header_resizeable.active_player_switch_failed"), e.getMessage());
        });
  }

  /**
   * Only polls while the window is used, gaining the focus checks the active player anyway.
   */
  private void pollActivePlayer() {
    Stage stage = getStage();
    if (stage != null && stage.isFocused() && playerSwitchBtn.isVisible()) {
      checkActivePlayer();
    }
  }

  /**
   * Reloads the switcher only if the active player has changed.
   */
  private void checkActivePlayer() {
    if (playersLoading) {
      return;
    }
    JFXFuture.supplyAsync(() -> {
      PlayerRepresentation active = client.getPlayerService().getActivePlayer();
      return active != null ? active.getId() : -1L;
    }).thenAcceptLater(id -> {
      if (id != shownActivePlayerId) {
        refreshPlayers(true);
      }
    }).onErrorLater(e -> LOG.debug("Active player check failed: {}", e.getMessage()));
  }

  private Image loadAvatar(PlayerRepresentation player) {
    if (player.getAvatar() == null || player.getAvatar().getUuid() == null) {
      return null;
    }
    String uuid = player.getAvatar().getUuid();
    synchronized (avatarCache) {
      if (avatarCache.containsKey(uuid)) {
        return avatarCache.get(uuid);
      }
    }
    Image image = null;
    try {
      ByteArrayInputStream in = client.getAssetService().getAsset(AssetType.AVATAR, uuid);
      if (in != null) {
        image = new Image(in);
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to load the avatar of {}: {}", player.getName(), e.getMessage());
    }
    synchronized (avatarCache) {
      avatarCache.put(uuid, image);
    }
    return image;
  }

  private static ImageView createAvatarView(Image image) {
    ImageView view = AvatarFactory.create(image, PLAYER_AVATAR_SIZE);
    view.setFitHeight(PLAYER_AVATAR_SIZE);
    return view;
  }

  private static String displayName(PlayerRepresentation player) {
    return StringUtils.defaultIfBlank(player.getName(), player.getInitials());
  }

  public void setTitle(String title) {
    titleLabel.setText(title);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    header.setUserData(this);
    FXResizeHelper.markMaximizeButton(maximizeBtn);

    FRIENDS_BTN = maniaBtn;

    maniaBtn.managedProperty().bindBidirectional(maniaBtn.visibleProperty());
    maniaOpenBtn.managedProperty().bindBidirectional(maniaOpenBtn.visibleProperty());
    maniaBtn.setVisible(Features.MANIA_SOCIAL_ENABLED && Features.MANIA_ENABLED);
    maniaOpenBtn.setVisible(Features.MANIA_SOCIAL_ENABLED && Features.MANIA_ENABLED);

    if (Features.MANIA_SOCIAL_ENABLED && Features.MANIA_ENABLED) {
      // loads the cabinet
      JFXFuture.runAsync(ManiaHelper::isRegistered);
    }

    Image maniaImage = new Image(Studio.class.getResourceAsStream("mania.png"));
    ImageView iconMedia = new ImageView(maniaImage);
    iconMedia.setFitWidth(18);
    iconMedia.setFitHeight(18);
    maniaIconLabel.setGraphic(iconMedia);

    // both bar buttons follow the client font size (Ctrl +/-), the link button has no text that would grow it
    WidgetFactory.bindIconSizeToFontSize(iconMedia);
    WidgetFactory.bindIconSizesToFontSize(maniaOpenBtn);

    playerSwitchBtn.managedProperty().bindBidirectional(playerSwitchBtn.visibleProperty());
    playerSwitchBtn.setVisible(false);
    EventManager.getInstance().addListener(this);
    refreshPlayers(false);
    Timeline poll = new Timeline(new KeyFrame(Duration.seconds(ACTIVE_PLAYER_POLL_SECONDS), e -> pollActivePlayer()));
    poll.setCycleCount(Animation.INDEFINITE);
    poll.play();

    titleLabel.setText("VPin Studio (" + Studio.getVersion() + ")");
    PreferenceEntryRepresentation systemNameEntry = client.getPreferenceService().getPreference(PreferenceNames.SYSTEM_NAME);
    String name = UIDefaults.VPIN_NAME;
    if (!StringUtils.isEmpty(systemNameEntry.getValue())) {
      name = systemNameEntry.getValue();
    }
    titleLabel.setText("VPin Studio (" + Studio.getVersion() + ") - " + name);

    Platform.runLater(() -> {
      Stage stage = getStage();
      if (stage != null) {
        stage.xProperty().addListener((observable, oldValue, newValue) -> onDragDone());
        stage.yProperty().addListener((observable, oldValue, newValue) -> onDragDone());
        stage.widthProperty().addListener((observable, oldValue, newValue) -> {
          refreshWindowMaximizedState(FXResizeHelper.isMaximized(stage));
          onDragDone();
        });
        stage.heightProperty().addListener((observable, oldValue, newValue) -> {
          refreshWindowMaximizedState(FXResizeHelper.isMaximized(stage));
          onDragDone();
        });
        // maximized by Windows (double click on the title bar, drag to the top edge, Win + Up)
        stage.maximizedProperty().addListener((obs, o, maximized) -> refreshWindowMaximizedState(FXResizeHelper.isMaximized(stage)));

        // a switch on the cabinet is shown as soon as the Studio window is used again
        stage.focusedProperty().addListener((obs, o, focused) -> {
          if (focused) {
            if (playerSwitchBtn.isVisible()) {
              checkActivePlayer();
            }
            else {
              // not loaded yet or less than two players: another client may have added one
              refreshPlayers(true);
            }
          }
        });

        header.setOnMouseMoved(new EventHandler<MouseEvent>() {
              @Override
              public void handle(MouseEvent event) {
                  HeaderResizeableController.event = event;
              }
          });

          boolean isMaximize = FXResizeHelper.isMaximized(stage);
          refreshWindowMaximizedState(isMaximize);
      }


    });

  }
}
