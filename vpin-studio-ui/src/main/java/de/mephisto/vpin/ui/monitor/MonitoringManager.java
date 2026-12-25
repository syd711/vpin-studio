package de.mephisto.vpin.ui.monitor;

import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import javafx.scene.image.Image;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static de.mephisto.vpin.restclient.client.VPinStudioClient.API;
import static de.mephisto.vpin.ui.Studio.client;

/**
 * Caches the screen preview images of the cabinet.
 * Images are loaded in the background, so the JavaFX thread is never blocked by the HTTP download:
 * the last successfully loaded image is returned until its successor has been loaded completely.
 * <p>
 * While ffmpeg captures the screens, the server answers preview requests with an empty 204 response (screen captures
 * would compete with ffmpeg). Before, e.g. while the table is launched, previews are still delivered. Previews are
 * paused while capturing: no images are requested, the last image is kept and {@link #isPreviewPaused()} lets the
 * panels show a hint. Only the cheap capturing status is polled until the capture has finished.
 */
public class MonitoringManager {
  private final static Logger LOG = LoggerFactory.getLogger(MonitoringManager.class);
  private final static MonitoringManager INSTANCE = new MonitoringManager();

  /**
   * A download that has not finished after this time is cancelled and retried.
   */
  private final static long PENDING_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(30);

  private final Map<FrontendPlayerDisplay, CachedImage> screenCache = new ConcurrentHashMap<>();
  private final Map<MonitorInfo, CachedImage> monitorCache = new ConcurrentHashMap<>();
  private volatile int cacheTimeSeconds = 2;
  /**
   * Integer.MAX_VALUE while the view is not shown, the smaller one is used
   */
  private int recordingRefresh = Integer.MAX_VALUE;
  private int monitoringRefresh = Integer.MAX_VALUE;
  private String serverUrl;

  /**
   * true while the server is recording, previews are not requested then
   */
  private volatile boolean previewPaused;
  private volatile long recordingCheckedTime = System.nanoTime() - TimeUnit.MINUTES.toNanos(1);
  private final AtomicBoolean recordingCheckRunning = new AtomicBoolean(false);

  private MonitoringManager() {
    //ignore
  }

  public static MonitoringManager getInstance() {
    return INSTANCE;
  }

  public void setRecordingRefreshIntervalSec(int seconds) {
    recordingRefresh = seconds;
    refreshCachingTime();
  }

  public void setMonitoringRefreshIntervalSec(int seconds) {
    monitoringRefresh = seconds;
    refreshCachingTime();
  }

  private void refreshCachingTime() {
    cacheTimeSeconds = Math.min(recordingRefresh, monitoringRefresh);
    LOG.info("Monitoring refresh time set to {} seconds", cacheTimeSeconds);
  }

  /**
   * @return true while the server captures the screens, the preview images are not refreshed then
   */
  public boolean isPreviewPaused() {
    return previewPaused;
  }

  /**
   * Asks the server in the background whether the screens are captured and pauses or resumes the previews.
   */
  private void checkRecording(long now) {
    if (now - recordingCheckedTime < TimeUnit.SECONDS.toNanos(Math.max(2, Math.min(cacheTimeSeconds, 10)))) {
      return;
    }
    if (!recordingCheckRunning.compareAndSet(false, true)) {
      return;
    }
    recordingCheckedTime = now;
    Thread.ofVirtual().name("Preview Recording Check").start(() -> {
      try {
        boolean capturing = client.getRecorderService().isCapturing();
        if (capturing != previewPaused) {
          LOG.info(capturing ? "Screen previews paused while recording." : "Recording finished, screen previews resumed.");
        }
        previewPaused = capturing;
      }
      catch (Exception e) {
        LOG.warn("Failed to read the recording status: {}", e.getMessage());
      }
      finally {
        recordingCheckedTime = System.nanoTime();
        recordingCheckRunning.set(false);
      }
    });
  }

  /**
   * The images of another cabinet must not be shown after switching the connection.
   */
  private synchronized String getServerUrl() {
    String url = client.getRestClient().getBaseUrl();
    if (!url.equals(serverUrl)) {
      serverUrl = url;
      screenCache.clear();
      monitorCache.clear();
      previewPaused = false;
    }
    return url;
  }

  public Image getRecordableScreenImage(FrontendPlayerDisplay recordingScreen) {
    String url = getServerUrl() + API + "recorder/preview/" + recordingScreen.getScreen().name();
    return screenCache.computeIfAbsent(recordingScreen, k -> new CachedImage()).getImage(url);
  }

  public Image getMonitorImage(MonitorInfo monitorInfo) {
    String url = getServerUrl() + API + "recorder/previewmonitor/" + monitorInfo.getId();
    return monitorCache.computeIfAbsent(monitorInfo, k -> new CachedImage()).getImage(url);
  }

  private class CachedImage {
    /**
     * the last completely loaded image
     */
    private Image image;
    private boolean fetched;
    private long fetchedTime;

    /**
     * the image currently loaded in the background
     */
    private Image pending;
    private long pendingStart;

    synchronized Image getImage(String url) {
      long now = System.nanoTime();
      if (pending != null) {
        if (pending.isError()) {
          // a recording answers with an empty response that can't be decoded, only log real failures
          if (!previewPaused) {
            LOG.warn("Failed to load preview {}: {}", url, pending.getException() != null ? pending.getException().getMessage() : "unknown error");
          }
          // the error may come from a recording that was started elsewhere (MCP, pause menu)
          checkRecording(now);
          pending = null;
          fetched = true;
          fetchedTime = now;
        }
        else if (pending.getProgress() >= 1) {
          image = pending;
          pending = null;
          fetched = true;
          fetchedTime = now;
        }
        else if (now - pendingStart > PENDING_TIMEOUT_NANOS) {
          LOG.warn("Loading preview {} timed out, retrying", url);
          pending.cancel();
          pending = null;
        }
      }

      if (previewPaused) {
        // keep the last image and only check whether the recording has finished
        checkRecording(now);
      }
      else {
        boolean expired = !fetched || now - fetchedTime >= TimeUnit.SECONDS.toNanos(cacheTimeSeconds);
        if (pending == null && expired) {
          pending = new Image(url, true);
          pendingStart = now;
        }
      }

      // on the very first load, hand out the pending image so it shows up once it is loaded
      return image != null ? image : pending;
    }
  }
}
