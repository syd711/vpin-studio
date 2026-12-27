package de.mephisto.vpin.commons.utils.media;

import de.mephisto.vpin.restclient.util.OSUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class HlsVideoStreamTest {

  @TempDir
  Path tempDir;

  @Test
  public void providesVideoAsStream() throws Exception {
    File video = createVideo("yuv420p");

    String url = HlsVideoStream.create(video.getAbsolutePath(), true);
    assertNotNull(url);
    assertEquals(url, HlsVideoStream.create(video.getAbsolutePath(), true));

    HttpResponse<String> playlist = get(url);
    assertEquals(200, playlist.statusCode());
    assertTrue(playlist.body().contains("video0.ts"));
    assertEquals(200, get(url.replace("video.m3u8", "video0.ts")).statusCode());
    assertEquals(404, get(url.replace("video.m3u8", "other.txt")).statusCode());

    //the previous stream may still be playing
    assertNotEquals(url, HlsVideoStream.create(video.getAbsolutePath(), false));
    assertEquals(200, get(url).statusCode());
  }

  @Test
  public void returnsNullForInvalidVideo() {
    assertNull(HlsVideoStream.create(tempDir.resolve("missing.mp4").toString(), true));
  }

  @Test
  public void rejectsUnsupportedPixelFormat() throws Exception {
    assertNull(HlsVideoStream.create(createVideo("yuv444p").getAbsolutePath(), true));
  }

  @Test
  public void onlyStreamsMediaOfTheStudioAtFirst() {
    assertTrue(HlsVideoStream.isStudioMedia("http://localhost:8089/api/v1/media/6/GameHelp/a+b.mp4"));
    assertTrue(HlsVideoStream.isStudioMedia("http://192.168.1.2:8089/api/v1/playlistmedia/6/BackGlass/a.mp4"));
    assertTrue(HlsVideoStream.isStudioMedia("http://localhost:8089/api/v1/assets/maintenance"));
    assertFalse(HlsVideoStream.isStudioMedia("https://assets.vpin-mania.net/tutorials/kongedam/a.mp4"));
    assertFalse(HlsVideoStream.isStudioMedia("http://localhost:8089/api/v1/media/assets/d/screen/1/a"));

    String url = "https://assets.vpin-mania.net/a.mp4";
    assertEquals(url, HlsVideoStream.getPlayerUrl(url, 1));
    assertEquals(url, HlsVideoStream.getPlayerUrl(url, 3));
  }

  private File createVideo(String pixelFormat) throws Exception {
    File ffmpeg = new File("../resources/ffmpeg.exe");
    assumeTrue(OSUtil.isWindows() && ffmpeg.exists());

    File video = tempDir.resolve("a video (1).mp4").toFile();
    Process process = new ProcessBuilder(ffmpeg.getAbsolutePath(), "-v", "error", "-f", "lavfi", "-i", "testsrc=d=1:s=320x180",
        "-pix_fmt", pixelFormat, video.getAbsolutePath()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    assertTrue(process.waitFor(30, TimeUnit.SECONDS));
    assertEquals(0, process.exitValue());
    return video;
  }

  private static HttpResponse<String> get(String url) throws Exception {
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString(java.nio.charset.StandardCharsets.ISO_8859_1));
    }
  }
}
