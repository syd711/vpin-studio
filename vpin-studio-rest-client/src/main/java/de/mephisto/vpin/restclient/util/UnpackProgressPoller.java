package de.mephisto.vpin.restclient.util;

import de.mephisto.vpin.restclient.RestClient;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestTemplate;

import java.lang.invoke.MethodHandles;
import java.util.UUID;

import static de.mephisto.vpin.restclient.client.VPinStudioClient.API;

/**
 * Reads the unpack progress of a running request from the server. The request must send the id as {@link #HEADER}.
 */
public class UnpackProgressPoller implements AutoCloseable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public final static String HEADER = "X-Progress-Id";

  private final static int INTERVAL_MS = 250;
  private final static int MAX_WAIT_MS = 10000;

  private final String id = UUID.randomUUID().toString();
  private final String url;
  private final InstallProgressListener listener;

  private boolean started = false;
  private volatile boolean closed = false;

  public UnpackProgressPoller(@NonNull String baseUrl, @NonNull InstallProgressListener listener) {
    this.url = baseUrl + API + "unpackprogress/" + id;
    this.listener = listener;
  }

  public String getId() {
    return id;
  }

  public synchronized void start() {
    if (!started && !closed) {
      started = true;
      Thread.ofVirtual().name("Unpack Progress Poller").start(this::poll);
    }
  }

  /**
   * Also ends on its own when the server has finished the request, since failed uploads are not always closed.
   */
  private void poll() {
    RestTemplate restTemplate = RestClient.createTimeoutBasedTemplate(RestClient.TIMEOUT);
    long start = System.currentTimeMillis();
    boolean running = false;
    try {
      while (!closed) {
        Double percent = restTemplate.getForObject(url, Double.class);
        if (percent != null) {
          running = true;
          if (!closed) {
            listener.installing(percent);
          }
        }
        else if (running || System.currentTimeMillis() - start > MAX_WAIT_MS) {
          return;
        }
        Thread.sleep(INTERVAL_MS);
      }
    }
    catch (Exception e) {
      LOG.info("Stopped reading the unpack progress: {}", e.getMessage());
    }
  }

  @Override
  public void close() {
    closed = true;
  }
}
