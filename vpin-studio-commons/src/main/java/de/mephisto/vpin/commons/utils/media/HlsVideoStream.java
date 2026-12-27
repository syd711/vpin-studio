package de.mephisto.vpin.commons.utils.media;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.restclient.util.OSUtil;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Provides videos as HLS stream for the JavaFX media player on Windows.
 * <p>
 * JavaFX rejects valid H.264 mp4 files at random with ERROR_MEDIA_INVALID: its decoder wrapper ("dshowwrapper_chain")
 * reports "Failed to decode stream" if the hardware decoder, which works asynchronously, has not returned the first picture
 * after a fixed number of input buffers. The check does not exist for MPEG-TS, the format of the HLS segments.
 * <p>
 * The video is only repackaged by ffmpeg, not encoded again. JavaFX does not support HLS for files, so the segments are
 * provided by an HTTP server that is only reachable from this machine. The client-only installation has no ffmpeg, there the
 * Studio server creates and provides the stream (VideoStreamResource).
 */
public class HlsVideoStream {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public final static String PLAYLIST = "video.m3u8";
  private final static String STREAM_NAME = "[0-9a-f-]{36}";
  private final static String FOLDER_PREFIX = "vpin-studio-video-";
  private final static int MAX_STREAMS = 10;
  private final static int TIMEOUT_SECONDS = 120;

  private final static String STREAM_API = "/api/v1/videostream";
  /**
   * The videos of the Studio server, group 1 is the address of the server, group 2 the path.
   */
  private final static Pattern STUDIO_VIDEO = Pattern.compile("(https?://[^/]+)(/api/v1/(?:(?:playlist)?media/.+|assets/maintenance))");

  /**
   * The formats supported by the decoder. For others, e.g. 10 bit or 4:4:4, the player would wait forever.
   */
  private final static Pattern SUPPORTED_VIDEO = Pattern.compile("Video: h264\\b.*\\byuvj?420p\\b");

  /**
   * video url -> folder name of its latest stream
   */
  private final static Map<String, String> streams = new ConcurrentHashMap<>();
  /**
   * The folders of all streams, the oldest one first. Replaced streams are kept too, they may still be playing.
   */
  private final static Deque<String> folders = new ArrayDeque<>();
  private final static Map<String, Object> locks = new ConcurrentHashMap<>();
  private static volatile File rootFolder;
  private static HttpServer server;

  /**
   * Returns the url to use for the given attempt to play a video. The media of the Studio server is always streamed.
   * Other videos have to be downloaded completely for this, so they are only converted if the player has failed.
   * If the stream fails too, the original url is used. Must not be called on the FX thread.
   *
   * @param attempt the number of the attempt, starting with 1
   */
  @NonNull
  public static String getPlayerUrl(@NonNull String videoUrl, int attempt) {
    if (!OSUtil.isWindows()) {
      return videoUrl;
    }

    String streamUrl = null;
    if (attempt == 1 && isStudioMedia(videoUrl)) {
      //the file may have been replaced since the last time
      streamUrl = create(videoUrl, false);
    }
    else if (attempt == 2) {
      streamUrl = create(videoUrl, true);
    }
    return streamUrl != null ? streamUrl : videoUrl;
  }

  static boolean isStudioMedia(@NonNull String url) {
    return url.matches("https?://[^/]+/api/v1/((playlist)?media/-?\\d+/.*|assets/maintenance)");
  }

  /**
   * Only the media of the Studio server can be converted by it.
   */
  public static boolean isStudioPath(@NonNull String path) {
    //without the slash, the path could change the host, e.g. "@example.com/"
    return path.startsWith("/") && STUDIO_VIDEO.matcher("http://localhost" + path).matches() && !path.contains("..") && !path.contains("\\");
  }

  /**
   * Must not be called on the FX thread, the whole video is read.
   *
   * @param reuse true to return the existing stream of the url
   * @return the url of the stream or null if the video can't be converted, the original url has to be used then
   */
  @Nullable
  static String create(@NonNull String videoUrl, boolean reuse) {
    if (getFfmpeg() == null) {
      return requestFromServer(videoUrl, reuse);
    }

    String name = createStream(videoUrl, reuse);
    if (name != null) {
      try {
        startServer();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/" + name + "/" + PLAYLIST;
      }
      catch (IOException e) {
        LOG.warn("Failed to start the server for HLS streams: {}", e.getMessage());
      }
    }
    return null;
  }

  /**
   * Lets the Studio server the video belongs to create the stream. Servers of older versions do not support this.
   *
   * @return the url of the stream or null if it is not available
   */
  @Nullable
  public static String requestFromServer(@NonNull String videoUrl, boolean reuse) {
    Matcher matcher = STUDIO_VIDEO.matcher(videoUrl);
    if (!matcher.matches()) {
      return null;
    }

    String streamApi = matcher.group(1) + STREAM_API;
    URI uri = URI.create(streamApi + "?reuse=" + reuse + "&path=" + URLEncoder.encode(matcher.group(2), StandardCharsets.UTF_8));
    try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
      HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(TIMEOUT_SECONDS + 10)).build();
      HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() == 200 && response.body().matches(STREAM_NAME)) {
        return streamApi + "/" + response.body() + "/" + PLAYLIST;
      }
      LOG.info("The server has no HLS stream for {}, status {}.", videoUrl, response.statusCode());
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (Exception e) {
      LOG.warn("Failed to request the HLS stream for {}: {}", videoUrl, e.getMessage());
    }
    return null;
  }

  /**
   * Creates the stream on this machine, the files are available via {@link #getFile(String, String)}.
   *
   * @param reuse true to return the existing stream of the url
   * @return the name of the stream or null if the video can't be converted
   */
  @Nullable
  public static String createStream(@NonNull String videoUrl, boolean reuse) {
    String ffmpeg = getFfmpeg();
    if (ffmpeg == null) {
      return null;
    }

    try {
      createRootFolder();
      //a slow download must not block the other videos
      synchronized (locks.computeIfAbsent(videoUrl, url -> new Object())) {
        String name = streams.get(videoUrl);
        if (!reuse || name == null || !new File(new File(rootFolder, name), PLAYLIST).exists()) {
          long time = System.currentTimeMillis();
          name = UUID.randomUUID().toString();
          File folder = new File(rootFolder, name);
          if (!convert(ffmpeg, videoUrl, folder)) {
            FileUtils.deleteQuietly(folder);
            return null;
          }
          streams.put(videoUrl, name);
          addFolder(name);
          LOG.info("Created HLS stream for {} in {}ms.", videoUrl, System.currentTimeMillis() - time);
        }
        return name;
      }
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (Exception e) {
      LOG.warn("Failed to create HLS stream for {}: {}", videoUrl, e.getMessage());
    }
    return null;
  }

  /**
   * @return the playlist or a segment of the stream, null if it does not exist
   */
  @Nullable
  public static File getFile(@NonNull String name, @NonNull String fileName) {
    if (rootFolder == null || !name.matches(STREAM_NAME) || !fileName.matches("video\\d*\\.(m3u8|ts)")) {
      return null;
    }
    File file = new File(new File(rootFolder, name), fileName);
    return file.isFile() ? file : null;
  }

  @NonNull
  public static String getContentType(@NonNull File file) {
    return file.getName().endsWith(".ts") ? "video/MP2T" : "application/vnd.apple.mpegurl";
  }

  private static void addFolder(@NonNull String name) {
    synchronized (folders) {
      folders.addLast(name);
      while (folders.size() > MAX_STREAMS) {
        String oldest = folders.removeFirst();
        streams.values().remove(oldest);
        FileUtils.deleteQuietly(new File(rootFolder, oldest));
      }
    }
  }

  private static boolean convert(@NonNull String ffmpeg, @NonNull String videoUrl, @NonNull File folder) throws IOException, InterruptedException {
    Files.createDirectories(folder.toPath());
    File log = new File(folder, "ffmpeg.log");
    Process process = new ProcessBuilder(List.of(ffmpeg, "-hide_banner", "-nostats", "-nostdin", "-y",
        "-i", videoUrl,
        "-map", "0:v:0", "-map", "0:a:0?", "-c", "copy",
        //fails for all other codecs
        "-bsf:v", "h264_mp4toannexb",
        "-f", "hls", "-hls_time", "4", "-hls_list_size", "0", "-hls_playlist_type", "vod",
        PLAYLIST))
        .directory(folder)
        .redirectErrorStream(true)
        .redirectOutput(log)
        .start();
    try {
      if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        LOG.warn("Creating the HLS stream for {} timed out.", videoUrl);
        return false;
      }
    }
    finally {
      if (process.isAlive()) {
        process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
      }
    }

    String output = Files.readString(log.toPath(), StandardCharsets.ISO_8859_1);
    if (process.exitValue() != 0 || !new File(folder, PLAYLIST).exists()) {
      LOG.warn("Creating the HLS stream for {} failed with exit code {}: {}", videoUrl, process.exitValue(), StringUtils.right(output, 500));
      return false;
    }
    if (!SUPPORTED_VIDEO.matcher(output).find()) {
      LOG.info("No HLS stream used for {}, the video format is not supported.", videoUrl);
      return false;
    }
    return true;
  }

  private static synchronized void createRootFolder() throws IOException {
    if (rootFolder != null) {
      return;
    }
    rootFolder = Files.createTempDirectory(FOLDER_PREFIX).toFile();
    deleteOldFolders();
    Runtime.getRuntime().addShutdownHook(new Thread(() -> FileUtils.deleteQuietly(rootFolder)));
  }

  private static synchronized void startServer() throws IOException {
    if (server != null) {
      return;
    }
    HttpServer httpServer = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
    httpServer.createContext("/", HlsVideoStream::handle);
    httpServer.setExecutor(Executors.newCachedThreadPool(r -> {
      Thread thread = new Thread(r, "HLS Video Stream");
      thread.setDaemon(true);
      return thread;
    }));
    httpServer.start();
    server = httpServer;
  }

  /**
   * Deletes the folders of processes that have been killed. The Studio and the server have their own folder.
   */
  private static void deleteOldFolders() {
    File[] files = rootFolder.getParentFile().listFiles((dir, name) -> name.startsWith(FOLDER_PREFIX));
    if (files != null) {
      long maxAge = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2);
      for (File file : files) {
        if (file.lastModified() < maxAge) {
          FileUtils.deleteQuietly(file);
        }
      }
    }
  }

  private static void handle(@NonNull HttpExchange exchange) throws IOException {
    try (exchange) {
      String[] path = exchange.getRequestURI().getPath().split("/");
      File file = path.length == 3 ? getFile(path[1], path[2]) : null;
      if (file == null) {
        exchange.sendResponseHeaders(404, -1);
        return;
      }
      exchange.getResponseHeaders().set("Content-Type", getContentType(file));
      if ("HEAD".equals(exchange.getRequestMethod())) {
        exchange.getResponseHeaders().set("Content-Length", String.valueOf(file.length()));
        exchange.sendResponseHeaders(200, -1);
        return;
      }
      exchange.sendResponseHeaders(200, file.length());
      try (OutputStream out = exchange.getResponseBody()) {
        Files.copy(file.toPath(), out);
      }
    }
  }

  /**
   * @return the bundled ffmpeg.exe on Windows, else the ffmpeg installed on the system
   */
  @Nullable
  private static String getFfmpeg() {
    if (!OSUtil.isWindows()) {
      return "ffmpeg";
    }
    File ffmpeg = new File(SystemInfo.RESOURCES, "ffmpeg.exe");
    if (!ffmpeg.exists()) {
      ffmpeg = new File("../" + SystemInfo.RESOURCES, "ffmpeg.exe");
    }
    return ffmpeg.exists() ? ffmpeg.getAbsolutePath() : null;
  }
}
