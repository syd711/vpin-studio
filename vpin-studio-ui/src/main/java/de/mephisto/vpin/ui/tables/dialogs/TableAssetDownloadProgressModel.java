package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.util.Arrays;
import java.util.Iterator;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableAssetDownloadProgressModel extends ProgressModel<TableAsset> {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final long PROGRESS_POLL_INTERVAL_MS = 500;

  private static final ScheduledExecutorService PROGRESS_POLLER = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread thread = new Thread(r, "Asset Download Progress");
    thread.setDaemon(true);
    return thread;
  });

  private final Stage stage;
  private final VPinScreen screen;
  private PlaylistRepresentation playlist;
  private GameRepresentation game;
  private final Iterator<TableAsset> iterator;
  private final boolean append;
  private VPinScreen loadingScreenId;

  public TableAssetDownloadProgressModel(Stage stage, VPinScreen VPinScreen, GameRepresentation game, TableAsset tableAsset, boolean append, VPinScreen loadingScreenId) {
    super(Messages.get("dialog.downloading_named", tableAsset.getName()));
    this.stage = stage;
    this.screen = VPinScreen;
    this.game = game;
    this.iterator = Arrays.asList(tableAsset).iterator();
    this.append = append;
    this.loadingScreenId = loadingScreenId;
  }

  public TableAssetDownloadProgressModel(Stage stage, VPinScreen VPinScreen, PlaylistRepresentation playlist, TableAsset tableAsset, boolean append) {
    super(Messages.get("dialog.downloading_named", tableAsset.getName()));
    this.stage = stage;
    this.screen = VPinScreen;
    this.playlist = playlist;
    this.iterator = Arrays.asList(tableAsset).iterator();
    this.append = append;
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public TableAsset getNext() {
    return iterator.next();
  }

  @Override
  public boolean isIndeterminate() {
    return true;
  }

  @Override
  public String nextToString(TableAsset asset) {
    return Messages.get("dialog.downloading_named", asset);
  }

  @Override
  public int getMax() {
    return 1;
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, TableAsset tableAsset) {
    try {
      if (TableAssetManagerDialogController.DROP_IN_SOURCE_ID.equals(tableAsset.getSourceId())) {
        // the drop-in folder is local to the client, so the file must be uploaded instead of downloaded by the server
        File file = new File(URI.create(tableAsset.getUrl()));
        boolean playlistMode = game == null;
        int objectId = playlistMode ? playlist.getId() : game.getId();
        VPinScreen loading = loadingScreenId != null ? loadingScreenId : VPinScreen.Loading;
        client.getGameMediaService().uploadMedia(file, objectId, playlistMode, this.screen, append, loading, progressResultModel::setProgress);
      }
      else {
        String downloadId = UUID.randomUUID().toString();
        ScheduledFuture<?> poller = startProgressPolling(progressResultModel, downloadId);
        try {
          if (game != null) {
            client.getGameMediaService().downloadTableAsset(tableAsset, this.screen, this.game, append, loadingScreenId, downloadId);
          }
          else {
            client.getGameMediaService().downloadPlaylistAsset(tableAsset, this.screen, this.playlist, append, downloadId);
          }
        }
        finally {
          poller.cancel(false);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Asset download failed: " + e.getMessage(), e);
      Platform.runLater(() -> {
        WidgetFactory.showAlert(stage, Messages.get("dialog.download_failed"), Messages.get("msg.table_asset_download_failed", e.getMessage()));
      });
    }
  }

  /**
   * The download request blocks until the server is done, so the progress of the server side download is polled meanwhile.
   * The bar stays indeterminate until the server knows the size of the asset.
   */
  private static ScheduledFuture<?> startProgressPolling(ProgressResultModel progressResultModel, String downloadId) {
    return PROGRESS_POLLER.scheduleWithFixedDelay(() -> {
      double progress = client.getGameMediaService().getAssetDownloadProgress(downloadId);
      if (progress >= 0) {
        progressResultModel.setProgress(progress);
      }
    }, PROGRESS_POLL_INTERVAL_MS, PROGRESS_POLL_INTERVAL_MS, TimeUnit.MILLISECONDS);
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }
}
