package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.cards.CardSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.util.AudioExtractionUtil;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.dialogs.TableAssetManagerPane;
import de.mephisto.vpin.ui.tables.drophandler.TableMediaFileDropEventHandler;
import de.mephisto.vpin.ui.util.FileDragEventHandler;
import de.mephisto.vpin.ui.util.JFXHelper;
import de.mephisto.vpin.ui.util.SystemUtil;
import de.mephisto.vpin.ui.util.VisibilityHoverListener;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.text.TextAlignment;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TablesSidebarMediaController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private TableAssetManagerPane<TablesSidebarMediaItemPane> mediaRootPane;


  private final Tooltip highscoreCardTooltip = new Tooltip(Messages.get("dialog.highscore_cards_generated_for_screen"));

  private Optional<GameRepresentation> game = Optional.empty();

  /**
   * The number of the latest refresh, only used on the FX thread
   */
  private int requestCounter = 0;

  private TablesSidebarController tablesSidebarController;

  // Add a public no-args constructor
  public TablesSidebarMediaController() {
  }

  public void onDMDPosition() {
    if (game.isPresent()) {
      TableDialogs.openDMDPositionDialog(game.get(), tablesSidebarController.getTableOverviewController());
    }
  }

  public void onMediaEdit(VPinScreen vPinScreen) {
    if (game.isPresent()) {
      TableDialogs.openTableAssetsDialog(tablesSidebarController.getTableOverviewController(), game.get(), vPinScreen);
    }
  }

  public void onMediaFolderOpenClick(VPinScreen vpinScreen) {
    GameRepresentation selection = tablesSidebarController.getTableOverviewController().getSelection();
    if (selection != null) {
      File screendir = client.getFrontendService().getMediaDirectory(selection.getId(), vpinScreen);
      SystemUtil.openFolder(screendir);
    }
  }

  public void onMediaViewClick(VPinScreen vPinScreen) {
    GameRepresentation gameRepresentation = game.get();

    FrontendMediaItemRepresentation defaultMediaItem = client.getFrontendService().getDefaultFrontendMediaItem(
        gameRepresentation.getId(), vPinScreen);
    if (defaultMediaItem != null) {
      TableDialogs.openMediaDialog(Studio.stage, defaultMediaItem);
    }
  }

  public void onMediaDeleteClick(VPinScreen vPinScreen) {
    GameRepresentation gameRepresentation = game.get();
    FrontendMediaItemRepresentation defaultMediaItem = client.getFrontendService().getDefaultFrontendMediaItem(gameRepresentation.getId(), vPinScreen);
    if (defaultMediaItem != null) {
      List<String> sharingGames = client.getGameMediaService().getSharingGames(gameRepresentation.getId(), vPinScreen, defaultMediaItem.getName());
      String sharedHint = sharingGames.isEmpty() ? null
          : Messages.get("tables.tables_sidebar_media.shared_by", String.join(", ", sharingGames));
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("common.delete"), Messages.get("msg.delete", defaultMediaItem.getName()), sharedHint);
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        client.getGameMediaService().deleteMedia(gameRepresentation.getId(), false, vPinScreen, defaultMediaItem.getName());
        client.getFrontendService().clearCache(gameRepresentation.getId());
        EventManager.getInstance().notifyTableChange(gameRepresentation.getId(), null);
      }
    }
  }

  public void setGame(Optional<GameRepresentation> game, boolean preview) {
    this.game = game;
    this.refreshView(game, preview);
  }

  public void refreshView(Optional<GameRepresentation> g, boolean preview) {

    // a response for a table that is not selected anymore is ignored
    final int request = ++requestCounter;

    // "All VPX Tables" can have tables of older VPX versions, which have no media in Standalone mode
    boolean supported = g.isEmpty() || MediaSupport.isSupported(g.get());
    mediaRootPane.setDisable(!supported);
    for (TablesSidebarMediaItemPane pane : mediaRootPane.getMediaPanes()) {
      pane.btn_edit.setDisable(g.isEmpty());
    }

    if (!supported) {
      clearMedia();
      for (TablesSidebarMediaItemPane pane : mediaRootPane.getMediaPanes()) {
        if (VPinScreen.PlayField.equals(pane.getScreen())) {
          pane.getMediaHolder().setCenter(createHint(Messages.get("tables.tables_sidebar_media.only_vpx109")));
        }
      }
    }
    else if (g.isPresent()) {
      CompletableFuture<FrontendMediaRepresentation> f1 = 
        CompletableFuture.supplyAsync(() -> client.getFrontendService().reloadFrontendMedia(g.get().getId()));
      CompletableFuture<DirectB2SData> f2 = 
        CompletableFuture.supplyAsync(() -> client.getBackglassServiceClient().getDirectB2SData(g.get().getId()));
      CompletableFuture<CardSettings> f3 = 
        CompletableFuture.supplyAsync(() -> client.getPreferenceService().getJsonPreference(PreferenceNames.HIGHSCORE_CARD_SETTINGS, CardSettings.class));

      CompletableFuture.allOf(f1, f2, f3).thenRunAsync(() -> {
        if (request != requestCounter) {
          return;
        }
        try {
          FrontendMediaRepresentation frontendMedia = f1.get();
          DirectB2SData directB2SData = f2.get();
          boolean directb2sAvailable = g.isPresent() && g.get().getDirectB2SPath() != null;

          CardSettings cardSettings = f3.get();
          VPinScreen cardScreen = null;
          if (!StringUtils.isEmpty(cardSettings.getPopperScreen())) {
            cardScreen = VPinScreen.valueOf(cardSettings.getPopperScreen());
            if (Features.IS_STANDALONE) {
              cardScreen = VpxMediaFiles.getStandaloneScreen(cardScreen);
            }
          }

          for (TablesSidebarMediaItemPane pane : mediaRootPane.getMediaPanes()) {
            pane.btn_view.setDisable(g.isEmpty() || frontendMedia.getMediaItems(pane.getScreen()).isEmpty());
            pane.btn_delete.setDisable(g.isEmpty() || frontendMedia.getMediaItems(pane.getScreen()).isEmpty());

            if (pane.hasDmdPos()) {
              pane.btn_dmdPos.setDisable(g.isEmpty() || !directb2sAvailable);
            }

            pane.setFileCount(frontendMedia.getMediaItems(pane.getScreen()).size());
          }

          refreshMedia(frontendMedia, cardScreen, preview, directB2SData);
        }
        catch (Exception e) {
          LOG.error("Failed to refresh the media of \"{}\": {}", g.get().getGameDisplayName(), e.getMessage(), e);
        }
      }, Platform::runLater)
      .exceptionally(e -> {
        LOG.error("Failed to load the media of \"{}\": {}", g.get().getGameDisplayName(), e.getMessage(), e);
        Platform.runLater(() -> {
          // do not keep the media of the previous table
          if (request == requestCounter) {
            clearMedia();
          }
        });
        return null;
      });
    }
    else {
      clearMedia();
    }
  }

  private void clearMedia() {
    for (TablesSidebarMediaItemPane pane : mediaRootPane.getMediaPanes()) {
      pane.clearFileCount();
      pane.btn_view.setDisable(true);
      pane.btn_delete.setDisable(true);
    }
    resetMedia();
  }

  /**
   * Called on the FX thread.
   */
  private void refreshMedia(FrontendMediaRepresentation gameMedia, VPinScreen cardScreen, boolean preview, DirectB2SData directB2SData) {
    for (TablesSidebarMediaItemPane mediaRoot : mediaRootPane.getMediaPanes()) {
      VPinScreen screen = mediaRoot.getScreen();
      boolean cardTarget = cardScreen != null && cardScreen.equals(screen);
      mediaRoot.setHighlighted(cardTarget);
      Tooltip.uninstall(mediaRoot, highscoreCardTooltip);
      if (cardTarget) {
        Tooltip.install(mediaRoot, highscoreCardTooltip);
      }

      BorderPane holder = mediaRoot.getMediaHolder();
      WidgetFactory.disposeMediaPane(holder);

      FrontendMediaItemRepresentation item = gameMedia.getDefaultMediaItem(screen);
      if (item != null && preview) {
        holder.setCenter(WidgetFactory.createAssetMediaPlayer(client, item, false, true));
        Tooltip.install(holder, WidgetFactory.createMediaItemTooltip(item));
      }
      else if (item != null) {
        holder.setCenter(createHint(Messages.get("dialog.preview_disabled")));
      }
      else if (screen.equals(VPinScreen.BackGlass) && directB2SData != null && directB2SData.isBackgroundAvailable()) {
        holder.setCenter(createHint(Messages.get("tables.tables_sidebar_media.backglass_available")));
      }
      else if (screen.equals(VPinScreen.Menu) && directB2SData != null && directB2SData.isDmdImageAvailable()) {
        holder.setCenter(createHint(Messages.get("tables.tables_sidebar_media.fulldmd_available")));
      }
      else if (Features.IS_STANDALONE && screen.equals(VPinScreen.DMD) && directB2SData != null && directB2SData.isDmdImageAvailable()) {
        // there is no FullDMD tile, the B2S plugin draws the DMD image on the ScoreView
        holder.setCenter(createHint(Messages.get("tables.tables_sidebar_media.scoreview_available")));
      }
    }
  }

  /**
   * Muted one-liner in the middle of a tile without a preview.
   */
  private static Label createHint(String text) {
    Label label = new Label(text);
    label.getStyleClass().add("sm-small");
    label.setWrapText(true);
    label.setTextAlignment(TextAlignment.CENTER);
    return label;
  }

  public void setSidebarController(TablesSidebarController tablesSidebarController) {
    this.tablesSidebarController = tablesSidebarController;

    for (TablesSidebarMediaItemPane pane : mediaRootPane.getMediaPanes()) {
      FileDragEventHandler.install(mediaRootPane, pane, false, AudioExtractionUtil.getAcceptedSuffixes(pane.getScreen(), pane.getSuffixes()))
        .setOnDragDropped(new TableMediaFileDropEventHandler(tablesSidebarController.getTableOverviewController(), pane.getScreen(), pane.getSuffixes()))
        .setOnDragFilter(event -> this.game.isPresent() && MediaSupport.isSupported(this.game.get()));
    }
  }

  public void resetMedia() {
    // a pending refresh must not add the media again, e.g. after the section has been collapsed
    requestCounter++;
    for (TablesSidebarMediaItemPane pane : mediaRootPane.getMediaPanes()) {
      WidgetFactory.disposeMediaPane(pane.getMediaHolder());
      pane.setHighlighted(false);
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    Frontend frontend = client.getFrontendService().getFrontendCached();
    List<VPinScreen> supportedScreens = frontend.getSupportedScreens();

    mediaRootPane.createPanes((rootPane, text, screen, suffixes) -> new TablesSidebarMediaItemPane(this, rootPane, text, screen, suffixes), false);

    boolean isOpenFolderSupported = SystemUtil.isFolderActionSupported();
    Predicate<Boolean> showPredicate = o -> tablesSidebarController.getTableOverviewController().getSelection() != null;

    for (TablesSidebarMediaItemPane pane : mediaRootPane.getMediaPanes()) {
      pane.top.setVisible(false);
      pane.btn_openfolder.setVisible(isOpenFolderSupported);

      pane.hoverProperty().addListener(new VisibilityHoverListener(pane.top, showPredicate));

      pane.setVisible(supportedScreens.contains(pane.getScreen()));
    }

    Studio.stage.focusedProperty().addListener((observable, oldValue, newValue) -> {
      try {
        List<MediaView> mediaViews = JFXHelper.getMediaPlayers(mediaRootPane);
        for (MediaView mediaView : mediaViews) {
          MediaPlayer mediaPlayer = mediaView.getMediaPlayer();
          if (mediaPlayer == null) {
            continue;
          }
          if (newValue) {
            if (mediaPlayer.getStatus().equals(MediaPlayer.Status.PAUSED)) {
              mediaPlayer.play();
            }
          }
          else {
            if (mediaPlayer.getStatus().equals(MediaPlayer.Status.PLAYING)) {
              mediaPlayer.pause();
            }
          }
        }
      }
      catch (Exception e) {
        LOG.error("Failed to update focus state of media players: " + e.getMessage());
      }
    });
  }
}