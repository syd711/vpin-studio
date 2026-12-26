package de.mephisto.vpin.commons.utils;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class UpdaterTest {

  @TempDir
  Path folder;

  private HttpServer server;
  private String url;

  @BeforeEach
  void startServer() throws Exception {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/ok", exchange -> {
      byte[] body = "content".getBytes();
      exchange.sendResponseHeaders(200, body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    server.createContext("/missing", exchange -> {
      exchange.sendResponseHeaders(404, -1);
      exchange.close();
    });
    server.start();
    url = "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  @Test
  void largerVersion() {
    assertTrue(Updater.isLargerVersionThan("6.2.1", "6.2.0"));
    assertTrue(Updater.isLargerVersionThan("6.10.0", "6.9.9"));
    assertTrue(Updater.isLargerVersionThan("6.2.0.1", "6.2.0"));
    assertTrue(Updater.isLargerVersionThan("7", "6.2.0"));
    assertFalse(Updater.isLargerVersionThan("6.2", "6.2.0"));
    assertFalse(Updater.isLargerVersionThan("6.2.0", "6.2.0"));
    assertFalse(Updater.isLargerVersionThan("6.1.9", "6.2.0"));
    assertFalse(Updater.isLargerVersionThan("latest", "6.2.0"));
    assertFalse(Updater.isLargerVersionThan(null, "6.2.0"));
    assertFalse(Updater.isLargerVersionThan("6.2.0", null));
  }

  @Test
  void releaseVersion() {
    String releases = "https://github.com/syd711/vpin-studio/releases/";
    assertEquals("6.2.0", Updater.parseReleaseVersion(200, releases + "tag/6.2.0"));
    assertNull(Updater.parseReleaseVersion(200, releases + "latest"));
    assertNull(Updater.parseReleaseVersion(429, releases + "tag/6.2.0"));
  }

  @Test
  void downloadIsWrittenNextToTheTarget() throws Exception {
    File target = folder.resolve("file.txt").toFile();
    assertTrue(Updater.downloadAndOverwrite(url + "/ok", target, true));
    assertEquals("content", Files.readString(target.toPath()));
    assertArrayEquals(new String[]{"file.txt"}, folder.toFile().list());
  }

  @Test
  void failedDownloadIsReported() {
    String name = "updater-test-" + UUID.randomUUID() + ".zip";
    File target = new File(Updater.getWriteableBaseFolder(), name);
    try {
      assertEquals(0, Updater.getDownloadProgress(name, 100));
      assertFalse(Updater.downloadAndOverwrite(url + "/missing", target, true));
      assertEquals(Updater.DOWNLOAD_FAILED, Updater.getDownloadProgress(name, 100));

      Updater.clearDownload(name);
      assertEquals(0, Updater.getDownloadProgress(name, 100));

      assertFalse(Updater.downloadAndOverwrite(url + "/missing", target, true));
      assertTrue(Updater.downloadAndOverwrite(url + "/ok", target, true));
      assertEquals(100, Updater.getDownloadProgress(name, 100));
    }
    finally {
      Updater.clearDownload(name);
    }
    assertFalse(target.exists());
  }
}
