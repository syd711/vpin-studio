package de.mephisto.vpin.commons.fx;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.media.HlsVideoStream;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.stage.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ResourceBundle;

public class MaintenanceController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static int MAX_ATTEMPTS = 10;

  @FXML
  private MediaView mediaView;

  private Screen screen = Screen.getPrimary();
  private boolean disposed = false;

  // Add a public no-args constructor
  public MaintenanceController() {
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    playVideo(ServerFX.client.getURL("assets/maintenance"), 1);
  }

  private void playVideo(String maintenanceUrl, int attempt) {
    JFXFuture.supplyAsync(() -> HlsVideoStream.getPlayerUrl(maintenanceUrl, attempt))
        .thenAcceptLater(playerUrl -> {
          if (!disposed) {
            showVideo(maintenanceUrl, playerUrl, attempt);
          }
        })
        .onErrorLater(e -> LOG.error("Failed to play maintenance video: {}", e.getMessage(), e));
  }

  private void showVideo(String maintenanceUrl, String playerUrl, int attempt) {
    MediaPlayer mediaPlayer = new MediaPlayer(new Media(playerUrl));
    mediaView.setMediaPlayer(mediaPlayer);

    mediaPlayer.setOnError(() -> {
      LOG.warn("Maintenance video failed, attempt {}/{}: {}", attempt, MAX_ATTEMPTS, mediaPlayer.getError());
      mediaPlayer.dispose();
      mediaView.setMediaPlayer(null);
      if (!disposed && attempt < MAX_ATTEMPTS) {
        playVideo(maintenanceUrl, attempt + 1);
      }
    });

    mediaPlayer.setOnReady(() -> {
      mediaPlayer.setAutoPlay(true);
      mediaPlayer.setCycleCount(-1);
      mediaPlayer.setMute(true);

      mediaView.setPreserveRatio(false);
      //the video is rotated for the cabinet
      mediaView.setFitWidth(screen.getBounds().getHeight());
      mediaView.setFitHeight(screen.getBounds().getWidth());
      mediaView.setVisible(false);
      mediaView.setVisible(true);
    });
  }

  /**
   * The screen the maintenance stage is shown on, must be set before the video is ready.
   */
  public void setScreen(Screen screen) {
    this.screen = screen;
  }

  public void dispose() {
    disposed = true;
    MediaPlayer mediaPlayer = mediaView.getMediaPlayer();
    if (mediaPlayer != null) {
      try {
        mediaPlayer.stop();
        mediaPlayer.dispose();
      }
      catch (Exception e) {
        LOG.error("Failed to dispose maintenance media player: {}", e.getMessage());
      }
      mediaView.setMediaPlayer(null);
    }
  }
}