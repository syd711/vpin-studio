package de.mephisto.vpin.ui.playlistmanager;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.utils.FXResizeHelper;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.tables.TableOverviewController;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.scene.Parent;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

import static de.mephisto.vpin.ui.Studio.client;

public class PlaylistDialogs {

  public static void openPlaylistManager(TableOverviewController tableOverviewController, PlaylistRepresentation selectedPlaylist) {
    if (client.getFrontendService().isFrontendRunning()) {
      if (Dialogs.openFrontendRunningWarning(Studio.stage)) {
        openPlaylistManagerChecked(tableOverviewController, selectedPlaylist);
      }
    }
    else {
      openPlaylistManagerChecked(tableOverviewController, selectedPlaylist);
    }
  }

  private static void openPlaylistManagerChecked(TableOverviewController tableOverviewController, PlaylistRepresentation selectedPlaylist) {
    Stage stage = Dialogs.createStudioDialogStage(PlaylistManagerController.class, "dialog-playlist-manager.fxml", Messages.get("dialog.playlist_manager"), "playlistManager");
    PlaylistManagerController controller = (PlaylistManagerController) stage.getUserData();

    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(1024);
    stage.setMinHeight(700);
    // the fixed minimum is smaller than the layout needs (settings tile, larger font sizes), so the window
    // must not shrink below the layout min size, otherwise the right side and the footer are cut off
    stage.addEventHandler(WindowEvent.WINDOW_SHOWN, e -> {
      Parent root = stage.getScene().getRoot();
      stage.setMinWidth(Math.max(stage.getMinWidth(), root.minWidth(-1)));
      stage.setMinHeight(Math.max(stage.getMinHeight(), root.minHeight(-1)));
      // a persisted dialog size may be smaller than the minimum
      if (stage.getWidth() < stage.getMinWidth()) {
        stage.setWidth(stage.getMinWidth());
      }
      if (stage.getHeight() < stage.getMinHeight()) {
        stage.setHeight(stage.getMinHeight());
      }
    });

    controller.setData(stage, tableOverviewController, selectedPlaylist);
    stage.showAndWait();
  }

  public static void openCreatePlaylistDialog(PlaylistManagerController playlistManagerController) {
    Stage stage = Dialogs.createStudioDialogStage(NewPlaylistController.class, "dialog-new-playlist.fxml", Messages.get("dialog.new_playlist"));
    NewPlaylistController controller = (NewPlaylistController) stage.getUserData();
    controller.setData(playlistManagerController);
    stage.showAndWait();
  }

  public static void openPlaylistTemplateDialog(PlaylistTableController playlistTableController, PlaylistRepresentation playlist) {
    Stage stage = Dialogs.createStudioDialogStage(PlaylistTemplatesController.class, "dialog-playlist-templates.fxml", Messages.get("dialog.playlist_templates"));
    PlaylistTemplatesController controller = (PlaylistTemplatesController) stage.getUserData();
    controller.setData(playlistTableController, stage, playlist);
    stage.showAndWait();
  }
}
