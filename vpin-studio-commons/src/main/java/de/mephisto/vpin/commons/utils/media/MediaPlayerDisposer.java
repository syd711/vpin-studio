package de.mephisto.vpin.commons.utils.media;

import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * {@link MediaPlayer#dispose()} waits for the native player and never returns if the server has stopped sending the video.
 * It is called in the background, otherwise the whole UI would be frozen.
 */
public class MediaPlayerDisposer {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  //one thread per player: a blocked one must not stop the others from being disposed
  private final static ExecutorService executor = Executors.newCachedThreadPool(r -> {
    Thread thread = new Thread(r, "Media Player Disposer");
    thread.setDaemon(true);
    return thread;
  });

  /**
   * Must be called on the FX thread. The player must not be used anymore afterwards: most of its methods wait for the
   * disposal. This includes the rendering of the view, so the player is removed from it first.
   */
  public static void dispose(@Nullable MediaPlayer player, @Nullable MediaView view) {
    if (view != null && view.getMediaPlayer() == player) {
      view.setMediaPlayer(null);
    }
    if (player == null) {
      return;
    }

    player.setOnReady(null);
    player.setOnError(null);
    player.setOnEndOfMedia(null);

    executor.execute(() -> {
      try {
        player.stop();
      }
      catch (Exception e) {
        LOG.info("Stopping media player: {}", e.getMessage());
      }
      try {
        player.dispose();
      }
      catch (Exception e) {
        LOG.info("Disposing media player: {}", e.getMessage());
      }
    });
  }
}
