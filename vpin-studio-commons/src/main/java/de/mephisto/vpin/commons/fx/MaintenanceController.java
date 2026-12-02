package de.mephisto.vpin.commons.fx;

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

  @FXML
  private MediaView mediaView;

  private Screen screen = Screen.getPrimary();

  // Add a public no-args constructor
  public MaintenanceController() {
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    String maintenanceUrl = ServerFX.client.getURL("assets/maintenance");
    Media media = new Media(maintenanceUrl);
    MediaPlayer mediaPlayer = new MediaPlayer(media);
    mediaView.setMediaPlayer(mediaPlayer);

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