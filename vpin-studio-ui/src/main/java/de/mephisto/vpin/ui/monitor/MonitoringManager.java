package de.mephisto.vpin.ui.monitor;

import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import javafx.scene.image.Image;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static de.mephisto.vpin.restclient.client.VPinStudioClient.API;
import static de.mephisto.vpin.ui.Studio.client;

/**
 * Caches the screen preview images of the cabinet.
 * Images are loaded in the background, so the JavaFX thread is never blocked by the HTTP download:
 * the last successfully loaded image is returned until its successor has been loaded completely.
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
  private int recordingRefresh = 2;
  private int monitoringRefresh = 2;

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

  public Image getRecordableScreenImage(FrontendPlayerDisplay recordingScreen) {
    String url = client.getRestClient().getBaseUrl() + API + "recorder/preview/" + recordingScreen.getScreen().name();
    return screenCache.computeIfAbsent(recordingScreen, k -> new CachedImage()).getImage(url);
  }

  public Image getMonitorImage(MonitorInfo monitorInfo) {
    String url = client.getRestClient().getBaseUrl() + API + "recorder/previewmonitor/" + monitorInfo.getId();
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
          LOG.warn("Failed to load preview {}: {}", url, pending.getException() != null ? pending.getException().getMessage() : "unknown error");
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

      boolean expired = !fetched || now - fetchedTime >= TimeUnit.SECONDS.toNanos(cacheTimeSeconds);
      if (pending == null && expired) {
        pending = new Image(url, true);
        pendingStart = now;
      }

      // on the very first load, hand out the pending image so it shows up once it is loaded
      return image != null ? image : pending;
    }
  }
}
