package de.mephisto.vpin.commons.fx.pausemenu;

import de.mephisto.vpin.commons.fx.LoadingArc;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.fx.cards.CardGraphicsHighscore;
import de.mephisto.vpin.commons.fx.pausemenu.model.PauseMenuItem;
import de.mephisto.vpin.commons.fx.pausemenu.model.PauseMenuItemTypes;
import de.mephisto.vpin.commons.fx.pausemenu.model.PauseMenuItemsFactory;
import de.mephisto.vpin.commons.fx.pausemenu.model.PauseMenuState;
import de.mephisto.vpin.commons.fx.pausemenu.states.StateMananger;
import de.mephisto.vpin.commons.utils.FXUtil;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.media.HlsVideoStream;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.cards.CardResolution;
import de.mephisto.vpin.restclient.cards.CardSettings;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.animation.Transition;
import javafx.util.Duration;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.concurrent.atomic.AtomicBoolean;

import static de.mephisto.vpin.commons.fx.ServerFX.client;
import static de.mephisto.vpin.commons.fx.pausemenu.PauseMenuUIDefaults.SELECTION_SCALE_DURATION;
import static de.mephisto.vpin.commons.fx.pausemenu.model.PauseMenuItemTypes.todos;
import static de.mephisto.vpin.commons.fx.pausemenu.model.PauseMenuItemTypes.wovp;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class MenuController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static int MAX_VIDEO_ATTEMPTS = 10;

  @FXML
  private Node bluePanel;

  @FXML
  private Node rootBorderPane;

  @FXML
  private HBox menuItemsRow;

  @FXML
  private ImageView wheelImage;

  @FXML
  private Label blueLabel;

  @FXML
  private Node loadMask;

  @FXML
  private Label nameLabel;

  @FXML
  private Node footer;

  @FXML
  private ImageView screenImageView;

  @FXML
  private MediaView mediaView;

  @FXML
  private BorderPane customView;

  @FXML
  private BorderPane scoreView;

  @FXML
  private ImageView rowImage;

  @FXML
  private BorderPane baseSelector;

  @FXML
  private StackPane footerStack;

  @FXML
  private StackPane screenStack;

  @FXML
  private ImageView screenBackgroundImageView;

  @FXML
  private ImageView footerImageView;

  @FXML
  private ImageView baseSelectorImageView;

  @FXML
  private ImageView bluePanelImageView;

  private int selectionIndex = 0;

  private GameRepresentation game;
  private PauseMenuState state;
  private PauseMenuItem activeSelection;

  private final List<PauseMenuItem> pauseMenuItems = new ArrayList<>();

  private MenuCustomViewController customViewController;
  private Node currentSelection;
  private WovpMenuItemController wovpMenuItemController;
  private TodoListMenuItemController todoMenuItemController;
  private VPinScreen cardScreen = null;
  private FrontendMediaRepresentation frontendMedia;
  private VpsTable vpsTable;

  public void setInitialState(@NonNull PauseMenuState state) {
    this.game = state.getGame();
    this.state = state;
    footerStack.setVisible(!state.isApronMode());

    enterMenuItemSelection();
    if (state.isApronMode()) {
      rowImage.setVisible(false);
      baseSelector.setVisible(false);
      bluePanel.setVisible(false);
      bluePanel.setVisible(false);
      loadMask.setVisible(false);
      menuItemsRow.setVisible(false);
      wheelImage.setVisible(false);
    }
  }

  public void setVisible(boolean b) {
    this.rootBorderPane.setVisible(b);
  }

  private void enterMenuItemSelection() {
    blueLabel.setText(Messages.get("pausemenu.menu.loading"));
    bluePanel.setOpacity(1);
    loadMask.setOpacity(0);
    JFXFuture.supplyAsync(() -> {
      CardSettings cardSettings = client.getJsonPreference(PreferenceNames.HIGHSCORE_CARD_SETTINGS, CardSettings.class);
      cardScreen = null;
      if (!StringUtils.isEmpty(cardSettings.getPopperScreen())) {
        cardScreen = VPinScreen.valueOf(cardSettings.getPopperScreen());
      }
      LOG.info("Finished fetching all screen information for pause menu.");

      frontendMedia = client.getFrontendService().getFrontendMedia(game.getId());
      String extTableId = game.getExtTableId();
      vpsTable = client.getVpsService().getTableById(extTableId);
      return Messages.get("pausemenu.menu.loading_menu_for", game.getGameDisplayName());
    }).thenAcceptLater((msg) -> {
      this.customViewController.setGame(game, vpsTable, frontendMedia);
      resetGameRow();
      TransitionUtil.createOutFader(bluePanel).play();
      TransitionUtil.createInFader(menuItemsRow).play();
      footer.setTranslateY(310);
      setLoadLabel(msg);

      Platform.runLater(() -> {
        loadMenuItems();
        initGameBarSelection();
      });
    });
  }

  public void setLoadLabel(String text) {
    Label label = FXUtil.findChildByID((Parent) loadMask, "loadLabel");
    label.setText(text);
  }

  public void enter() {
    PauseMenuItemTypes itemType = getSelection().getItemType();
    switch (itemType) {
      case wovp: {
        wovpMenuItemController.enter();
        break;
      }
      case todos: {
        todoMenuItemController.enter();
        break;
      }
    }
  }

  /**
   * Switches to the next player and updates the selected player switcher item in place, the menu stays open.
   * The cabinet notification is shown by the server.
   */
  public void switchPlayer() {
    PauseMenuItem item = getSelection();
    Node node = currentSelection;
    JFXFuture.supplyAsync(() -> {
      PlayerRepresentation active = client.getPlayerService().switchToNextPlayer();
      if (active != null) {
        PauseMenuItemsFactory.applyActivePlayer(item, active);
      }
      return active;
    }).thenAcceptLater(active -> {
      if (active == null) {
        return;
      }
      // see PauseMenuItemComponentFactory: BorderPane > StackPane > ImageView
      if (node instanceof BorderPane pane && pane.getCenter() instanceof StackPane stack
          && !stack.getChildren().isEmpty() && stack.getChildren().getFirst() instanceof ImageView imageView) {
        imageView.setImage(item.getImage());
      }
      if (activeSelection == item) {
        nameLabel.setText(item.getDescription());
      }
    }).onErrorLater(e -> LOG.error("Failed to switch the player: {}", e.getMessage(), e));
  }

  public void right() {
    PauseMenuItemTypes itemType = getSelection().getItemType();
    if (itemType.equals(todos)) {
      if (todoMenuItemController != null && !todoMenuItemController.right()) {
        scroll(false);
      }
      return;
    }
    if (!itemType.equals(wovp) || !wovpMenuItemController.right()) {
      scroll(false);
    }
  }

  public void left() {
    PauseMenuItemTypes itemType = getSelection().getItemType();
    if (itemType.equals(todos)) {
      if (todoMenuItemController != null && !todoMenuItemController.left()) {
        scroll(true);
      }
      return;
    }
    if (!itemType.equals(wovp) || !wovpMenuItemController.left()) {
      scroll(true);
    }
  }

  private synchronized void scroll(boolean left) {
    if (animating.get()) {
      return;
    }

    if (menuItemsRow.getChildren().isEmpty() || pauseMenuItems.size() == 1) {
      return;
    }

    int duration = SELECTION_SCALE_DURATION;
    int oldIndex = selectionIndex;
    int steps = 1;
    if (left) {
      if (selectionIndex <= 0) {
        selectionIndex = pauseMenuItems.size() - 1;
        duration = duration / pauseMenuItems.size();
        steps = pauseMenuItems.size() - 1;
        left = false;
      }
      else {
        selectionIndex--;
      }
    }
    else {
      if (selectionIndex == (pauseMenuItems.size() - 1)) {
        selectionIndex = 0;
        duration = duration / pauseMenuItems.size();
        steps = pauseMenuItems.size() - 1;
        left = true;
      }
      else {
        selectionIndex++;
      }
    }
    animateMenuSteps(left, oldIndex, steps, duration);
  }

  private final AtomicBoolean animating = new AtomicBoolean(false);

  private synchronized void animateMenuSteps(boolean left, final int oldIndex, final int steps, int duration) {
    animating.set(true);
    final Node node = menuItemsRow.getChildren().get(oldIndex);
    Transition t1 = TransitionUtil.createTranslateByXTransition(node, duration, left ? PauseMenuUIDefaults.SCROLL_OFFSET : -PauseMenuUIDefaults.SCROLL_OFFSET);
    Transition t2 = TransitionUtil.createScaleTransition(node, PauseMenuUIDefaults.SELECTION_SCALE_DEFAULT, duration);
    Transition t3 = TransitionUtil.createTranslateByYTransition(node, duration, PauseMenuUIDefaults.SELECTION_HEIGHT_OFFSET);

    //scroll whole game row
    Transition t4 = TransitionUtil.createTranslateByXTransition(menuItemsRow, duration, left ? PauseMenuUIDefaults.THUMBNAIL_SIZE : -PauseMenuUIDefaults.THUMBNAIL_SIZE);

    Node oldSelection = currentSelection;
    currentSelection = null;
    if (left) {
      currentSelection = menuItemsRow.getChildren().get(oldIndex - 1);
    }
    else {
      currentSelection = menuItemsRow.getChildren().get(oldIndex + 1);
    }
    Transition t5 = TransitionUtil.createTranslateByXTransition(currentSelection, duration, left ? PauseMenuUIDefaults.SCROLL_OFFSET : -PauseMenuUIDefaults.SCROLL_OFFSET);
    Transition t6 = TransitionUtil.createScaleTransition(currentSelection, PauseMenuUIDefaults.SELECTION_SCALE, duration);
    Transition t7 = TransitionUtil.createTranslateByYTransition(currentSelection, duration, -PauseMenuUIDefaults.SELECTION_HEIGHT_OFFSET);

    ParallelTransition parallelTransition = new ParallelTransition(t1, t2, t3, t4, t5, t6, t7);
    parallelTransition.onFinishedProperty().set(event -> {
      animating.set(false);
      int updatedSteps = steps - 1;
      int updatedOldIndex = left ? oldIndex - 1 : oldIndex + 1;
      updateItemVisibility(updatedOldIndex);
      if (updatedSteps > 0) {
        animateMenuSteps(left, updatedOldIndex, updatedSteps, duration);
        return;
      }
      updateSelection(oldSelection, currentSelection);
      animating.set(false);
    });
    parallelTransition.play();
  }

  private void updateItemVisibility(int currentIndex) {
    List<Node> children = menuItemsRow.getChildren();
    for (int i = 0; i < children.size(); i++) {
      Node item = children.get(i);
      double targetOpacity = Math.abs(i - currentIndex) <= state.getVisibleItemCount() ? 1.0 : 0.0;
      if (Math.abs(item.getOpacity() - targetOpacity) > 0.01) {
        FadeTransition ft = new FadeTransition(Duration.millis(TransitionUtil.FADER_DEFAULT), item);
        ft.setToValue(targetOpacity);
        ft.play();
      }
    }
  }

  private void updateSelection(Node oldNode, Node node) {
    if (oldNode != null) {
      if (activeSelection.getVideoUrl() != null && mediaView != null && mediaView.getMediaPlayer() != null) {
        try {
          mediaView.getMediaPlayer().stop();
          mediaView.getMediaPlayer().dispose();
        }
        catch (Exception e) {
          throw new RuntimeException(e);
        }
      }
    }

    activeSelection = (PauseMenuItem) node.getUserData();
    nameLabel.setText(activeSelection.getDescription());
    screenImageView.setVisible(false);
    mediaView.setVisible(false);
    customView.setVisible(false);
    scoreView.setVisible(false);

    if (activeSelection.getItemType().equals(PauseMenuItemTypes.exit) || activeSelection.getItemType().equals(PauseMenuItemTypes.playerSwitch)) {
      customView.setVisible(true);
    }
    else if (activeSelection.getItemType().equals(PauseMenuItemTypes.iScored)) {
      try {
        Image sectionImage = new Image(PauseMenu.class.getResourceAsStream("iscored.png"));
        String resource = "menu-score-view.fxml";
        FXMLLoader loader = new FXMLLoader(MenuScoreViewController.class.getResource(resource));
        loader.setResources(Messages.getBundle());
        Pane widgetRoot = loader.load();
        MenuScoreViewController customViewController = loader.getController();
        customViewController.setData(game, vpsTable, activeSelection, sectionImage);
        scoreView.setCenter(widgetRoot);
        scoreView.setVisible(true);
      }
      catch (IOException e) {
        LOG.error("Failed to init pause component: " + e.getMessage(), e);
      }
    }
    else if (activeSelection.getItemType().equals(PauseMenuItemTypes.maniaScores)) {
      try {
        Image sectionImage = new Image(PauseMenu.class.getResourceAsStream("mania-wheel.png"));
        String resource = "menu-score-view.fxml";
        FXMLLoader loader = new FXMLLoader(MenuScoreViewController.class.getResource(resource));
        loader.setResources(Messages.getBundle());
        Pane widgetRoot = loader.load();
        MenuScoreViewController customViewController = loader.getController();
        customViewController.setData(game, vpsTable, activeSelection, sectionImage);
        scoreView.setCenter(widgetRoot);
        scoreView.setVisible(true);
      }
      catch (IOException e) {
        LOG.error("Failed to init pause component: " + e.getMessage(), e);
      }
    }
    else if (activeSelection.getItemType().equals(wovp)) {
      try {
        Image sectionImage = new Image(PauseMenu.class.getResourceAsStream("wovp-wheel.png"));
        String resource = "menu-submitter-view.fxml";
        FXMLLoader loader = new FXMLLoader(WovpMenuItemController.class.getResource(resource));
        loader.setResources(Messages.getBundle());
        Pane widgetRoot = loader.load();
        wovpMenuItemController = loader.getController();
        wovpMenuItemController.setData(game, activeSelection, vpsTable, sectionImage);
        scoreView.setCenter(widgetRoot);
        scoreView.setVisible(true);
      }
      catch (IOException e) {
        LOG.error("Failed to init pause component: " + e.getMessage(), e);
      }
    }
    else if (activeSelection.getItemType().equals(todos)) {
      try {
        String resource = "menu-todolist-view.fxml";
        FXMLLoader loader = new FXMLLoader(TodoListMenuItemController.class.getResource(resource));
        loader.setResources(Messages.getBundle());
        Pane widgetRoot = loader.load();
        todoMenuItemController = loader.getController();
        todoMenuItemController.setData(game, activeSelection);
        scoreView.setCenter(widgetRoot);
        scoreView.setVisible(true);
      }
      catch (IOException e) {
        LOG.error("Failed to init todo component: " + e.getMessage(), e);
      }
    }
    else if (activeSelection.getItemType().equals(PauseMenuItemTypes.achievements)) {
      try {
        String resource = "menu-achievements-view.fxml";
        FXMLLoader loader = new FXMLLoader(AchievementsMenuItemController.class.getResource(resource));
        loader.setResources(Messages.getBundle());
        Pane widgetRoot = loader.load();
        AchievementsMenuItemController achievementsController = loader.getController();
        achievementsController.setData(game);
        scoreView.setCenter(widgetRoot);
        scoreView.setVisible(true);
      }
      catch (IOException e) {
        LOG.error("Failed to init achievements component: " + e.getMessage(), e);
      }
    }
    else if (activeSelection.getItemType().equals(PauseMenuItemTypes.highscores)) {
      LoadingArc indicator = new LoadingArc(120);
      BorderPane.setAlignment(indicator, Pos.CENTER);

      scoreView.setCenter(indicator);
      scoreView.setVisible(true);

      JFXFuture
          .supplyAsync(() -> {
            try {
              CardTemplate cardTemplate = client.getHighscoreCardTemplatesClient().getCardTemplateForGame(game, CardTemplateType.HIGSCORE_CARD);
              return cardTemplate;
            }
            catch (Exception e) {
              LOG.error("Failed to read card template for {}: {}", game.getGameDisplayName() + "/" + game.getId(), e.getMessage(), e);
            }
            return null;
          })
          .thenAcceptLater(template -> {
            JFXFuture
                .supplyAsync(() -> {
                  return client.getCardData(game, template);
                })
                .thenAcceptLater(carddata -> {
                  CardSettings cardSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.HIGHSCORE_CARD_SETTINGS, CardSettings.class);
                  int width = CardResolution.HDReady.toWidth();
                  int height = CardResolution.HDReady.toHeight();
                  if(cardSettings.isCustomResolution()) {
                    width = cardSettings.getCardWidth();
                    height = cardSettings.getCardHeight();
                  }

                  CardGraphicsHighscore highscoreCard = new CardGraphicsHighscore(true);
                  highscoreCard.setTemplate(template);
                  highscoreCard.setData(carddata, width, height);
                  scoreView.setCenter(highscoreCard);
                });
          });
    }
    else if (activeSelection.getVideoUrl() != null) {
      mediaView.setVisible(true);

      if (StateMananger.getInstance().isRunning()) {
        showVideoPreview(activeSelection);
        PauseMenuItem item = activeSelection;
        FrontendMediaRepresentation media = frontendMedia;
        JFXFuture.supplyAsync(() -> {
              String url = PauseMenuItemsFactory.resolveVideoUrl(item.getVideoUrl(), media);
              return new String[]{url, HlsVideoStream.getPlayerUrl(url, 1)};
            })
            .thenAcceptLater(urls -> {
              //the item may have been left and selected again while the url was resolved
              if (activeSelection == item && StateMananger.getInstance().isRunning() && !isVideoActive()) {
                playVideo(item, urls[0], urls[1], 1);
              }
            })
            .onErrorLater(e -> LOG.error("Failed to play video {}: {}", item.getVideoUrl(), e.getMessage(), e));
      }
    }
    else if (activeSelection.getDataImageUrl() != null) {
      JFXFuture.supplyAsync(() -> {
        return new Image(ServerFX.client.getCachedUrlImage(activeSelection.getDataImageUrl()));
      }).thenAcceptLater((image) -> {
        screenImageView.setVisible(true);
        screenImageView.setImage(image);
      });
    }
  }

  /**
   * JavaFX randomly fails with ERROR_MEDIA_INVALID for valid mp4 videos, see {@link HlsVideoStream}. These are played as
   * HLS stream then, or started again if this is not possible, as long as the menu item is selected.
   */
  private void playVideo(@NonNull PauseMenuItem item, @NonNull String videoUrl, @NonNull String playerUrl, int attempt) {
    MediaPlayer mediaPlayer = new MediaPlayer(new Media(playerUrl));
    mediaPlayer.setAutoPlay(true);
    mediaPlayer.setCycleCount(-1);
    mediaPlayer.setMute(false);
    mediaPlayer.setOnReady(() -> {
      if (mediaView.getMediaPlayer() == mediaPlayer && activeSelection == item) {
        screenImageView.setVisible(false);
      }
    });
    mediaPlayer.setOnError(() -> {
      LOG.warn("Pause menu video failed, attempt {}/{}: {}, URL: {}", attempt, MAX_VIDEO_ATTEMPTS, mediaPlayer.getError(), playerUrl);
      mediaPlayer.dispose();
      //the selection has changed or the menu has been closed in the meantime
      if (mediaView.getMediaPlayer() != mediaPlayer) {
        return;
      }
      mediaView.setMediaPlayer(null);
      if (attempt < MAX_VIDEO_ATTEMPTS && activeSelection == item && StateMananger.getInstance().isRunning()) {
        JFXFuture.supplyAsync(() -> HlsVideoStream.getPlayerUrl(videoUrl, attempt + 1))
            .thenAcceptLater(url -> {
              if (activeSelection == item && StateMananger.getInstance().isRunning() && !isVideoActive()) {
                playVideo(item, videoUrl, url, attempt + 1);
              }
            })
            .onErrorLater(e -> LOG.error("Failed to play video {}: {}", videoUrl, e.getMessage(), e));
      }
    });
    mediaView.setMediaPlayer(mediaPlayer);
    LOG.info("Started streaming of {}", playerUrl);
  }

  private boolean isVideoActive() {
    MediaPlayer mediaPlayer = mediaView.getMediaPlayer();
    return mediaPlayer != null && mediaPlayer.getStatus() != MediaPlayer.Status.DISPOSED;
  }

  /**
   * Shows the preview image of a video until it is playing.
   */
  private void showVideoPreview(@NonNull PauseMenuItem item) {
    if (item.getDataImageUrl() == null) {
      return;
    }
    JFXFuture.supplyAsync(() -> new Image(ServerFX.client.getCachedUrlImage(item.getDataImageUrl())))
        .thenAcceptLater(image -> {
          MediaPlayer mediaPlayer = mediaView.getMediaPlayer();
          boolean playing = mediaPlayer != null && (mediaPlayer.getStatus() == MediaPlayer.Status.READY || mediaPlayer.getStatus() == MediaPlayer.Status.PLAYING);
          if (activeSelection == item && StateMananger.getInstance().isRunning() && !playing) {
            screenImageView.setImage(image);
            screenImageView.setVisible(true);
          }
        })
        .onErrorLater(e -> LOG.warn("Failed to load the video preview {}: {}", item.getDataImageUrl(), e.getMessage()));
  }

  public void reset() {
    LOG.info("Resetting pause menu media items.");
    this.screenImageView.setImage(null);

    if (wovpMenuItemController != null) {
      wovpMenuItemController.reset();
    }

    try {
      if (mediaView != null && mediaView.getMediaPlayer() != null) {
        LOG.info("Stopping active pause menu media player.");
        mediaView.getMediaPlayer().stop();
        mediaView.getMediaPlayer().dispose();
      }
    }
    catch (Exception e) {
      LOG.error("Failed to dispose pause menu media: " + e.getMessage());
    }


    //second pass for a player that has been created by a selection animation still in progress,
    //delayed with a PauseTransition: sleeping inside Platform.runLater would block the FX thread
    PauseTransition delay = new PauseTransition(Duration.millis(SELECTION_SCALE_DURATION * 2));
    delay.setOnFinished(event -> {
      try {
        if (mediaView != null && mediaView.getMediaPlayer() != null) {
          LOG.info("Stopping active pause menu media player.");
          mediaView.getMediaPlayer().stop();
          mediaView.getMediaPlayer().dispose();
        }
      }
      catch (Exception e) {
        LOG.error("Failed to dispose pause menu media: " + e.getMessage());
      }

      this.mediaView.setMediaPlayer(null);
      this.mediaView.setVisible(false);
    });
    delay.play();
  }

  public PauseMenuItem getSelection() {
    return activeSelection;
  }

  /**
   * Centers the row start back to the center.
   */
  private void initGameBarSelection() {
    if (menuItemsRow.getChildren().isEmpty()) {
      return;
    }

    List<Node> children = menuItemsRow.getChildren();
    for (int i = 0; i < children.size(); i++) {
      children.get(i).setOpacity(Math.abs(i - selectionIndex) <= state.getVisibleItemCount() ? 1.0 : 0.0);
    }

    //ensures that the scrolling row is centered to the screen.
    Pane node = (Pane) menuItemsRow.getChildren().getFirst();
    menuItemsRow.setTranslateX(PauseMenuUIDefaults.getScreenWidth() / 2);

    BorderPane child = (BorderPane) menuItemsRow.getChildren().get(selectionIndex);
    TransitionUtil.createTranslateByXTransition(child, SELECTION_SCALE_DURATION, -PauseMenuUIDefaults.SCROLL_OFFSET).play();
    TransitionUtil.createScaleTransition(child, PauseMenuUIDefaults.SELECTION_SCALE, SELECTION_SCALE_DURATION).play();
    TransitionUtil.createTranslateByYTransition(node, SELECTION_SCALE_DURATION, -PauseMenuUIDefaults.SELECTION_HEIGHT_OFFSET).play();

    updateSelection(null, child);
  }

  public void resetGameRow() {
    menuItemsRow.getChildren().removeAll(menuItemsRow.getChildren());
  }

  private void loadMenuItems() {
    pauseMenuItems.clear();
    pauseMenuItems.addAll(PauseMenuItemsFactory.createPauseMenuItems(state, cardScreen, frontendMedia));

    menuItemsRow.getChildren().clear();
//    menuItemsRow.getStyleClass().add("debug");
    selectionIndex = 0;
    for (PauseMenuItem pItem : pauseMenuItems) {
      menuItemsRow.getChildren().add(PauseMenuItemComponentFactory.createMenuItemFor(pItem));
    }

//    while (menuItemsRow.getChildren().size() * PauseMenuUIDefaults.THUMBNAIL_SIZE < PauseMenuUIDefaults.getScreenWidth() * 2) {
//      Label label = new Label();
//      label.setMinWidth(THUMBNAIL_SIZE);
//      menuItemsRow.getChildren().add(label);
//    }
  }

  public boolean isVisible() {
    return PauseMenu.getInstance().isVisible();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    rowImage.setFitWidth(PauseMenuUIDefaults.getScreenWidth());
    applyPauseMenuTheme();

    try {
      String resource = "menu-custom-view.fxml";
      FXMLLoader loader = new FXMLLoader(MenuCustomViewController.class.getResource(resource));
      loader.setResources(Messages.getBundle());
      Parent widgetRoot = loader.load();
      customView.setCenter(widgetRoot);
      customViewController = loader.getController();
    }
    catch (IOException e) {
      LOG.error("Failed to init custom controller: " + e.getMessage(), e);
    }
  }

  /**
   * The whole menu is scaled, so with a scaling below 100% the row would end before the screen borders.
   * It is stretched with a transform on purpose: a larger fitWidth would increase the minimum width of the layout,
   * which moves the selection out of the center.
   *
   * @param visibleLength the length of the screen in the direction of the row
   */
  void fitRowToScreen(double visibleLength, double scaling) {
    double scaledLength = rowImage.getFitWidth() * scaling;
    rowImage.setScaleX(scaledLength > 0 ? Math.max(1, visibleLength / scaledLength) : 1);
  }

  /**
   * The apron mode only shows the screen of the menu, so it is centered and its frame fills the whole display.
   * The frame is stretched to the aspect ratio of the display, the content keeps its own.
   *
   * @return the scaling to use for the whole menu
   */
  double fitApronToScreen(double visibleWidth, double visibleHeight) {
    Bounds frame = screenBackgroundImageView.getBoundsInLocal();
    double scaling = Math.min(visibleWidth / frame.getWidth(), visibleHeight / frame.getHeight());

    //without the space for the navigation bar the screen is in the center of the display
    StackPane.setMargin(screenStack, Insets.EMPTY);
    screenStack.getChildren().forEach(child -> StackPane.setMargin(child, Insets.EMPTY));

    screenBackgroundImageView.setPreserveRatio(false);
    screenBackgroundImageView.setFitWidth(visibleWidth / scaling);
    screenBackgroundImageView.setFitHeight(visibleHeight / scaling);

    //the unscaled screen can be larger than the display: it has to keep its size and must not enlarge the parent,
    //which would move it out of the center
    screenStack.setMinSize(visibleWidth / scaling, visibleHeight / scaling);
    screenStack.setMaxSize(visibleWidth / scaling, visibleHeight / scaling);
    ((Region) screenStack.getParent()).setMinSize(0, 0);
    return scaling;
  }

  private void applyPauseMenuTheme() {
    try {
      File themeFolder = new File("./resources/themes/pause-menu");
      if (!themeFolder.exists()) {
        return;
      }

      applyThemeImage(themeFolder, "row.png", rowImage);
      applyThemeImage(themeFolder, "screen.png", screenBackgroundImageView);
      applyThemeImage(themeFolder, "footer.png", footerImageView);
      applyThemeImage(themeFolder, "wheel.png", wheelImage);

      File blue = new File(themeFolder, "blue.png");
      if (blue.exists()) {
        Image image = new Image(new FileInputStream(blue));
        baseSelectorImageView.setImage(image);
        bluePanelImageView.setImage(image);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to theme pause menu: " + e.getMessage(), e);
    }
  }

  private void applyThemeImage(File themeFolder, String filename, ImageView imageView) throws Exception {
    File file = new File(themeFolder, filename);
    if (file.exists()) {
      imageView.setImage(new Image(new FileInputStream(file)));
    }
  }
}
