package de.mephisto.vpin.commons.utils.media;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.scene.control.Label;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import java.util.ArrayList;

abstract public class AssetMediaPlayer extends MediaViewPane {
  protected MediaPlayer mediaPlayer;
  protected MediaView mediaView;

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

    releasePlayer();
  }

  /**
   * The native resources are released in the background, see {@link MediaPlayerDisposer}.
   */
  protected void releasePlayer() {
    MediaPlayerDisposer.dispose(mediaPlayer, mediaView);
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
    releasePlayer();
  }

}
