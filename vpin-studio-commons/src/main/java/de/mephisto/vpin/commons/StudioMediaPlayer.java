package de.mephisto.vpin.commons;

import de.mephisto.vpin.commons.fx.pausemenu.model.FrontendScreenAsset;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.commons.utils.media.HlsVideoStream;
import de.mephisto.vpin.commons.utils.media.MediaPlayerDisposer;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import org.jspecify.annotations.NonNull;
import javafx.scene.Node;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Rectangle;
import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * vlc.exe "video.mp4" ^
 * --video-filter=rotate ^
 * --rotate-angle=90 ^
 * --video-x=100 ^
 * --video-y=100 ^
 * --width=800 ^
 * --height=600 ^
 * --no-video-title-show ^
 * --qt-minimal-view
 */
public class StudioMediaPlayer {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static int MAX_ATTEMPTS = 20;

  private MediaPlayer jfxMediaPlayer;
  private MediaView jfxMediaView;
  private volatile boolean disposed = false;
  private SystemCommandExecutor executor;
  private Process vlcProcess;

  public Node render(FrontendPlayerDisplay display, @NonNull FrontendScreenAsset asset) {
    if (!renderVlcMediaPlayer(display, asset)) {
      return renderJfxMediaPlayer(asset.getUrl().toExternalForm());
    }
    return null;
  }

  private boolean renderVlcMediaPlayer(@NonNull FrontendPlayerDisplay display, @NonNull FrontendScreenAsset asset) {
    try {
      File propertiesFile = new File(SystemInfo.RESOURCES + "system.properties");
      PropertiesStore store = PropertiesStore.create(propertiesFile);
      File folder = null;
      if (store.containsKey("pinupSystem.installationDir")) {
        folder = new File(store.get("pinupSystem.installationDir"), "VLC/");
      }
      else if (store.containsKey("vlc.installationDir")) {
        folder = new File(store.get("vlc.installationDir"));
      }

      if (folder != null && folder.exists()) {
        File vlcExe = new File(folder, "vlc.exe");
        if (vlcExe.exists()) {
          List<String> cmds = new ArrayList<>(List.of(vlcExe.getAbsolutePath(),
              asset.getUrl().toExternalForm(),
              "--mouse-hide-timeout=0",
              "--intf", "dummy",
              "--dummy-quiet",
              "--no-embedded-video",
              "--no-qt-privacy-ask",
              "--ignore-config",
              "--aout=directsound",
              "--directx-audio-device=default",
              "--no-stats",
              "--no-media-library",
              "--no-video-deco",
              "--no-video-title-show",
              "--video-on-top",
              "--no-qt-name-in-title",
              "--no-qt-fs-controller"
          ));

          if (asset.isFullScreen()) {
            cmds.addAll(getFullscreenOptions(display));
            cmds.add("--aspect-ratio=");
          }
          else {
            cmds.addAll(getWindowOptions(display, asset));
          }

          LOG.info("VLC is playing: {}", asset.getUrl().toExternalForm());
          LOG.info("VLC command: {}", String.join(" ", cmds));
//          executor = new SystemCommandExecutor(cmds);
//          executor.executeCommandAsync();
          ProcessBuilder pb = new ProcessBuilder(cmds);
          vlcProcess = pb.start();
          if (!asset.isFullScreen()) {
            VlcWindow.place(vlcProcess, new Rectangle(display.getX() + asset.getOffsetX(), display.getY() + asset.getOffsetY(),
                display.getWidth(), display.getHeight()));
          }
          LOG.info("Launch VLC player {}.", vlcExe.getAbsolutePath());
          return true;
        }
      }
    }
    catch (Exception e) {
      //ignore
    }
    return false;
  }

  /**
   * VLC uses the monitor its window is on for the fullscreen mode, so the window is opened inside the display.
   * The monitor of the display can't be used: it is not set for PinUP Popper and not the number of the Windows device.
   */
  static List<String> getFullscreenOptions(@NonNull FrontendPlayerDisplay display) {
    int x = display.getX() + display.getWidth() / 4;
    int y = display.getY() + display.getHeight() / 4;
    return List.of("--vout=directdraw",
        //VLC ignores the position 0
        "--video-x=" + (x == 0 ? 1 : x),
        "--video-y=" + (y == 0 ? 1 : y),
        //otherwise the window has the size of the video and may be mostly on the next monitor
        "--zoom=0.1",
        "--fullscreen");
  }

  /**
   * VLC always opens its window with the size of the video ("--width" and "--height" are ignored), so it is opened as small
   * as possible and gets its size from {@link VlcWindow}. The video is rotated inside the window.
   */
  static List<String> getWindowOptions(@NonNull FrontendPlayerDisplay display, @NonNull FrontendScreenAsset asset) {
    int x = display.getX() + asset.getOffsetX();
    int y = display.getY() + asset.getOffsetY();
    List<String> options = new ArrayList<>(List.of(
        //VLC ignores the position 0
        "--video-x=" + (x == 0 ? 1 : x),
        "--video-y=" + (y == 0 ? 1 : y),
        "--zoom=0.1"));
    if (asset.getRotation() != 0) {
      options.add("--video-filter=transform");
      options.add("--transform-type=" + asset.getRotation());
    }
    else {
      options.add("--aspect-ratio=");
    }
    return options;
  }

  private Node renderJfxMediaPlayer(String mediaUrl) {
    MediaView mediaView = new MediaView();
    jfxMediaView = mediaView;
    renderJfxMediaPlayerWithAttempts(mediaView, mediaUrl, 1);
    return mediaView;
  }

  private void renderJfxMediaPlayerWithAttempts(MediaView mediaView, String mediaUrl, int attempt) {
    JFXFuture.supplyAsync(() -> HlsVideoStream.getPlayerUrl(mediaUrl, attempt))
        .thenAcceptLater(playerUrl -> {
          if (disposed) {
            return;
          }
          MediaPlayer player = new MediaPlayer(new Media(playerUrl));
          jfxMediaPlayer = player;
          player.setCycleCount(-1);
          player.setMute(false);
          player.setAutoPlay(true);
          player.setOnError(() -> {
            LOG.warn("Media player error: {}, attempt {}/{}, URL: {}", player.getError(), attempt, MAX_ATTEMPTS, playerUrl);
            MediaPlayerDisposer.dispose(player, mediaView);
            if (!disposed && attempt < MAX_ATTEMPTS) {
              renderJfxMediaPlayerWithAttempts(mediaView, mediaUrl, attempt + 1);
            }
          });
          mediaView.setMediaPlayer(player);
        })
        .onErrorLater(e -> LOG.error("Failed to play video {}: {}", mediaUrl, e.getMessage(), e));
  }

  public void dispose() {
    disposed = true;
    if (vlcProcess != null) {
      vlcProcess.destroy();
      vlcProcess.destroyForcibly();
    }

    if (executor != null) {
      executor.killProcess();
    }

    MediaPlayerDisposer.dispose(jfxMediaPlayer, jfxMediaView);
  }

  public static void main(String[] args) {

  }
}
