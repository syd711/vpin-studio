package de.mephisto.vpin.server.assets;

import de.mephisto.vpin.commons.utils.media.HlsVideoStream;
import de.mephisto.vpin.restclient.util.OSUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the resource on a real port, because the server reads the video from itself.
 */
public class VideoStreamResourceTest {
  private final static String FILE_NAME = "Table (Bally 1995) + 100% ä.mp4";

  @TempDir
  static Path tempDir;

  private AnnotationConfigServletWebServerApplicationContext context;
  private String server;

  @BeforeEach
  public void startServer() {
    context = new AnnotationConfigServletWebServerApplicationContext(TestConfig.class);
    server = "http://localhost:" + context.getWebServer().getPort();
  }

  @AfterEach
  public void stopServer() {
    context.close();
  }

  @Test
  public void providesStreamForClients() throws Exception {
    File ffmpeg = new File("../resources/ffmpeg.exe");
    assumeTrue(OSUtil.isWindows() && ffmpeg.exists());
    Process process = new ProcessBuilder(ffmpeg.getAbsolutePath(), "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc=d=1:s=320x180",
        "-pix_fmt", "yuv420p", tempDir.resolve("video.mp4").toString()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    assertTrue(process.waitFor(30, TimeUnit.SECONDS));

    String videoUrl = server + "/api/v1/media/6/GameHelp/" + URLEncoder.encode(FILE_NAME, StandardCharsets.UTF_8);
    String url = HlsVideoStream.requestFromServer(videoUrl, false);
    assertNotNull(url);
    assertTrue(url.startsWith(server + "/api/v1/videostream/"));
    assertEquals(url, HlsVideoStream.requestFromServer(videoUrl, true));

    HttpResponse<String> playlist = get(url);
    assertEquals(200, playlist.statusCode());
    assertEquals("application/vnd.apple.mpegurl", playlist.headers().firstValue("Content-Type").orElse(null));
    assertTrue(playlist.body().contains("video0.ts"));
    HttpResponse<String> segment = get(url.replace(HlsVideoStream.PLAYLIST, "video0.ts"));
    assertEquals(200, segment.statusCode());
    assertTrue("video/MP2T".equalsIgnoreCase(segment.headers().firstValue("Content-Type").orElse(null)));
    assertEquals(404, get(url.replace(HlsVideoStream.PLAYLIST, "ffmpeg.log")).statusCode());
  }

  @Test
  public void returnsNothingForMissingVideo() {
    assertNull(HlsVideoStream.requestFromServer(server + "/api/v1/media/6/GameHelp/missing.mp4", false));
    assertNull(HlsVideoStream.requestFromServer("https://example.com/video.mp4", false));
  }

  @Test
  public void onlyConvertsVideosOfTheServer() throws Exception {
    for (String path : new String[]{"http://example.com/a.mp4", "@example.com/api/v1/media/a.mp4", "/api/v1/system/shutdown", "/api/v1/media/../system/shutdown"}) {
      assertEquals(400, get(server + "/api/v1/videostream?path=" + URLEncoder.encode(path, StandardCharsets.UTF_8)).statusCode(), path);
    }
  }

  private static HttpResponse<String> get(String url) throws Exception {
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.ISO_8859_1));
    }
  }

  /**
   * No @Configuration, the component scan of the Spring Boot tests would find it and fail with a second localeResolver.
   */
  @EnableWebMvc
  @Import({VideoStreamResource.class, MediaStub.class})
  static class TestConfig {
    @Bean
    TomcatServletWebServerFactory webServerFactory() {
      return new TomcatServletWebServerFactory(0);
    }

    @Bean
    DispatcherServlet dispatcherServlet() {
      return new DispatcherServlet();
    }
  }

  @RestController
  static class MediaStub {
    @GetMapping("/api/v1/media/6/GameHelp/{name}")
    ResponseEntity<Resource> getMedia(@PathVariable("name") String name) {
      //the names are encoded like by the client, "+" is not decoded by Spring in paths
      if (!name.replace('+', ' ').equals(FILE_NAME.replace('+', ' '))) {
        return ResponseEntity.notFound().build();
      }
      return ResponseEntity.ok().contentType(MediaType.parseMediaType("video/mp4")).body(new FileSystemResource(tempDir.resolve("video.mp4")));
    }
  }
}
