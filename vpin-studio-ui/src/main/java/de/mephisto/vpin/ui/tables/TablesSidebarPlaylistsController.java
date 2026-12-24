package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.PlaylistGame;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.playlistmanager.PlaylistDialogs;
import de.mephisto.vpin.ui.playlistmanager.PlaylistUpdateProgressModel;
import de.mephisto.vpin.ui.util.FlowToolbar;
import de.mephisto.vpin.ui.util.FrontendUtil;
import de.mephisto.vpin.ui.util.PreferenceBindingUtil;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TablesSidebarPlaylistsController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  public static final int FAV_PADDING_LEFT = 118;
  public static final int FAV_WIDTH = 392;

  @FXML
  private VBox parentBox;

  @FXML
  private VBox dataBox;

  @FXML
  private VBox emptyDataBox;

  @FXML
  private VBox errorBox;

  @FXML
  private Label errorTitle;

  @FXML
  private Label errorText;

  @FXML
  private Node dataRoot;

  @FXML
  private Button dismissLink;

  @FXML
  private Button assetManagerBtn;

  @FXML
  private Button playlistManagerBtn;

  @FXML
  private FlowToolbar toolbar;

  @FXML
  private Label dialogTitleLabel;
  @FXML
  private Label dialogCommentLabel;

  @FXML
  private Separator playlistManagerSeparator;

  private List<GameRepresentation> games = new ArrayList<>();

  private TableOverviewController tableOverviewController;

  private boolean dialogMode = false;
  /** Increased by every refresh, so that the results of an outdated one are ignored */
  private int refreshId = 0;

  // Add a public no-args constructor
  public TablesSidebarPlaylistsController() {
  }

  @FXML
  private void onDismiss() {
  }

  @FXML
  private void onPlaylistManager() {
    PlaylistDialogs.openPlaylistManager(tableOverviewController, null);
  }

  @FXML
  private void onMediaEdit() {
    if (this.games.size() == 1) {
      List<PlaylistRepresentation> playlists = client.getPlaylistsService().getPlaylists();
      if (!playlists.isEmpty()) {
        PlaylistRepresentation playlistRepresentation = playlists.getFirst();
        TableDialogs.openTableAssetsDialog(tableOverviewController, this.games.getFirst(), playlistRepresentation, VPinScreen.Wheel);
      }
    }
  }

  public void setGames(List<GameRepresentation> games) {
    this.games = games;
    this.refreshView(games);
  }

  public void setDialogMode() {
    this.dialogMode = true;
    this.dialogTitleLabel.setVisible(true);
    this.dialogCommentLabel.setVisible(true);
    this.toolbar.setVisible(false);
    this.dataRoot.setVisible(!games.isEmpty());
    // the table data manager wraps it into a card (sm-tile) that lays out the content like the other tabs:
    // header (sm-title + sm-hint) and the playlist list with the card spacing, no sidebar paddings
    this.parentBox.getStyleClass().remove("sidebar-body");
    this.parentBox.setPadding(Insets.EMPTY);
    this.parentBox.setSpacing(12);
  }

  public void refreshView() {
    refreshView(games);
  }

  public void refreshView(List<GameRepresentation> games) {
    int currentRefresh = ++refreshId;
    dataBox.getChildren().removeAll(dataBox.getChildren());

    assetManagerBtn.setDisable(games.size() != 1);

    emptyDataBox.setVisible(true);
    dataRoot.setVisible(true);
    errorBox.setVisible(false);


    emptyDataBox.setVisible(games.isEmpty());
    dataBox.setVisible(!games.isEmpty());
    dataRoot.setVisible(dialogMode && !games.isEmpty());

    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);

    if (!Features.PLAYLIST_ENABLED) {
      parentBox.getChildren().remove(dataRoot);
      return;
    }

    this.errorBox.setVisible(false);
    if (!games.isEmpty()) {
      Frontend frontend = client.getFrontendService().getFrontendCached();
      JFXFuture.supplyAsync(() -> {
        // no database that could be locked in Standalone mode, any running emulator would be the "frontend"
        return !Features.IS_STANDALONE && Studio.client.getFrontendService().isFrontendRunning();
      }).thenAcceptLater((running) -> {
        if (currentRefresh != refreshId) {
          return;
        }
        if (running) {
          emptyDataBox.setVisible(false);
          dataRoot.setVisible(false);
          errorBox.setVisible(true);
          errorTitle.setText(Messages.get("tables.tables_sidebar_playlists.the_database_is_currently_locked"));
          errorText.setText(Messages.get("tables.tables_sidebar_playlists.exit_frontend_to_modify_playlists"));

          FrontendUtil.replaceName(errorText, frontend);
          return;
        }

        JFXFuture.supplyAsync(() -> {
          return client.getPlaylistsService().getPlaylists();
        }).thenAcceptLater((playlists) -> {
          if (currentRefresh != refreshId) {
            return;
          }
          for (PlaylistRepresentation playlist : playlists) {
            renderPlaylist(games, playlist, uiSettings);
          }
        });
      });
    }
  }

  private void renderPlaylist(List<GameRepresentation> games, PlaylistRepresentation playlist, UISettings uiSettings) {
    boolean linkedToEmu = playlist.getEmulatorId() == null || (this.games.size() == 1 && playlist.getEmulatorId() == games.getFirst().getEmulatorId());

    // flat list row (sm-row): playlist icon, type icon, check box with the name, menu color
    HBox root = new HBox();
    root.setAlignment(Pos.CENTER_LEFT);
    root.setSpacing(8);
    root.setPadding(new Insets(6, 10, 6, 8));
    root.getStyleClass().add("sm-row");
    CheckBox gameCheckbox = new CheckBox(playlist.getName());
    gameCheckbox.getStyleClass().add("sm-text");
    gameCheckbox.setMaxWidth(Double.MAX_VALUE);
    HBox.setHgrow(gameCheckbox, Priority.ALWAYS);
    gameCheckbox.setUserData(playlist);
    gameCheckbox.setSelected(isFullSelectionInPlaylist(playlist));
    boolean disabled = !linkedToEmu || !isPlaylistSelectable(playlist);
    gameCheckbox.setDisable(disabled);

    HBox favLists = new HBox(12);
    favLists.setPadding(new Insets(0, 0, 0, 49));
    gameCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observableValue, Boolean aBoolean, Boolean t1) {
        try {
          String title = Messages.get("dialog.removing_games_from_playlist", games.size(), playlist.getName());
          if (games.size() == 1) {
            title = Messages.get("dialog.removing_game_from_playlist", games.getFirst().getGameDisplayName(), playlist.getName());
          }

          if (t1) {
            title = Messages.get("dialog.adding_games_to_playlist", games.size(), playlist.getName());
            if (games.size() == 1) {
              title = Messages.get("dialog.adding_game_to_playlist", games.getFirst().getGameDisplayName(), playlist.getName());
            }
          }

          ProgressDialog.createProgressDialog(new PlaylistUpdateProgressModel(title, playlist, games, t1));
          refreshPlaylist(client.getPlaylistsService().getPlaylist(playlist.getId()), false);
        }
        catch (Exception e) {
          LOG.error("Failed to update playlists: " + e.getMessage(), e);
          WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.failed_to_update_playlists", e.getMessage()));
        }
      }
    });

    Label playlistIcon = WidgetFactory.createPlaylistIcon(playlist, uiSettings);
    Tooltip playlistTooltip = TableOverviewController.createPlaylistTooltip(playlist, playlistIcon);
    playlistIcon.setTooltip(playlistTooltip);
    if (Features.PLAYLIST_CRUD && isEditablePlaylist(playlist) && !dialogMode) {
      Button plyButton = new Button();
      plyButton.setGraphic(playlistIcon.getGraphic());
      plyButton.setTooltip(playlistTooltip);
      plyButton.getStyleClass().add("playlist-button");
      plyButton.setOnAction(new EventHandler<ActionEvent>() {
        @Override
        public void handle(ActionEvent event) {
          PlaylistDialogs.openPlaylistManager(tableOverviewController, playlist);
        }
      });
      root.getChildren().add(plyButton);
    }
    else {
      root.getChildren().add(playlistIcon);
    }

    String tooltip = null;
    FontIcon icon = null;
    if (playlist.isSqlPlayList()) {
      tooltip = Messages.get("dialog.playlist_sql");
      icon = WidgetFactory.createIcon("mdi2d-database-search-outline");
    }
    else if (playlist.getId() == PlaylistRepresentation.PLAYLIST_FAVORITE_ID) {
      tooltip = Messages.get("dialog.playlist_favorite");
      icon = WidgetFactory.createIcon("mdi2d-database-search-outline");
    }
    else if (playlist.getId() == PlaylistRepresentation.PLAYLIST_GLOBALFAV_ID) {
      tooltip = Messages.get("dialog.playlist_global_favorite");
      icon = WidgetFactory.createIcon("mdi2d-database-search-outline");
    }
    else if (playlist.getId() == PlaylistRepresentation.PLAYLIST_JUSTADDED_ID) {
      tooltip = Messages.get("dialog.playlist_just_added");
      icon = WidgetFactory.createIcon("mdi2d-database-search-outline");
    }
    else if (playlist.getId() == PlaylistRepresentation.PLAYLIST_MOSTPLAYED_ID) {
      tooltip = Messages.get("dialog.playlist_most_played");
      icon = WidgetFactory.createIcon("mdi2d-database-search-outline");
    }
    else {
      tooltip = Messages.get("dialog.playlist_curated");
      icon = WidgetFactory.createIcon("mdi2f-format-list-checkbox");
    }
    icon.setIconSize(16);
    icon.getStyleClass().add("c-icon-muted");
    Label playListTypeIcon = new Label(null, icon);
    playListTypeIcon.setTooltip(new Tooltip(tooltip));
    root.getChildren().add(playListTypeIcon);

    root.getChildren().add(gameCheckbox);

    if (linkedToEmu) {
      ColorPicker colorPicker = new ColorPicker(Color.web(WidgetFactory.hexColor(playlist.getMenuColor())));
      colorPicker.valueProperty().addListener(new ChangeListener<Color>() {
        @Override
        public void changed(ObservableValue<? extends Color> observableValue, Color color, Color t1) {
          try {
            String colorhex = PreferenceBindingUtil.toHexString(t1);
            if (colorhex.startsWith("#")) {
              colorhex = colorhex.substring(1);
            }
            playlist.setMenuColor((int) Long.parseLong(colorhex, 16));
            PlaylistRepresentation update = client.getPlaylistsService().savePlaylist(playlist);
            if (update == null) {
              LOG.error("Saving playlist failed, check server logs.");
            }
            //client.getPlaylistsService().clearCache();
            refreshPlaylist(update, true);
          }
          catch (Exception e) {
            LOG.error("Failed to update playlists: " + e.getMessage(), e);
            WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.failed_to_update_playlists", e.getMessage()));
          }
        }
      });
      root.getChildren().add(colorPicker);
    }

    if (!favLists.getChildren().isEmpty()) {
      VBox entry = new VBox(3);
      entry.getStyleClass().add("sm-row");
      root.getStyleClass().remove("sm-row");
      entry.getChildren().addAll(root, favLists);
      dataBox.getChildren().add(entry);
    }
    else {
      dataBox.getChildren().add(root);
    }
  }

  private boolean isEditablePlaylist(PlaylistRepresentation playlist) {
    FrontendType frontendType = client.getFrontendService().getFrontendType();
    if (frontendType.equals(FrontendType.Popper)) {
      if (playlist.getId() == PlaylistRepresentation.PLAYLIST_FAVORITE_ID ||
          playlist.getId() == PlaylistRepresentation.PLAYLIST_GLOBALFAV_ID
      ) {
        return false;
      }
    }
    return true;
  }

  private boolean isPlaylistSelectable(PlaylistRepresentation playlist) {
    if (playlist.isSqlPlayList()) {
      return false;
    }
    FrontendType frontendType = client.getFrontendService().getFrontendType();
    if (frontendType.equals(FrontendType.Popper)) {
      if (playlist.getId() < 0) {
        return false;
      }
    }
    else if (frontendType.equals(FrontendType.PinballX)) {
      if (playlist.getId() < 0) {
        return false;
      }
    }
    else if (frontendType.equals(FrontendType.Standalone)) {
      // the favorites are stored in the .info file next to the table file
      return playlist.getId() >= 0 || playlist.getId() == PlaylistRepresentation.PLAYLIST_FAVORITE_ID
          && games.stream().allMatch(game -> client.getEmulatorService().isVpxOrFpGame(game));
    }
    else if (frontendType.equals(FrontendType.PinballY)) {
      if (playlist.getId() == PlaylistRepresentation.PLAYLIST_FAVORITE_ID) {
        return true;
      }

      if (playlist.getId() < 0) {
        return false;
      }
    }

    return true;
  }

  private boolean isFullSelectionInPlaylist(PlaylistRepresentation playlist) {
    List<PlaylistGame> playlistGames = playlist.getGames();

    for (GameRepresentation game : games) {
      int id = game.getId();
      if (!playlistGames.stream().anyMatch(g -> g.getId() == id)) {
        return false;
      }
    }
    return true;
  }

  public void refreshPlaylist(PlaylistRepresentation playlist, boolean updateAll) {
    client.getPreferenceService().clearCache(PreferenceNames.UI_SETTINGS);
    tableOverviewController.updatePlaylist(playlist);

    if (updateAll) {
      List<PlaylistGame> games = playlist.getGames();
      for (PlaylistGame playlistGame : games) {
        EventManager.getInstance().notifyTableChange(playlistGame.getId(), null);
      }
    }
    // also update the game if it has not been updated previously
    if (!this.games.isEmpty()) {
      for (GameRepresentation game : this.games) {
        int gameId = game.getId();
        EventManager.getInstance().notifyTableChange(gameId, null);
      }
    }
  }

  public void setTableOverviewController(TableOverviewController tableOverviewController) {
    this.tableOverviewController = tableOverviewController;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    playlistManagerBtn.managedProperty().bindBidirectional(playlistManagerBtn.visibleProperty());
    playlistManagerSeparator.managedProperty().bindBidirectional(playlistManagerSeparator.visibleProperty());
    toolbar.managedProperty().bindBidirectional(toolbar.visibleProperty());
    dialogTitleLabel.managedProperty().bindBidirectional(dialogTitleLabel.visibleProperty());
    dialogTitleLabel.setVisible(false);
    dialogCommentLabel.managedProperty().bindBidirectional(dialogCommentLabel.visibleProperty());
    dialogCommentLabel.setVisible(false);

    playlistManagerBtn.setVisible(Features.PLAYLIST_CRUD && Features.PLAYLIST_MANAGER);
    playlistManagerSeparator.setVisible(Features.PLAYLIST_CRUD && Features.PLAYLIST_MANAGER);
    if (Features.IS_STANDALONE) {
      // the playlists have no media
      assetManagerBtn.managedProperty().bind(assetManagerBtn.visibleProperty());
      assetManagerBtn.setVisible(false);
      playlistManagerSeparator.setVisible(false);
    }

    dataBox.managedProperty().bindBidirectional(dataBox.visibleProperty());
    emptyDataBox.managedProperty().bindBidirectional(emptyDataBox.visibleProperty());
    errorBox.managedProperty().bindBidirectional(errorBox.visibleProperty());
    errorBox.setVisible(false);
    dataRoot.managedProperty().bindBidirectional(dataRoot.visibleProperty());
    dataRoot.setVisible(false);

    dismissLink.setVisible(false);
  }
}