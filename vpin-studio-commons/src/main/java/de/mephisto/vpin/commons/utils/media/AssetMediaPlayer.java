package de.mephisto.vpin.commons.utils.media;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.scene.control.Label;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;

abstract public class AssetMediaPlayer extends MediaViewPane {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  protected MediaPlayer mediaPlayer;

  /**
   * Set once the media has been disposed, async callbacks (ready, error, retries) must then stop.
   */
  protected volatile boolean disposed = false;

  protected final java.util.List<MediaPlayerListener> listeners = new ArrayList<>();

  public AssetMediaPlayer() {
  }

  public void addListener(MediaPlayerListener listener) {
    this.listeners.add(listener);
  }

  protected Label getErrorLabel() {
    Label label = new Label("  " + Messages.get("media.asset_media_player.not_playable"));
    label.setStyle("-fx-font-color: #33CC00;-fx-text-fill:#33CC00; -fx-font-weight: bold;");
    return label;
  }

  protected Label getEncodingNotSupportedLabel() {
    Label label = new Label("        " + Messages.get("media.asset_media_player.not_supported"));
    label.setStyle("-fx-font-color: #33CC00;-fx-text-fill:#33CC00; -fx-font-weight: bold;");
    return label;
  }

  /**
   * Playback errors that are caused by the local system (e.g. no audio device on Linux) and
   * therefore never recover by retrying. Retrying only allocates further native players.
   */
  protected static boolean isNonRecoverable(MediaException error) {
    if (error == null) {
      return false;
    }
    String message = error.getMessage();
    return error.getType() == MediaException.Type.PLAYBACK_HALTED
        || (message != null && message.contains("audio device"));
  }

  public boolean hasMediaPlayer() {
    return mediaPlayer != null;
  }

  public void disposeMedia() {
    disposed = true;
    for (MediaPlayerListener listener : this.listeners) {
      listener.onDispose();
    }
    this.listeners.clear();

    if (mediaPlayer != null) {
      try {
        mediaPlayer.stop();
      } catch (Exception e) {
        LOG.info("Stopping media view: " + e.getMessage());
      }

      try {
        // final ExecutorService executor = Executors.newFixedThreadPool(1);
        // final Future<?> future = executor.submit(() -> {
        mediaPlayer.dispose();
        // });

        // future.get(500, TimeUnit.MILLISECONDS);
        // executor.shutdownNow();
      }
      catch (Exception e) {
        LOG.info("Disposing media view: " + e.getMessage());
      }
    }
  }

  protected static void disposeQuietly(MediaPlayer player) {
    try {
      player.dispose();
    }
    catch (Exception e) {
      LOG.info("Disposing failed media player: {}", e.getMessage());
    }
  }

  public void play() {
    if (mediaPlayer != null) {
      mediaPlayer.play();
    }
  }

  public void pause() {
    if (mediaPlayer != null) {
      mediaPlayer.pause();
    }
  }

  public void stopAndDispose() {
    disposed = true;
    if (mediaPlayer != null) {
      mediaPlayer.stop();
      mediaPlayer.dispose();
    }
  }

}
